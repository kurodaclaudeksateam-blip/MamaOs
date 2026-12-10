package com.mamaos.senior

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.mamaos.R
import com.mamaos.core.Notifier
import com.mamaos.core.Prefs
import com.mamaos.core.Role
import kotlinx.coroutines.delay

/**
 * Pantalla grande para llamadas entrantes, junto al launcher.
 * Escucha el estado del teléfono; cuando suena abre CallActivity a pantalla completa
 * (también con el teléfono bloqueado) con botones gigantes CONTESTAR / COLGAR.
 */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val prefs = Prefs(ctx)
        if (prefs.role != Role.SENIOR || !prefs.bigCallScreen) return
        when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                @Suppress("DEPRECATION")
                val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                // Llegan dos avisos (sin y con número): se abre con el primero y se actualiza con el segundo
                if (number != null) prefs.lastCallNumber = number
                else if (System.currentTimeMillis() - prefs.lastCallAt > 5_000) prefs.lastCallNumber = ""
                prefs.lastCallAt = System.currentTimeMillis()
                CallUi.show(ctx)
            }
            // Si contestaron desde la app del sistema, se vuelve a mostrar la pantalla grande (con COLGAR y ALTAVOZ)
            TelephonyManager.EXTRA_STATE_OFFHOOK ->
                if (System.currentTimeMillis() - prefs.lastCallAt < 120_000) runCatching {
                    ctx.startActivity(Intent(ctx, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                }
            TelephonyManager.EXTRA_STATE_IDLE -> { CallUi.cancel(ctx); prefs.lastCallAt = 0 }
        }
    }
}

object CallUi {
    private const val NOTIF_ID = 60

    fun show(ctx: Context) {
        val open = Intent(ctx, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(ctx, 60, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, Notifier.CH_CALL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Llamada de ${callerName(ctx)}")
            .setContentText("Toca para contestar con botones grandes")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(NOTIF_ID, n) }
        runCatching { ctx.startActivity(open) } // si el launcher está visible, se abre directo
    }

    fun cancel(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)

    /** Nombre del contacto grande que coincide con el número (últimos 8 dígitos), o el número. */
    fun callerName(ctx: Context): String {
        val prefs = Prefs(ctx)
        val num = prefs.lastCallNumber
        if (num.isBlank()) return "un número"
        val key = num.filter(Char::isDigit).takeLast(8)
        return prefs.favorites.firstOrNull { it.phone.filter(Char::isDigit).takeLast(8) == key && key.length >= 6 }
            ?.let { if (it.relation.isNotBlank()) "${it.name} (${it.relation})" else it.name } ?: num
    }

    fun hasPhonePerms(ctx: Context) = listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS)
        .all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
}

class CallActivity : ComponentActivity() {
    private val telecom by lazy { getSystemService(TelecomManager::class.java) }
    private val tm by lazy { getSystemService(TelephonyManager::class.java) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            var state by remember { mutableIntStateOf(callState()) }
            var answered by remember { mutableStateOf(false) }
            var seconds by remember { mutableIntStateOf(0) }
            var speaker by remember { mutableStateOf(false) }
            var name by remember { mutableStateOf(CallUi.callerName(this)) }
            LaunchedEffect(Unit) {
                var idleTicks = 0
                while (true) {
                    delay(500)
                    state = callState(); name = CallUi.callerName(this@CallActivity)
                    if (state == TelephonyManager.CALL_STATE_OFFHOOK) answered = true
                    if (state == TelephonyManager.CALL_STATE_IDLE) { if (++idleTicks >= 3) { CallUi.cancel(this@CallActivity); finish(); break } } else idleTicks = 0
                }
            }
            LaunchedEffect(answered) { while (answered) { delay(1000); seconds++ } }

            Column(
                Modifier.fillMaxSize().background(Color(0xFF0D1B2A)).systemBarsPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                Text(if (answered) "EN LLAMADA CON" else "TE ESTÁ LLAMANDO", color = Color.White, fontSize = 32.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(name, color = Color(0xFFFFD54F), fontSize = 50.sp, fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center, lineHeight = 56.sp)
                if (answered) Text("%d:%02d".format(seconds / 60, seconds % 60), color = Color.White, fontSize = 40.sp)
                if (!answered) BigCallButton("CONTESTAR", Icons.Filled.Call, Color(0xFF2E7D32)) {
                    answer(); answered = true
                } else BigCallButton(if (speaker) "ALTAVOZ ✓" else "ALTAVOZ", Icons.Filled.VolumeUp,
                    if (speaker) Color(0xFF1565C0) else Color(0xFF455A64), height = 130) {
                    speaker = !speaker; setSpeaker(speaker)
                }
                BigCallButton("COLGAR", Icons.Filled.CallEnd, Color(0xFFC62828)) { hangUp() }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun callState(): Int = runCatching { tm.callState }.getOrDefault(TelephonyManager.CALL_STATE_IDLE)

    @SuppressLint("MissingPermission")
    private fun answer() {
        runCatching { telecom.acceptRingingCall() }
        // La app de teléfono del sistema puede ponerse encima: volvemos a traer la pantalla grande.
        window.decorView.postDelayed({
            runCatching { startActivity(Intent(this, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }, 900)
    }

    @SuppressLint("MissingPermission")
    private fun hangUp() {
        val ok = Build.VERSION.SDK_INT >= 28 && runCatching { telecom.endCall() }.getOrDefault(false)
        if (!ok) android.widget.Toast.makeText(this, "Cuelga desde la pantalla del teléfono", android.widget.Toast.LENGTH_LONG).show()
        CallUi.cancel(this); finish()
    }

    private fun setSpeaker(on: Boolean) {
        val am = getSystemService(AudioManager::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                if (on) am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    ?.let { am.setCommunicationDevice(it) }
                else am.clearCommunicationDevice()
            } else @Suppress("DEPRECATION") { am.isSpeakerphoneOn = on }
        }
    }
}

@Composable
private fun BigCallButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, height: Int = 170, onClick: () -> Unit) {
    Button(
        onClick = onClick, modifier = Modifier.fillMaxWidth().height(height.dp),
        shape = RoundedCornerShape(36.dp), colors = ButtonDefaults.buttonColors(containerColor = color)
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(64.dp))
        Spacer(Modifier.width(16.dp))
        Text(text, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Black)
    }
}
