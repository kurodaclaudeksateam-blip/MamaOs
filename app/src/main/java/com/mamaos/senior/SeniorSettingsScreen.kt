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
import com.mamaos.BuildConfig.STANDALONE
import com.mamaos.core.Favorite
import com.mamaos.core.HomeDefaults
import com.mamaos.core.HomeItem
import com.mamaos.core.LauncherStyle
import com.mamaos.core.ThemeMode
import com.mamaos.core.UiSize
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

        Section("Permisos") {
            BigButton(if (STANDALONE) "Conceder permisos (llamadas, notificaciones)" else "Conceder permisos (ubicación, llamadas, micrófono, notificaciones)") {
                val list = mutableListOf(
                    Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE,
                    Manifest.permission.READ_CALL_LOG, Manifest.permission.ANSWER_PHONE_CALLS,
                )
                if (!STANDALONE) list += listOf(
                    Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO,
                )
                if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
                perms.launch(list.toTypedArray())
            }
            if (!STANDALONE && Build.VERSION.SDK_INT >= 29) BigButton("Ubicación: \"Permitir todo el tiempo\"") {
                bgLocation.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= 34) BigButton(if (STANDALONE) "Permitir llamadas a pantalla completa" else "Permitir llamadas y mensajes de voz a pantalla completa") {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}")))
            }
            BigButton("Quitar ahorro de batería para MamaOS") {
                runCatching {
                    ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                }
            }
        }

        if (!STANDALONE) Section("Emparejar con Control MamaOS") {
            Text(if (paired) "Emparejado con: ${prefs.caregiverName}" else "Abre MamaOS en el teléfono del familiar, elige \"Control\" y escanea su QR.")
            BigButton(if (paired) "Volver a emparejar (escanear QR)" else "Escanear QR") {
                scan.launch(ScanOptions().setPrompt("Escanea el QR de Control MamaOS").setBeepEnabled(false).setOrientationLocked(true))
            }
        }

        Section("Pantalla de inicio") {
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
        }

        HomeItemsEditor(prefs, style)

        Section("Tamaño, modo y contraste") {
            DisplayOptions(prefs)
            Text("Mamá también puede cambiarlo sola con el botón PANTALLA (si está en su pantalla de inicio).", fontSize = 14.sp)
        }

        Section("Contactos grandes en pantalla") {
            favs.forEachIndexed { i, f ->
                Text("${f.name} (${f.relation}) — ${f.phone}", fontSize = 18.sp)
                TextButton(onClick = { favs = favs.filterIndexed { j, _ -> j != i }; prefs.favorites = favs }) { Text("Quitar") }
            }
            if (favs.size < 4) AddFavorite { favs = favs + it; prefs.favorites = favs }
            Text("El primer contacto es al que llama el botón S.O.S.", fontSize = 14.sp)
        }

        Section("Llamadas entrantes") {
            var big by remember { mutableStateOf(prefs.bigCallScreen) }
            Row(Modifier.fillMaxWidth().clickable { big = !big; prefs.bigCallScreen = big }, verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = big, onCheckedChange = { big = it; prefs.bigCallScreen = it })
                Spacer(Modifier.width(12.dp))
                Text("Pantalla grande al recibir llamadas: nombre del contacto y botones gigantes CONTESTAR / COLGAR", fontSize = 17.sp)
            }
            if (!CallUi.hasPhonePerms(ctx)) Text("⚠ Falta conceder los permisos de llamadas (botón de arriba, en Permisos).",
                fontSize = 15.sp, color = MaterialTheme.colorScheme.error)
        }

        OptimizerSection()

        UpdateSection()

        Section("Seguridad") {
            Text("El PIN protege esta pantalla de ajustes. Para entrar desde el launcher, mantén presionada la hora.", fontSize = 15.sp)
            if (prefs.pinIsDefault) Text("⚠ Aún usas el PIN de fábrica 1234. Cámbialo para que nadie mueva los ajustes.",
                fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN de ajustes") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            BigButton("Guardar PIN") { if (pin.length >= 4) { prefs.pin = pin; msg = "PIN guardado" } }
            if (!STANDALONE) OutlinedButton(onClick = {
                Services.setHomeEnabled(ctx, false); onResetRole()
            }, modifier = Modifier.fillMaxWidth()) { Text("Cambiar rol de esta app") }
        }

        Button(onClick = { Services.start(ctx); onDone() }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
            Text("LISTO", fontSize = 24.sp, fontWeight = FontWeight.Black)
        }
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

/** Elige qué botones muestra cada estilo (hasta 12, o hasta 4 en "Botones gigantes") y en qué orden. */
@Composable
fun HomeItemsEditor(prefs: Prefs, style: LauncherStyle) {
    var items by remember(style) { mutableStateOf(prefs.homeItems(style)) }
    var picking by remember { mutableStateOf(false) }
    val max = if (style == LauncherStyle.UN_BOTON) HomeDefaults.MAX_BUTTONS else HomeDefaults.MAX_TILES
    fun save(v: List<HomeItem>) { items = v; prefs.setHomeItems(style, v) }
    Section("Botones en pantalla (estilo: ${style.label})") {
        Text(if (style == LauncherStyle.UN_BOTON) "Empieza con 1 botón gigante y admite hasta 4. También puedes dejar presionado un botón en la pantalla de inicio (pide el PIN) para cambiarlo, agregar otro o quitarlo."
             else "Elige qué apps se ven y en qué orden (máximo $max). Los contactos grandes van siempre arriba. En la pantalla de inicio, deja presionado un botón (pide el PIN) para cambiarlo.", fontSize = 15.sp)
        items.forEachIndexed { i, it ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                HomeItemIcon(it, MaterialTheme.colorScheme.primary, Modifier.size(36.dp))
                Spacer(Modifier.width(10.dp))
                Text(it.label, fontSize = 18.sp, modifier = Modifier.weight(1f))
                TextButton(enabled = i > 0, onClick = { save(items.toMutableList().apply { add(i - 1, removeAt(i)) }) }) { Text("▲", fontSize = 18.sp) }
                TextButton(enabled = i < items.lastIndex, onClick = { save(items.toMutableList().apply { add(i + 1, removeAt(i)) }) }) { Text("▼", fontSize = 18.sp) }
                TextButton(enabled = items.size > 1, onClick = { save(items.filterIndexed { j, _ -> j != i }) }) { Text("Quitar") }
            }
        }
        if (items.size < max) BigButton("Agregar app o botón") { picking = true }
        OutlinedButton(onClick = { prefs.resetHomeItems(style); items = prefs.homeItems(style) }, modifier = Modifier.fillMaxWidth()) {
            Text("Volver a los botones de fábrica")
        }
    }
    if (picking) ItemPickerDialog(exclude = items.map { it.id }.toSet(), onDismiss = { picking = false }) { save(items + it); picking = false }
}

@Composable
fun ItemPickerDialog(exclude: Set<String>, onDismiss: () -> Unit, onPick: (HomeItem) -> Unit) {
    val ctx = LocalContext.current
    val apps = remember { AppLauncher.installedApps(ctx) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿Qué botón agrego?") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text("Botones de MamaOS", fontWeight = FontWeight.Bold)
                Builtins.all.filter { it.id !in exclude && true }.forEach { b ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(HomeItem(b.id, b.label)) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(b.icon, null, Modifier.size(36.dp)); Spacer(Modifier.width(12.dp)); Text(b.label, fontSize = 18.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Apps instaladas", fontWeight = FontWeight.Bold)
                apps.filter { "app:${it.pkg}" !in exclude }.forEach { a ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(HomeItem("app:${a.pkg}", a.label)) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(remember(a.pkg) { a.icon.toBitmap(96, 96).asImageBitmap() }, null, Modifier.size(36.dp))
                        Spacer(Modifier.width(12.dp)); Text(a.label, fontSize = 18.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun DisplayOptions(prefs: Prefs) {
    var size by remember { mutableStateOf(prefs.uiSize) }
    var mode by remember { mutableStateOf(prefs.themeMode) }
    var high by remember { mutableStateOf(prefs.highContrast) }
    Text("Tamaño de iconos y letras:", fontWeight = FontWeight.Bold)
    UiSize.entries.forEach { s ->
        Row(Modifier.fillMaxWidth().clickable { size = s; prefs.uiSize = s }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = size == s, onClick = { size = s; prefs.uiSize = s }); Text(s.label, fontSize = 18.sp)
        }
    }
    Text("Modo:", fontWeight = FontWeight.Bold)
    ThemeMode.entries.forEach { m ->
        Row(Modifier.fillMaxWidth().clickable { mode = m; prefs.themeMode = m }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = mode == m, onClick = { mode = m; prefs.themeMode = m }); Text(m.label, fontSize = 18.sp)
        }
    }
    Row(Modifier.fillMaxWidth().clickable { high = !high; prefs.highContrast = high }, verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = high, onCheckedChange = { high = it; prefs.highContrast = it })
        Spacer(Modifier.width(12.dp)); Text("Alto contraste (negro y blanco puros, bordes gruesos)", fontSize = 18.sp)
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
