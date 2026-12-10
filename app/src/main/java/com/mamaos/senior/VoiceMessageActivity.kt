package com.mamaos.senior

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mamaos.control.VoiceRecorder
import com.mamaos.core.CryptoBox
import com.mamaos.core.Prefs
import com.mamaos.core.Relay
import com.mamaos.core.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Mensajes de voz a pantalla completa, en los dos sentidos.
 *  - Recibido: "Mensaje de voz de ___" con ESCUCHAR y RESPONDER (grabar y enviar).
 *  - Nuevo (record=true): botón gigante GRABAR para mandar un mensaje al otro teléfono.
 * Lo usan Mamá (responde a Control) y Control (escucha y responde a Mamá).
 */
class VoiceMessageActivity : ComponentActivity() {
    private var player: MediaPlayer? = null
    private var ring: Ringtone? = null
    private var acked = false
    private val recorder by lazy { VoiceRecorder(this) }

    companion object {
        fun record(ctx: Context) = ctx.startActivity(
            Intent(ctx, VoiceMessageActivity::class.java).putExtra("record", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val prefs = Prefs(this)
        val recordOnly = intent.getBooleanExtra("record", false)
        val path = if (recordOnly) null else intent.getStringExtra("path") ?: prefs.pendingVoice
        val other = if (prefs.role == Role.SENIOR) prefs.caregiverName else prefs.seniorName
        val from = intent.getStringExtra("from") ?: other

        // Un mensaje recibido suena como una llamada hasta que se acepte
        if (!recordOnly && intent.getBooleanExtra("ring", true)) {
            ring = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            runCatching { ring?.play() }
        }

        setContent {
            var playing by remember { mutableStateOf(false) }
            var recording by remember { mutableStateOf(false) }
            var secs by remember { mutableIntStateOf(0) }
            var status by remember { mutableStateOf("") }
            val scope = rememberCoroutineScope()
            val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                if (ok) { runCatching { recorder.start(); recording = true; secs = 0; status = "" } }
                else status = "Falta permiso de micrófono"
            }
            LaunchedEffect(recording) { while (recording) { delay(1000); secs++; if (secs >= 60) break } }

            fun toggleRecord() {
                runCatching { ring?.stop() }
                if (!recording) {
                    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        runCatching { recorder.start(); recording = true; secs = 0; status = "" }.onFailure { status = "No se pudo grabar" }
                    } else micPerm.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    recording = false
                    val audio = recorder.stop()
                    if (audio == null) { status = "No se grabó nada"; return }
                    status = "Enviando…"
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            val m = JSONObject().put("t", "voice").put("audio", CryptoBox.b64(audio))
                            if (prefs.role == Role.CONTROL) m.put("from", prefs.caregiverName)
                            Relay(prefs).send(m)
                        }
                        status = if (ok) "✓ Enviado a $other" else "No se pudo enviar. Revisa el internet."
                    }
                }
            }

            Column(
                Modifier.fillMaxSize().background(Color(0xFF0D1B2A)).systemBarsPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                Text(if (recordOnly) "Mensaje de voz para" else "Mensaje de voz de", color = Color.White, fontSize = 34.sp, textAlign = TextAlign.Center)
                Text(if (recordOnly) other else from, color = Color(0xFFFFD54F), fontSize = 52.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                if (!recordOnly) Button(
                    onClick = { playing = true; play(path) { playing = false } },
                    enabled = !recording,
                    modifier = Modifier.fillMaxWidth().height(170.dp),
                    shape = RoundedCornerShape(32.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                ) {
                    Text(if (playing) "ESCUCHANDO…" else if (acked) "▶  OTRA VEZ" else "▶  ESCUCHAR",
                        fontSize = 44.sp, fontWeight = FontWeight.Black, color = Color.White)
                }
                Button(
                    onClick = { toggleRecord() },
                    modifier = Modifier.fillMaxWidth().height(if (recordOnly) 220.dp else 150.dp),
                    shape = RoundedCornerShape(32.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (recording) Color(0xFFC62828) else Color(0xFF1565C0))
                ) {
                    Text(if (recording) "⏹  ENVIAR (%d s)".format(secs) else if (recordOnly) "🎙  GRABAR" else "🎙  RESPONDER",
                        fontSize = 40.sp, fontWeight = FontWeight.Black, color = Color.White, textAlign = TextAlign.Center)
                }
                if (status.isNotEmpty() || recording) Text(if (recording) "Habla ahora… toca ENVIAR al terminar" else status,
                    color = Color.White, fontSize = 24.sp, textAlign = TextAlign.Center)
                Button(
                    onClick = { if (recording) { recording = false; recorder.stop() }; finish() },
                    modifier = Modifier.fillMaxWidth().height(100.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF455A64))
                ) { Text("CERRAR", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White) }
            }
        }
    }

    private fun play(path: String?, onDone: () -> Unit) {
        runCatching { ring?.stop() }
        if (path == null) return onDone()
        val am = getSystemService(AudioManager::class.java)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
        player?.release()
        player = runCatching {
            MediaPlayer().apply {
                setDataSource(path)
                setOnCompletionListener { onDone() }
                prepare(); start()
            }
        }.getOrElse { onDone(); null }
        val prefs = Prefs(this)
        if (!acked && prefs.role == Role.SENIOR) {
            acked = true
            kotlin.concurrent.thread { Relay(prefs).send(JSONObject().put("t", "voice_ack")) }
        } else acked = true
    }

    override fun onDestroy() {
        runCatching { ring?.stop() }
        player?.release()
        super.onDestroy()
    }
}
