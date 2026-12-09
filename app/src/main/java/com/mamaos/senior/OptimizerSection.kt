package com.mamaos.senior

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/** Optimizador sin PC: guía para iniciar Shizuku y lista de optimizaciones con "deshacer". */
@Composable
fun OptimizerSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(ShizukuShell.state(ctx)) }
    var selected by remember { mutableStateOf(Optimizer.steps.filter { it.defaultOn }.map { it.id }.toSet()) }
    var running by remember { mutableStateOf(false) }
    var log by remember { mutableStateOf<List<Optimizer.Log>>(emptyList()) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state = ShizukuShell.state(ctx) }
    DisposableEffect(Unit) {
        val permL = Shizuku.OnRequestPermissionResultListener { _, _ -> state = ShizukuShell.state(ctx) }
        val aliveL = Shizuku.OnBinderReceivedListener { state = ShizukuShell.state(ctx) }
        val deadL = Shizuku.OnBinderDeadListener { state = ShizukuShell.state(ctx) }
        Shizuku.addRequestPermissionResultListener(permL)
        Shizuku.addBinderReceivedListenerSticky(aliveL)
        Shizuku.addBinderDeadListener(deadL)
        onDispose {
            Shizuku.removeRequestPermissionResultListener(permL)
            Shizuku.removeBinderReceivedListener(aliveL)
            Shizuku.removeBinderDeadListener(deadL)
        }
    }

    fun run(undo: Boolean) {
        running = true
        scope.launch {
            log = withContext(Dispatchers.IO) { Optimizer.apply(ctx, selected, undo) }
            running = false
        }
    }

    Section("Optimizar el teléfono (opcional)") {
        Text("Paso opcional: MamaOS funciona igual sin esto. Sirve para que el teléfono vaya más rápido y se lea mejor, " +
            "usando Shizuku desde el propio teléfono (sin PC). Puedes saltarlo y tocar LISTO.", fontSize = 14.sp)
        val color = if (state == ShizukuShell.State.READY) Color(0xFF2E7D32) else Color(0xFFC62828)
        Text(
            "Shizuku: ${state.label}" + if (state == ShizukuShell.State.READY) (if (ShizukuShell.isRoot()) " (root)" else " (ADB)") else "",
            color = color, fontWeight = FontWeight.Bold
        )
        when (state) {
            ShizukuShell.State.NOT_INSTALLED -> {
                Text("1. Instala Shizuku (gratis) desde la Play Store.")
                BigButton("Instalar Shizuku") {
                    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${ShizukuShell.PKG}"))
                    val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
                    runCatching { ctx.startActivity(market) }.onFailure { runCatching { ctx.startActivity(web) } }
                }
            }
            ShizukuShell.State.NOT_RUNNING -> {
                Text(
                    "2. Inícialo sin PC:\n" +
                        "• Ajustes → Acerca del teléfono → toca 7 veces \"Número de compilación\".\n" +
                        "• Opciones de desarrollador → activa \"Depuración inalámbrica\" (con WiFi).\n" +
                        "• Abre Shizuku → \"Iniciar con depuración inalámbrica\" → \"Emparejar\" y escribe el código en la notificación.\n" +
                        "• Vuelve aquí.", fontSize = 15.sp
                )
                BigButton("Abrir Opciones de desarrollador") {
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                        .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) } }
                }
                BigButton("Abrir Shizuku") {
                    ctx.packageManager.getLaunchIntentForPackage(ShizukuShell.PKG)?.let { ctx.startActivity(it) }
                }
            }
            ShizukuShell.State.NO_PERMISSION -> {
                Text("3. Permite que MamaOS use Shizuku.")
                BigButton("Dar permiso a MamaOS") { ShizukuShell.requestPermission() }
            }
            ShizukuShell.State.READY -> {
                Text("Elige qué optimizar:", fontWeight = FontWeight.Bold)
                Optimizer.steps.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            selected = if (s.id in selected) selected - s.id else selected + s.id
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = s.id in selected, onCheckedChange = {
                            selected = if (it) selected + s.id else selected - s.id
                        })
                        Column {
                            Text(s.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            Text(s.detail, fontSize = 13.sp)
                        }
                    }
                }
                Button(
                    onClick = { run(undo = false) }, enabled = !running && selected.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(60.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                ) { Text(if (running) "Optimizando…" else "OPTIMIZAR AHORA", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(onClick = { run(undo = true) }, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                    Text("Deshacer los pasos marcados")
                }
            }
        }
        if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
        log.forEach { Text("${if (it.ok) "✅" else "❌"} ${it.step}: ${it.detail}", fontSize = 14.sp) }
        if (state != ShizukuShell.State.READY) {
            TextButton(onClick = { state = ShizukuShell.state(ctx) }) { Text("Volver a comprobar") }
        }
    }
}
