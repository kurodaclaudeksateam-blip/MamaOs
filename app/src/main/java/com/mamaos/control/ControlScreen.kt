package com.mamaos.control

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.google.zxing.BarcodeFormat
import com.mamaos.core.CryptoBox
import com.mamaos.core.LauncherStyle
import com.mamaos.core.Pairing
import com.mamaos.core.Prefs
import com.mamaos.core.Relay
import com.mamaos.core.Services
import com.mamaos.senior.BigButton
import com.mamaos.senior.Section
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Paso inicial del rol Control: mostrar el QR que escanea el teléfono de Mamá. */
@Composable
fun ControlPairingScreen(prefs: Prefs, onDone: () -> Unit, onResetRole: () -> Unit) {
    val ctx = LocalContext.current
    var myName by remember { mutableStateOf(prefs.caregiverName.takeIf { it != "Familia" } ?: "") }
    var seniorName by remember { mutableStateOf(prefs.seniorName) }
    var qr by remember { mutableStateOf<String?>(null) }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Control MamaOS", fontSize = 30.sp, fontWeight = FontWeight.Black)
        if (!Relay(prefs).configured) {
            Text("⚠️ Falta configurar el servidor (MAMAOS_RELAY_URL / MAMAOS_RELAY_KEY en local.properties). Ver README.",
                color = Color(0xFFD32F2F))
        }
        OutlinedTextField(myName, { myName = it }, label = { Text("Tu nombre (lo verá ella, ej. María)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(seniorName, { seniorName = it }, label = { Text("Nombre de ella/él (ej. Mamá)") }, modifier = Modifier.fillMaxWidth())
        BigButton("Generar QR de emparejamiento") {
            prefs.seniorName = seniorName.ifBlank { "Mamá" }
            qr = Pairing.createAsControl(prefs, myName.ifBlank { "Familia" })
            val list = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
            perms.launch(list.toTypedArray())
            Services.start(ctx)
        }
        qr?.let { content ->
            val bmp = remember(content) { BarcodeEncoder().encodeBitmap(content, BarcodeFormat.QR_CODE, 800, 800).asImageBitmap() }
            Text("En el teléfono de ${prefs.seniorName}: MamaOS → Ajustes → \"Escanear QR\".", fontSize = 18.sp)
            Image(bmp, "QR", Modifier.fillMaxWidth().aspectRatio(1f))
            Text("🔒 Este QR contiene la clave secreta de cifrado. No lo compartas ni le tomes captura.", fontSize = 14.sp)
            BigButton("Ya lo escaneó → ir al panel") { onDone() }
        }
        OutlinedButton(onClick = onResetRole, modifier = Modifier.fillMaxWidth()) { Text("Cambiar rol de esta app") }
    }
}

/** Panel principal del familiar. */
@Composable
fun ControlScreen(prefs: Prefs, onRepair: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val relay = remember { Relay(prefs) }
    var status by remember { mutableStateOf(prefs.lastStatus) }
    var events by remember { mutableStateOf(prefs.events) }
    var lastSeen by remember { mutableLongStateOf(prefs.lastSeen) }
    var toast by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            status = prefs.lastStatus; events = prefs.events; lastSeen = prefs.lastSeen
        }
        prefs.registerListener(l)
        Services.start(ctx)
        onDispose { prefs.unregisterListener(l) }
    }

    fun send(m: JSONObject, ok: String) = scope.launch {
        val sent = withContext(Dispatchers.IO) { relay.send(m) }
        toast = if (sent) ok else "No se pudo enviar (¿sin internet?)"
    }

    val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale("es")) }
    val name = prefs.seniorName

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Teléfono de $name", fontSize = 28.sp, fontWeight = FontWeight.Black)
        if (toast.isNotEmpty()) Text(toast, color = Color(0xFF2E7D32))

        Section("Estado") {
            val online = lastSeen > 0 && System.currentTimeMillis() - lastSeen < 15 * 60_000
            Text(if (lastSeen == 0L) "Aún no se recibe nada" else "${if (online) "🟢 En línea" else "🔴 Sin conexión"} · último contacto ${fmt.format(Date(lastSeen))}")
            if (status.has("battery")) Text("🔋 Batería: ${status.optInt("battery")}%${if (status.optBoolean("charging")) " (cargando)" else ""}")
            if (status.has("model")) Text("📱 ${status.optString("model")}")
            Text("🛡️ Bloqueo de instalaciones: ${if (status.optBoolean("owner")) "activo" else "no configurado (ver README)"}")
            if (status.has("lat")) {
                Text("📍 Ubicación del ${fmt.format(Date(status.optLong("loc_ts")))} (±${status.optDouble("acc").toInt()} m)")
                BigButton("Ver en el mapa") {
                    val lat = status.optDouble("lat"); val lon = status.optDouble("lon")
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon($name)")))
                }
            }
            BigButton("Pedir ubicación y estado ahora") { send(JSONObject().put("t", "ping"), "Solicitud enviada") }
        }

        VoiceSection(prefs, name) { audio ->
            send(JSONObject().put("t", "voice").put("from", prefs.caregiverName).put("audio", CryptoBox.b64(audio)),
                "🎙️ Mensaje enviado. Se abrirá en pantalla completa en su teléfono.")
        }

        val pending = events.filter { it.optString("t") == "install_request" && it.optBoolean("pending") }
        if (pending.isNotEmpty()) Section("Solicitudes de instalación") {
            Text("$name pidió permiso para instalar una app (${fmt.format(Date(pending.last().optLong("ts")))}).")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    resolvePending(prefs)
                    send(JSONObject().put("t", "install_decision").put("approved", true).put("minutes", 15), "Aprobado por 15 minutos")
                }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))) { Text("Aprobar 15 min") }
                Button(onClick = {
                    resolvePending(prefs)
                    send(JSONObject().put("t", "install_decision").put("approved", false), "Rechazado")
                }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))) { Text("Rechazar") }
            }
        }

        RemoteLauncherSection(prefs) { m -> send(m, "Ajustes enviados al teléfono de $name") }

        com.mamaos.senior.UpdateSection()

        Section("Historial") {
            if (events.isEmpty()) Text("Sin avisos todavía.")
            events.reversed().take(30).forEach { e ->
                val label = when (e.optString("t")) {
                    "install_request" -> "Pidió instalar una app"
                    "installed" -> "Instaló ${e.optString("label")}${if (e.optBoolean("approved")) "" else " ⚠️ sin aprobación"}"
                    else -> e.optString("text")
                }
                Text("${fmt.format(Date(e.optLong("ts")))} · $label", fontSize = 15.sp)
            }
        }

        OutlinedButton(onClick = onRepair, modifier = Modifier.fillMaxWidth()) { Text("Volver a emparejar / cambiar rol") }
    }
}

private fun resolvePending(prefs: Prefs) {
    prefs.events = prefs.events.map { if (it.optString("t") == "install_request") it.put("pending", false) else it }
}

@Composable
private fun VoiceSection(prefs: Prefs, name: String, onSend: (ByteArray) -> Unit) {
    val ctx = LocalContext.current
    val recorder = remember { VoiceRecorder(ctx) }
    var recording by remember { mutableStateOf(false) }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    Section("Mensaje de voz") {
        Text("Se abre a pantalla completa en el teléfono de $name con un botón grande para escucharlo.")
        Button(
            onClick = {
                if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    mic.launch(Manifest.permission.RECORD_AUDIO); return@Button
                }
                if (!recording) { runCatching { recorder.start(); recording = true } }
                else { recording = false; recorder.stop()?.let(onSend) }
            },
            modifier = Modifier.fillMaxWidth().height(80.dp),
            colors = ButtonDefaults.buttonColors(containerColor = if (recording) Color(0xFFD32F2F) else Color(0xFF1565C0))
        ) { Text(if (recording) "⏹  DETENER Y ENVIAR" else "🎙️  GRABAR MENSAJE", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
        Text("$name también puede responderte con voz; te llega a pantalla completa.", fontSize = 14.sp)
        if (prefs.pendingVoice?.let { java.io.File(it).exists() } == true) OutlinedButton(
            onClick = {
                ctx.startActivity(Intent(ctx, com.mamaos.senior.VoiceMessageActivity::class.java)
                    .putExtra("path", prefs.pendingVoice).putExtra("from", name).putExtra("ring", false))
            }, modifier = Modifier.fillMaxWidth().height(60.dp)
        ) { Text("▶  Escuchar el último mensaje de $name", fontSize = 18.sp) }
    }
}

private val COMMON_APPS = listOf(
    "WhatsApp" to "com.whatsapp",
    "YouTube" to "com.google.android.youtube",
    "Teléfono" to "com.google.android.dialer",
    "Facebook" to "com.facebook.katana",
    "Messenger" to "com.facebook.orca",
    "Spotify" to "com.spotify.music",
)

@Composable
private fun RemoteLauncherSection(prefs: Prefs, onSend: (JSONObject) -> Unit) {
    var style by remember { mutableStateOf(LauncherStyle.OSCURO) }
    var pkg by remember { mutableStateOf("com.whatsapp") }
    var label by remember { mutableStateOf("WhatsApp") }
    var size by remember { mutableStateOf(com.mamaos.core.UiSize.NORMAL) }
    var mode by remember { mutableStateOf(com.mamaos.core.ThemeMode.AUTO) }
    var high by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    Section("Pantalla de inicio (a distancia)") {
        LauncherStyle.entries.forEach { s ->
            Row(Modifier.fillMaxWidth().clickable { style = s }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = style == s, onClick = { style = s }); Text(s.label)
            }
        }
        if (style == LauncherStyle.UN_BOTON) {
            Text("App del botón único:", fontWeight = FontWeight.Bold)
            COMMON_APPS.forEach { (l, p) ->
                Row(Modifier.fillMaxWidth().clickable { pkg = p; label = l }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = pkg == p, onClick = { pkg = p; label = l }); Text(l)
                }
            }
            OutlinedTextField(pkg, { pkg = it.trim() }, label = { Text("…o paquete de otra app") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(label, { label = it }, label = { Text("Texto del botón") }, modifier = Modifier.fillMaxWidth())
        }
        Text("Tamaño:", fontWeight = FontWeight.Bold)
        com.mamaos.core.UiSize.entries.forEach { s ->
            Row(Modifier.fillMaxWidth().clickable { size = s }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = size == s, onClick = { size = s }); Text(s.label)
            }
        }
        Text("Modo:", fontWeight = FontWeight.Bold)
        com.mamaos.core.ThemeMode.entries.forEach { m ->
            Row(Modifier.fillMaxWidth().clickable { mode = m }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = mode == m, onClick = { mode = m }); Text(m.label)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = high, onCheckedChange = { high = it }); Spacer(Modifier.width(10.dp)); Text("Alto contraste")
        }
        OutlinedTextField(newPin, { newPin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN nuevo de ajustes (opcional, 4 a 8 dígitos)") },
            modifier = Modifier.fillMaxWidth())
        BigButton("Enviar al teléfono") {
            val m = JSONObject().put("t", "settings").put("style", style.name)
                .put("ui_size", size.name).put("theme_mode", mode.name).put("high_contrast", high)
            if (style == LauncherStyle.UN_BOTON) m.put("single_pkg", pkg).put("single_label", label)
            if (newPin.length >= 4) m.put("pin", newPin)
            onSend(m); newPin = ""
        }
    }
}
