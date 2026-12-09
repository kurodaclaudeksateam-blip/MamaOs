package com.mamaos.senior

import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import com.mamaos.core.Prefs
import com.mamaos.core.Relay
import org.json.JSONObject
import kotlin.concurrent.thread

/** Pantalla completa: "Tienes un mensaje de voz de ___" con un botón gigante para escucharlo. */
class VoiceMessageActivity : ComponentActivity() {
    private var player: MediaPlayer? = null
    private var ring: Ringtone? = null
    private var acked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val path = intent.getStringExtra("path") ?: Prefs(this).pendingVoice
        val from = intent.getStringExtra("from") ?: Prefs(this).caregiverName

        // Suena como una llamada hasta que la acepte
        ring = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
        runCatching { ring?.play() }

        setContent {
            var playing by remember { mutableStateOf(false) }
            Column(
                Modifier.fillMaxSize().background(Color(0xFF0D1B2A)).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                Text("Mensaje de voz de", color = Color.White, fontSize = 34.sp, textAlign = TextAlign.Center)
                Text(from, color = Color(0xFFFFD54F), fontSize = 52.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                Button(
                    onClick = { playing = true; play(path) { playing = false } },
                    modifier = Modifier.fillMaxWidth().height(200.dp),
                    shape = RoundedCornerShape(32.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                ) {
                    Text(if (playing) "ESCUCHANDO…" else if (acked) "▶  OTRA VEZ" else "▶  ESCUCHAR",
                        fontSize = 46.sp, fontWeight = FontWeight.Black, color = Color.White)
                }
                Button(
                    onClick = { finish() },
                    modifier = Modifier.fillMaxWidth().height(110.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF455A64))
                ) { Text("CERRAR", fontSize = 36.sp, fontWeight = FontWeight.Bold, color = Color.White) }
            }
        }
    }

    private fun play(path: String?, onDone: () -> Unit) {
        runCatching { ring?.stop() }
        if (path == null) return onDone()
        val am = getSystemService(AudioManager::class.java)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
        player?.release()
        player = MediaPlayer().apply {
            setDataSource(path)
            setOnCompletionListener { onDone() }
            prepare(); start()
        }
        if (!acked) {
            acked = true
            val prefs = Prefs(this)
            thread { Relay(prefs).send(JSONObject().put("t", "voice_ack")) }
        }
    }

    override fun onDestroy() {
        runCatching { ring?.stop() }
        player?.release()
        super.onDestroy()
    }
}
