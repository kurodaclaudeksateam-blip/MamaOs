package com.mamaos.senior

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.mamaos.BuildConfig
import com.mamaos.core.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ajustes → Actualizaciones: busca la última versión en Supabase, la descarga y abre el instalador. */
@Composable
fun UpdateSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("Buscando actualizaciones…") }
    var release by remember { mutableStateOf<Updater.Release?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pct by remember { mutableIntStateOf(-1) }

    suspend fun check() {
        busy = true; status = "Buscando actualizaciones…"
        val r = withContext(Dispatchers.IO) { Updater.latest() }
        release = r?.takeIf { Updater.isNewer(it) }
        status = when {
            r == null -> "No se pudo revisar. Necesitas internet (WiFi o datos)."
            release != null -> "Hay una versión nueva: ${r.name}"
            else -> "Tienes la versión más reciente."
        }
        busy = false
    }
    LaunchedEffect(Unit) { check() }

    Section("Actualizaciones") {
        val flavor = if (BuildConfig.STANDALONE) "Basic" else "Pro"
        Text("Versión instalada: MamaOS $flavor ${BuildConfig.VERSION_NAME}", fontSize = 16.sp)
        Text(status, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        release?.notes?.takeIf { it.isNotBlank() }?.let { Text("Novedades: $it", fontSize = 15.sp) }
        if (busy && pct >= 0) LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth())
        val r = release
        if (r != null) BigButton(if (busy) "Descargando… ${if (pct >= 0) "$pct%" else ""}" else "Descargar e instalar ${r.name}") {
            if (busy) return@BigButton
            if (!Updater.canInstall(ctx)) {
                status = "Primero permite que MamaOS instale actualizaciones (activa el interruptor y vuelve)."
                Updater.openInstallPermission(ctx); return@BigButton
            }
            busy = true; pct = 0
            scope.launch {
                val f = withContext(Dispatchers.IO) { Updater.download(ctx, r) { p -> pct = p } }
                busy = false
                if (f == null) status = "La descarga falló. Intenta de nuevo."
                else { status = "Toca \"Actualizar\" en la ventana de Android."; Updater.install(ctx, f) }
            }
        } else OutlinedButton(onClick = { scope.launch { check() } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("Buscar actualización")
        }
    }
}
