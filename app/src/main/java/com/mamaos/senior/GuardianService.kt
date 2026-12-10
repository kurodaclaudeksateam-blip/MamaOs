package com.mamaos.senior

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.mamaos.R
import com.mamaos.core.CryptoBox
import com.mamaos.core.Favorite
import com.mamaos.core.LauncherStyle
import com.mamaos.core.Notifier
import com.mamaos.core.Prefs
import com.mamaos.core.Relay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/**
 * Servicio permanente del teléfono de Mamá. Muestra siempre una notificación visible
 * (transparencia: ella sabe que comparte su ubicación con su familia).
 *
 * - Envía ubicación cifrada cada 5 min (o al pedirla Control).
 * - Envía estado (batería, conexión) y un "latido" para que Control detecte si se apaga.
 * - Avisa a Control: batería baja, apagado, apps instaladas, SOS.
 * - Recibe mensajes de voz (pantalla completa), aprobaciones de instalación y ajustes remotos.
 */
class GuardianService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var prefs: Prefs
    private lateinit var relay: Relay
    private var lastLocation: Location? = null
    private var lowBatteryAlerted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        relay = Relay(prefs)
        startInForeground()
        registerSystemEvents()
        startLocation()
        scope.launch { loop() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SOS -> scope.launch { sendSos() }
            ACTION_INSTALL_REQUEST -> scope.launch {
                relay.send(JSONObject().put("t", "install_request").put("text", intent.getStringExtra("text") ?: ""))
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { unregisterReceiver(events) }
        runCatching { getSystemService(LocationManager::class.java).removeUpdates(locListener) }
        super.onDestroy()
    }

    private fun startInForeground() {
        val n = NotificationCompat.Builder(this, Notifier.CH_SERVICE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("MamaOS está cuidando este teléfono")
            .setContentText("Tu ubicación se comparte de forma cifrada con ${prefs.caregiverName}")
            .setOngoing(true)
            .setContentIntent(Notifier.openApp(this))
            .build()
        val hasLoc = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT < 29) { startForeground(1, n); return }
        val special = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            val type = if (hasLoc) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or special else special
            ServiceCompat.startForeground(this, 1, n, type)
        } catch (e: SecurityException) {
            // Ej.: arrancó tras reiniciar sin "Permitir todo el tiempo"; sigue sin GPS hasta que se abra el launcher.
            ServiceCompat.startForeground(this, 1, n, special)
        }
    }

    // ---------------- Bucle principal ----------------

    private suspend fun loop() {
        var tick = 0
        while (scope.isActive) {
            InstallGuard.tick(this)
            relay.receive().forEach { handle(it) }
            if (tick % 20 == 0) sendStatus()          // cada ~5 min
            tick++
            delay(15_000)
        }
    }

    private fun handle(m: JSONObject) {
        when (m.optString("t")) {
            "voice" -> onVoice(m)
            "install_decision" -> {
                if (m.optBoolean("approved")) {
                    val min = m.optInt("minutes", 15)
                    InstallGuard.allowFor(this, min)
                    Notifier.alert(this, 20, "Instalación aprobada", "Puedes instalar una aplicación durante $min minutos.")
                } else {
                    Notifier.alert(this, 20, "Instalación no aprobada", "${prefs.caregiverName} no aprobó la instalación.")
                }
            }
            "settings" -> applySettings(m)
            "ping" -> { sendStatus(); lastLocation?.let { sendLocation(it) } }
        }
    }

    private fun applySettings(m: JSONObject) {
        m.optString("style").takeIf { it.isNotEmpty() }?.let { s ->
            runCatching { prefs.style = LauncherStyle.valueOf(s) }
        }
        m.optString("single_pkg").takeIf { it.isNotEmpty() }?.let {
            prefs.singleButtonPackage = it
            prefs.singleButtonLabel = m.optString("single_label", it)
            prefs.setHomeItems(LauncherStyle.UN_BOTON, listOf(com.mamaos.core.HomeItem("app:$it", prefs.singleButtonLabel)))
        }
        m.optString("ui_size").takeIf { it.isNotEmpty() }?.let { runCatching { prefs.uiSize = com.mamaos.core.UiSize.valueOf(it) } }
        m.optString("theme_mode").takeIf { it.isNotEmpty() }?.let { runCatching { prefs.themeMode = com.mamaos.core.ThemeMode.valueOf(it) } }
        if (m.has("high_contrast")) prefs.highContrast = m.optBoolean("high_contrast")
        m.optJSONArray("favorites")?.let { arr ->
            prefs.favorites = (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Favorite(o.getString("name"), o.getString("phone"), o.optString("relation"))
            }
        }
        m.optString("pin").takeIf { it.length >= 4 }?.let { prefs.pin = it }
    }

    // ---------------- Mensajes de voz ----------------

    private fun onVoice(m: JSONObject) {
        val audio = runCatching { CryptoBox.unb64(m.getString("audio")) }.getOrNull() ?: return
        val f = File(filesDir, "voice_${m.optLong("ts")}.m4a").apply { writeBytes(audio) }
        filesDir.listFiles { x -> x.name.startsWith("voice_") && x != f }?.sortedBy { it.lastModified() }
            ?.dropLast(4)?.forEach { it.delete() } // conserva los últimos 5
        prefs.pendingVoice = f.absolutePath

        val open = Intent(this, VoiceMessageActivity::class.java)
            .putExtra("path", f.absolutePath)
            .putExtra("from", m.optString("from", prefs.caregiverName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(this, 7, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(this, Notifier.CH_VOICE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Mensaje de voz de ${m.optString("from", prefs.caregiverName)}")
            .setContentText("Toca para escuchar")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(pi, true)   // abre la pantalla completa aunque esté bloqueado
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(this).notify(30, n) }
        // Si el launcher está visible, la abre directamente.
        runCatching { startActivity(open) }
    }

    // ---------------- Estado y ubicación ----------------

    private fun batteryInfo(): Pair<Int, Boolean> {
        val bm = getSystemService(BatteryManager::class.java)
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return level to bm.isCharging
    }

    private fun sendStatus() {
        val (level, charging) = batteryInfo()
        relay.send(
            JSONObject().put("t", "status")
                .put("battery", level).put("charging", charging)
                .put("owner", InstallGuard.isOwner(this))
                .put("optimized", Optimizer.hasSecure(this))
                .put("style", prefs.style.name)
                .put("model", "${Build.MANUFACTURER} ${Build.MODEL}")
        )
    }

    private fun sendLocation(l: Location) {
        relay.send(
            JSONObject().put("t", "location")
                .put("lat", l.latitude).put("lon", l.longitude).put("acc", l.accuracy.toDouble())
                .put("fix", l.time)
        )
    }

    private suspend fun sendSos() {
        relay.send(JSONObject().put("t", "alert").put("kind", "sos").put("text", "Presionó el botón SOS")
            .apply { lastLocation?.let { put("lat", it.latitude).put("lon", it.longitude) } })
        prefs.favorites.firstOrNull()?.let { fav ->
            launchMain { AppLauncher.call(this, fav.phone) }
        }
    }

    private fun launchMain(block: () -> Unit) = android.os.Handler(Looper.getMainLooper()).post(block)

    private val locListener = LocationListener { l ->
        val prev = lastLocation
        lastLocation = l
        if (prev == null || prev.distanceTo(l) > 30 || l.time - prev.time > 5 * 60_000) {
            scope.launch { sendLocation(l) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) return
        val lm = getSystemService(LocationManager::class.java)
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (runCatching { lm.isProviderEnabled(p) }.getOrDefault(false)) {
                lm.getLastKnownLocation(p)?.let { if (lastLocation == null) lastLocation = it }
                lm.requestLocationUpdates(p, 5 * 60_000L, 30f, locListener, Looper.getMainLooper())
            }
        }
    }

    // ---------------- Eventos del sistema ----------------

    private val events = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 /
                        i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                    if (level in 0..15 && !plugged && !lowBatteryAlerted) {
                        lowBatteryAlerted = true
                        scope.launch {
                            relay.send(JSONObject().put("t", "alert").put("kind", "battery")
                                .put("text", "Batería baja: $level%. El teléfono se está descargando."))
                        }
                    }
                    if (plugged || level > 25) lowBatteryAlerted = false
                }
                Intent.ACTION_SHUTDOWN -> {
                    // Envío rápido y bloqueante: el sistema da pocos segundos antes de apagar.
                    val t = Thread {
                        relay.send(JSONObject().put("t", "alert").put("kind", "shutdown")
                            .put("text", "El teléfono se está apagando o reiniciando."))
                    }
                    t.start(); t.join(3000)
                }
                Intent.ACTION_PACKAGE_ADDED -> {
                    if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
                    val pkg = i.data?.schemeSpecificPart ?: return
                    val label = runCatching {
                        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
                    }.getOrDefault(pkg)
                    scope.launch {
                        relay.send(JSONObject().put("t", "installed").put("pkg", pkg).put("label", label)
                            .put("approved", InstallGuard.isUnlocked(ctx)))
                    }
                }
            }
        }
    }

    private fun registerSystemEvents() {
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SHUTDOWN)
        }
        val pf = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(events, f, RECEIVER_NOT_EXPORTED)
            registerReceiver(events, pf, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(events, f)
            registerReceiver(events, pf)
        }
    }

    companion object {
        const val ACTION_SOS = "com.mamaos.SOS"
        const val ACTION_INSTALL_REQUEST = "com.mamaos.INSTALL_REQUEST"
    }
}
