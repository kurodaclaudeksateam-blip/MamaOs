package com.mamaos.control

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.mamaos.R
import com.mamaos.core.Notifier
import com.mamaos.core.Prefs
import com.mamaos.core.Relay
import kotlinx.coroutines.*
import org.json.JSONObject

/**
 * Servicio del teléfono del familiar: recibe y descifra lo que envía el teléfono de Mamá
 * y lanza notificaciones (SOS, batería baja, apagado, instalaciones, sin conexión).
 */
class ControlService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var prefs: Prefs
    private lateinit var relay: Relay

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        relay = Relay(prefs)
        val n = NotificationCompat.Builder(this, Notifier.CH_SERVICE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Control MamaOS activo")
            .setContentText("Recibiendo avisos de ${prefs.seniorName}")
            .setOngoing(true)
            .setContentIntent(Notifier.openApp(this))
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 2, n, type)
        scope.launch { loop() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private suspend fun loop() {
        while (scope.isActive) {
            relay.receive().forEach { handle(it) }
            checkOffline()
            delay(20_000)
        }
    }

    /** Mamá respondió con un mensaje de voz: se guarda y se abre a pantalla completa. */
    private fun onVoice(m: JSONObject) {
        val audio = runCatching { com.mamaos.core.CryptoBox.unb64(m.getString("audio")) }.getOrNull() ?: return
        val f = java.io.File(filesDir, "voice_in_${m.optLong("ts")}.m4a").apply { writeBytes(audio) }
        filesDir.listFiles { x -> x.name.startsWith("voice_in_") && x != f }?.sortedBy { it.lastModified() }
            ?.dropLast(4)?.forEach { it.delete() }
        prefs.pendingVoice = f.absolutePath
        prefs.addEvent(JSONObject().put("t", "voice_in").put("text", "Te mandó un mensaje de voz").put("ts", m.optLong("ts")))
        val open = Intent(this, com.mamaos.senior.VoiceMessageActivity::class.java)
            .putExtra("path", f.absolutePath).putExtra("from", prefs.seniorName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = android.app.PendingIntent.getActivity(this, 8, open,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(this, Notifier.CH_VOICE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("🎙 Mensaje de voz de ${prefs.seniorName}")
            .setContentText("Toca para escuchar y responder")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi).setAutoCancel(true).build()
        runCatching { androidx.core.app.NotificationManagerCompat.from(this).notify(53, n) }
    }

    private fun checkOffline() {
        val seen = prefs.lastSeen
        if (seen == 0L) return
        val mins = (System.currentTimeMillis() - seen) / 60_000
        if (mins >= 15 && !prefs.offlineAlerted) {
            prefs.offlineAlerted = true
            val text = "Sin señal desde hace $mins min: puede estar apagado, sin batería, sin internet o en modo descarga."
            prefs.addEvent(JSONObject().put("t", "alert").put("kind", "offline").put("text", text).put("ts", System.currentTimeMillis()))
            Notifier.alert(this, 40, "${prefs.seniorName}: sin conexión", text)
        }
    }

    private fun handle(m: JSONObject) {
        prefs.lastSeen = System.currentTimeMillis()
        if (prefs.offlineAlerted) {
            prefs.offlineAlerted = false
            Notifier.alert(this, 40, "${prefs.seniorName} volvió a conectarse", "El teléfono vuelve a estar en línea.")
        }
        val name = prefs.seniorName
        when (m.optString("t")) {
            "status" -> prefs.lastStatus = prefs.lastStatus.apply {
                listOf("battery", "charging", "owner", "optimized", "style", "model").forEach { k -> if (m.has(k)) put(k, m.get(k)) }
                put("status_ts", m.optLong("ts"))
            }
            "location" -> prefs.lastStatus = prefs.lastStatus.apply {
                put("lat", m.getDouble("lat")); put("lon", m.getDouble("lon")); put("acc", m.optDouble("acc")); put("loc_ts", m.optLong("ts"))
            }
            "alert" -> {
                prefs.addEvent(m)
                val title = when (m.optString("kind")) {
                    "sos" -> "🚨 SOS de $name"
                    "battery" -> "🔋 $name: batería baja"
                    "shutdown" -> "📴 $name: teléfono apagándose"
                    else -> "Aviso de $name"
                }
                Notifier.alert(this, 41 + (m.optLong("ts") % 1000).toInt(), title, m.optString("text"))
            }
            "install_request" -> {
                prefs.addEvent(m.put("pending", true))
                Notifier.alert(this, 50, "$name quiere instalar una app", "Abre Control MamaOS para aprobar o rechazar.")
            }
            "installed" -> {
                prefs.addEvent(m)
                val ok = m.optBoolean("approved")
                Notifier.alert(this, 51, "$name instaló: ${m.optString("label")}",
                    if (ok) "Instalada durante el permiso que diste." else "⚠️ Se instaló SIN tu aprobación.")
            }
            "voice" -> onVoice(m)
            "voice_ack" -> {
                prefs.addEvent(m.put("text", "Escuchó tu mensaje de voz"))
                Notifier.alert(this, 52, "✅ $name escuchó tu mensaje", "")
            }
        }
    }
}
