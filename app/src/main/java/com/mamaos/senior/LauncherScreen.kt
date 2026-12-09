package com.mamaos.senior

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.core.graphics.drawable.toBitmap
import com.mamaos.core.LauncherStyle
import com.mamaos.core.Prefs
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Paleta de cada estilo (basada en docs/referencias/launcher-opciones.webp). */
data class Palette(
    val bg: Color, val text: Color, val sub: Color,
    val tileBg: (Int) -> Color, val tileText: Color, val tileBorder: Color?,
)

fun paletteFor(style: LauncherStyle): Palette = when (style) {
    LauncherStyle.COLORES -> {
        val colors = listOf(0xFFFBC02D, 0xFF1976D2, 0xFF2E7D32, 0xFF7B1FA2, 0xFFEF6C00, 0xFFD32F2F, 0xFF00838F, 0xFF5D4037)
        Palette(Color.White, Color.Black, Color(0xFF333333), { Color(colors[it % colors.size]) }, Color.White, null)
    }
    LauncherStyle.CLARO -> Palette(Color(0xFFF5F7FA), Color(0xFF1B2430), Color(0xFF37474F), { Color.White }, Color(0xFF1B2430), Color(0xFFB0BEC5))
    LauncherStyle.OSCURO, LauncherStyle.UN_BOTON ->
        Palette(Color(0xFF0D1520), Color(0xFFFFD54F), Color(0xFFFFE082), { Color(0xFF1E2A38) }, Color(0xFFFFD54F), Color(0xFF3A4A5C))
}

private data class Tile(val label: String, val icon: ImageVector, val action: (Context) -> Unit, val danger: Boolean = false)

@Composable
fun LauncherScreen(prefs: Prefs, onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    var style by remember { mutableStateOf(prefs.style) }
    var showApps by remember { mutableStateOf(false) }
    var askPin by remember { mutableStateOf(false) }

    // Se refresca si Control cambia el estilo a distancia
    DisposableEffect(Unit) {
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> style = prefs.style }
        prefs.registerListener(l)
        onDispose { prefs.unregisterListener(l) }
    }
    BackHandler { showApps = false } // el botón Atrás nunca saca a Mamá del launcher

    val p = paletteFor(style)
    Column(Modifier.fillMaxSize().background(p.bg).systemBarsPadding().padding(16.dp)) {
        ClockHeader(p, onLongPress = { askPin = true })
        Spacer(Modifier.height(12.dp))
        when {
            showApps -> AllApps(p, prefs) { showApps = false }
            style == LauncherStyle.UN_BOTON -> SingleButton(p, prefs, Modifier.weight(1f))
            else -> TilesGrid(p, style, prefs, Modifier.weight(1f)) { showApps = true }
        }
    }

    if (askPin) PinDialog(prefs.pin, onDismiss = { askPin = false }) { askPin = false; onOpenSettings() }
}

@Composable
private fun ClockHeader(p: Palette, onLongPress: () -> Unit) {
    val ctx = LocalContext.current
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { now = Date(); delay(1000) } }
    val es = Locale("es")
    val battery = remember(now.minutes) {
        ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }
    Column(
        Modifier.fillMaxWidth().pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(SimpleDateFormat("HH:mm", es).format(now), color = p.text, fontSize = 96.sp, fontWeight = FontWeight.Black)
        Text(
            SimpleDateFormat("EEEE, d 'de' MMMM", es).format(now).replaceFirstChar { it.uppercase() },
            color = p.sub, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
        )
        Text("🔋 $battery%", color = if (battery <= 15) Color(0xFFE53935) else p.sub, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TilesGrid(p: Palette, style: LauncherStyle, prefs: Prefs, modifier: Modifier, onMore: () -> Unit) {
    val ctx = LocalContext.current
    val tiles = buildList {
        add(Tile("TELÉFONO", Icons.Filled.Call, AppLauncher::phone))
        add(Tile("WHATSAPP", Icons.Filled.Chat, { AppLauncher.pkg(it, "com.whatsapp") }))
        add(Tile("MENSAJES", Icons.Filled.Sms, AppLauncher::messages))
        add(Tile("CÁMARA", Icons.Filled.PhotoCamera, AppLauncher::camera))
        add(Tile("FOTOS", Icons.Filled.Photo, AppLauncher::gallery))
        add(Tile("S.O.S.", Icons.Filled.NotificationsActive, {
            if (com.mamaos.BuildConfig.STANDALONE) {
                // Versión test: sin Control, el SOS llama directo al primer contacto (o abre el marcador)
                prefs.favorites.firstOrNull()?.let { f -> AppLauncher.call(it, f.phone) } ?: AppLauncher.phone(it)
            } else {
                it.startService(Intent(it, GuardianService::class.java).setAction(GuardianService.ACTION_SOS))
            }
        }, danger = true))
    }
    val favs = prefs.favorites
    val list = style == LauncherStyle.OSCURO // la opción 3 usa lista de botones anchos
    Column(modifier) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (list) 1 else 2),
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(favs.size) { i ->
                val f = favs[i]
                BigTile(p, i + 6, f.name.uppercase(), Icons.Filled.Person, sub = f.relation, wide = list) { AppLauncher.call(ctx, f.phone) }
            }
            items(tiles.size) { i ->
                val t = tiles[i]
                BigTile(p, i, t.label, t.icon, danger = t.danger, wide = list) { t.action(ctx) }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onMore, modifier = Modifier.fillMaxWidth().height(70.dp),
            shape = RoundedCornerShape(18.dp), border = BorderStroke(2.dp, p.sub)
        ) { Text("TODAS LAS APPS", color = p.text, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun BigTile(
    p: Palette, index: Int, label: String, icon: ImageVector,
    sub: String = "", danger: Boolean = false, wide: Boolean = false, onClick: () -> Unit,
) {
    val bg = if (danger) Color(0xFFD32F2F) else p.tileBg(index)
    val fg = if (danger) Color.White else p.tileText
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = bg,
        border = if (danger) null else p.tileBorder?.let { BorderStroke(2.dp, it) },
        modifier = Modifier.fillMaxWidth().height(if (wide) 96.dp else 150.dp)
    ) {
        if (wide) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(56.dp))
                Spacer(Modifier.width(18.dp))
                Column {
                    Text(label, color = fg, fontSize = 32.sp, fontWeight = FontWeight.Black)
                    if (sub.isNotEmpty()) Text(sub, color = fg, fontSize = 20.sp)
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(72.dp))
                Spacer(Modifier.height(6.dp))
                Text(label, color = fg, fontSize = 24.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                if (sub.isNotEmpty()) Text(sub, color = fg, fontSize = 16.sp)
            }
        }
    }
}

/** Estilo 4: un solo botón gigante en el centro que abre la app elegida. */
@Composable
private fun SingleButton(p: Palette, prefs: Prefs, modifier: Modifier) {
    val ctx = LocalContext.current
    var pkg by remember { mutableStateOf(prefs.singleButtonPackage) }
    var label by remember { mutableStateOf(prefs.singleButtonLabel) }
    DisposableEffect(Unit) {
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            pkg = prefs.singleButtonPackage; label = prefs.singleButtonLabel
        }
        prefs.registerListener(l)
        onDispose { prefs.unregisterListener(l) }
    }
    val icon = remember(pkg) {
        runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(256, 256).asImageBitmap() }.getOrNull()
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            onClick = { AppLauncher.pkg(ctx, pkg) },
            shape = RoundedCornerShape(48.dp),
            color = Color(0xFFFFD54F),
            modifier = Modifier.fillMaxWidth(0.9f).aspectRatio(1f)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (icon != null) Image(icon, null, Modifier.size(160.dp))
                else Icon(Icons.Filled.TouchApp, null, tint = Color.Black, modifier = Modifier.size(160.dp))
                Spacer(Modifier.height(16.dp))
                Text(label.uppercase(), color = Color.Black, fontSize = 44.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun AllApps(p: Palette, prefs: Prefs, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val apps = remember { AppLauncher.installedApps(ctx) }
    Column {
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth().height(72.dp), shape = RoundedCornerShape(18.dp)) {
            Text("⬅  VOLVER", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
        if (!com.mamaos.BuildConfig.STANDALONE) Button(
            onClick = {
                ctx.startService(Intent(ctx, GuardianService::class.java).setAction(GuardianService.ACTION_INSTALL_REQUEST))
                android.widget.Toast.makeText(ctx, "Se pidió permiso a ${prefs.caregiverName}", android.widget.Toast.LENGTH_LONG).show()
            },
            modifier = Modifier.fillMaxWidth().height(72.dp), shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
        ) { Text("PEDIR INSTALAR UNA APP", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(10.dp))
        LazyVerticalGrid(columns = GridCells.Fixed(2), verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(apps, key = { it.pkg }) { a ->
                val bmp = remember(a.pkg) { a.icon.toBitmap(160, 160).asImageBitmap() }
                Surface(onClick = { AppLauncher.pkg(ctx, a.pkg) }, shape = RoundedCornerShape(20.dp), color = p.tileBg(0),
                    border = p.tileBorder?.let { BorderStroke(2.dp, it) }, modifier = Modifier.height(170.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(8.dp)) {
                        Image(bmp, null, Modifier.size(88.dp))
                        Text(a.label, color = p.tileText, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
            }
        }
    }
}

@Composable
fun PinDialog(pin: String, onDismiss: () -> Unit, onOk: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajustes protegidos", fontSize = 24.sp) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it.filter(Char::isDigit).take(8); error = false },
                label = { Text("PIN") }, isError = error, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
            )
        },
        confirmButton = { TextButton(onClick = { if (text == pin) onOk() else error = true }) { Text("Entrar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
