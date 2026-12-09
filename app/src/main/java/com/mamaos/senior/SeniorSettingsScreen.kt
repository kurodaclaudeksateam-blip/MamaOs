package com.mamaos.senior

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.mamaos.core.Favorite
import com.mamaos.core.LauncherStyle
import com.mamaos.core.Pairing
import com.mamaos.core.Prefs
import com.mamaos.core.Services

/**
 * Configuración del teléfono de Mamá (la usa el familiar, protegida con PIN).
 * También es el asistente inicial: permisos → escanear QR de Control → launcher predeterminado.
 */
@Composable
fun SeniorSettingsScreen(prefs: Prefs, onDone: () -> Unit, onResetRole: () -> Unit) {
    val ctx = LocalContext.current
    var paired by remember { mutableStateOf(prefs.isPaired) }
    var style by remember { mutableStateOf(prefs.style) }
    var pickApp by remember { mutableStateOf(false) }
    var singleLabel by remember { mutableStateOf(prefs.singleButtonLabel) }
    var optimizeResult by remember { mutableStateOf<List<Optimizer.Step>?>(null) }
    var pin by remember { mutableStateOf(prefs.pin) }
    var favs by remember { mutableStateOf(prefs.favorites) }
    var msg by remember { mutableStateOf("") }

    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Services.start(ctx)
    }
    val bgLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        val text = r.contents ?: return@rememberLauncherForActivityResult
        paired = Pairing.acceptAsSenior(prefs, text)
        msg = if (paired) "✅ Emparejado con ${prefs.caregiverName}" else "❌ Ese QR no es de Control MamaOS"
        if (paired) Services.start(ctx)
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Ajustes de MamaOS", fontSize = 30.sp, fontWeight = FontWeight.Black)
        if (msg.isNotEmpty()) Text(msg, fontSize = 18.sp)

        Section("1. Permisos") {
            BigButton("Conceder permisos (ubicación, llamadas, notificaciones)") {
                val list = mutableListOf(
                    Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.CALL_PHONE, Manifest.permission.CAMERA,
                )
                if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
                perms.launch(list.toTypedArray())
            }
            if (Build.VERSION.SDK_INT >= 29) BigButton("Ubicación: \"Permitir todo el tiempo\"") {
                bgLocation.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= 34) BigButton("Permitir mensajes de voz a pantalla completa") {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}")))
            }
            BigButton("Quitar ahorro de batería para MamaOS") {
                runCatching {
                    ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                }
            }
        }

        Section("2. Emparejar con Control MamaOS") {
            Text(if (paired) "Emparejado con: ${prefs.caregiverName}" else "Abre MamaOS en el teléfono del familiar, elige \"Control\" y escanea su QR.")
            BigButton(if (paired) "Volver a emparejar (escanear QR)" else "Escanear QR") {
                scan.launch(ScanOptions().setPrompt("Escanea el QR de Control MamaOS").setBeepEnabled(false).setOrientationLocked(true))
            }
        }

        Section("3. Pantalla de inicio") {
            BigButton("Poner MamaOS como pantalla de inicio") {
                Services.setHomeEnabled(ctx, true)
                ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            }
            Text("Estilo:", fontWeight = FontWeight.Bold)
            LauncherStyle.entries.forEach { s ->
                Row(Modifier.fillMaxWidth().clickable { style = s; prefs.style = s }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = style == s, onClick = { style = s; prefs.style = s })
                    Text(s.label, fontSize = 20.sp)
                }
            }
            if (style == LauncherStyle.UN_BOTON) {
                BigButton("App del botón único: $singleLabel") { pickApp = true }
            }
        }

        Section("4. Contactos grandes en pantalla") {
            favs.forEachIndexed { i, f ->
                Text("${f.name} (${f.relation}) — ${f.phone}", fontSize = 18.sp)
                TextButton(onClick = { favs = favs.filterIndexed { j, _ -> j != i }; prefs.favorites = favs }) { Text("Quitar") }
            }
            if (favs.size < 4) AddFavorite { favs = favs + it; prefs.favorites = favs }
            Text("El primer contacto es al que llama el botón S.O.S.", fontSize = 14.sp)
        }

        Section("5. Optimizar el teléfono (ADB)") {
            Text("Activa Opciones de desarrollador (toca 7 veces \"Número de compilación\"), luego \"Depuración USB\" o \"Depuración inalámbrica\" y desde la PC ejecuta tools/optimizar.ps1, o estos comandos:")
            Text(Optimizer.PC_COMMANDS, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            Text("Permisos ADB: ${if (Optimizer.hasSecure(ctx)) "✅" else "❌"}   Protección de instalaciones: ${if (InstallGuard.isOwner(ctx)) "✅" else "❌"}")
            BigButton("Abrir Opciones de desarrollador") {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            }
            BigButton("Aplicar optimizaciones ahora") {
                optimizeResult = Optimizer.applyAll(ctx)
                InstallGuard.lock(ctx)
            }
            optimizeResult?.forEach { Text("${if (it.ok) "✅" else "❌"} ${it.name}") }
        }

        Section("6. Seguridad") {
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN de ajustes") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            BigButton("Guardar PIN") { if (pin.length >= 4) { prefs.pin = pin; msg = "PIN guardado" } }
            OutlinedButton(onClick = {
                Services.setHomeEnabled(ctx, false); onResetRole()
            }, modifier = Modifier.fillMaxWidth()) { Text("Cambiar rol de esta app") }
        }

        Button(onClick = { Services.start(ctx); onDone() }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
            Text("LISTO", fontSize = 24.sp, fontWeight = FontWeight.Black)
        }
    }

    if (pickApp) AppPickerDialog(onDismiss = { pickApp = false }) { a ->
        prefs.singleButtonPackage = a.pkg; prefs.singleButtonLabel = a.label
        singleLabel = a.label; pickApp = false
    }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
fun BigButton(text: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(text, fontSize = 17.sp) }
}

@Composable
private fun AddFavorite(onAdd: (Favorite) -> Unit) {
    var name by remember { mutableStateOf("") }
    var rel by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    OutlinedTextField(name, { name = it }, label = { Text("Nombre (ej. María)") }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(rel, { rel = it }, label = { Text("Relación (ej. Hija)") }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(phone, { phone = it }, label = { Text("Teléfono") }, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
    BigButton("Agregar contacto") {
        if (name.isNotBlank() && phone.isNotBlank()) { onAdd(Favorite(name.trim(), phone.trim(), rel.trim())); name = ""; rel = ""; phone = "" }
    }
}

@Composable
fun AppPickerDialog(onDismiss: () -> Unit, onPick: (AppEntry) -> Unit) {
    val ctx = LocalContext.current
    val apps = remember { AppLauncher.installedApps(ctx) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿Qué app abre el botón?") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                apps.forEach { a ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(a) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(remember(a.pkg) { a.icon.toBitmap(96, 96).asImageBitmap() }, null, Modifier.size(40.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(a.label, fontSize = 18.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
