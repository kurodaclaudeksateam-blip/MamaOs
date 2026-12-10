package com.mamaos.senior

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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import com.mamaos.core.HomeDefaults
import com.mamaos.core.HomeItem
import androidx.compose.ui.draw.clip
import com.mamaos.core.LauncherStyle
import com.mamaos.core.Prefs
import com.mamaos.core.ThemeMode
import com.mamaos.core.UiSize
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Paleta de cada estilo (basada en docs/referencias/launcher-opciones.webp), ajustada por modo y contraste. */
data class Palette(
    val bg: Color, val text: Color, val sub: Color,
    val tileBg: (Int) -> Color, val tileText: Color, val tileBorder: Color?,
    val borderW: Dp = 2.dp, val accent: Color = Color(0xFFFFD54F), val accentText: Color = Color.Black,
)

private val VIVID = listOf(0xFFFBC02D, 0xFF1976D2, 0xFF2E7D32, 0xFF7B1FA2, 0xFFEF6C00, 0xFFD32F2F, 0xFF00838F, 0xFF5D4037)
private val vivid: (Int) -> Color = { Color(VIVID[it % VIVID.size]) }

fun isDark(style: LauncherStyle, mode: ThemeMode) = when (mode) {
    ThemeMode.AUTO -> style == LauncherStyle.OSCURO || style == LauncherStyle.UN_BOTON
    ThemeMode.CLARO -> false
    ThemeMode.OSCURO -> true
}

fun paletteFor(style: LauncherStyle, mode: ThemeMode = ThemeMode.AUTO, high: Boolean = false): Palette {
    val dark = isDark(style, mode)
    val yellowText = style == LauncherStyle.OSCURO || style == LauncherStyle.UN_BOTON
    if (high) {
        // Alto contraste: negro puro / blanco puro y bordes gruesos
        val ink = if (dark) (if (yellowText) Color(0xFFFFEB3B) else Color.White) else Color.Black
        val bg = if (dark) Color.Black else Color.White
        return if (style == LauncherStyle.COLORES)
            Palette(bg, ink, ink, vivid, Color.White, ink, 4.dp)
        else Palette(bg, ink, ink, { bg }, ink, ink, 4.dp, accent = if (dark) Color(0xFFFFEB3B) else Color.Black,
            accentText = if (dark) Color.Black else Color.White)
    }
    return when (style) {
        LauncherStyle.COLORES ->
            if (dark) Palette(Color(0xFF0B0F14), Color.White, Color(0xFFCFD8DC), vivid, Color.White, null)
            else Palette(Color.White, Color.Black, Color(0xFF333333), vivid, Color.White, null)
        LauncherStyle.CLARO ->
            if (dark) Palette(Color(0xFF12181F), Color(0xFFECEFF1), Color(0xFFB0BEC5), { Color(0xFF1E2730) }, Color(0xFFECEFF1), Color(0xFF455A64))
            else Palette(Color(0xFFF5F7FA), Color(0xFF1B2430), Color(0xFF37474F), { Color.White }, Color(0xFF1B2430), Color(0xFFB0BEC5))
        LauncherStyle.OSCURO, LauncherStyle.UN_BOTON ->
            if (dark) Palette(Color(0xFF0D1520), Color(0xFFFFD54F), Color(0xFFFFE082), { Color(0xFF1E2A38) }, Color(0xFFFFD54F), Color(0xFF3A4A5C))
            else Palette(Color.White, Color(0xFF1B2430), Color(0xFF37474F), { Color(0xFFFFF3C4) }, Color(0xFF1B2430), Color(0xFFF59E0B))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LauncherScreen(prefs: Prefs, onOpenSettings: () -> Unit) {
    var rev by remember { mutableIntStateOf(0) }
    var showApps by remember { mutableStateOf(false) }
    var showDisplay by remember { mutableStateOf(false) }
    var askPin by remember { mutableStateOf(false) }
    var pinForEdit by remember { mutableStateOf<Int?>(null) }   // botón presionado largo, esperando PIN
    var editIndex by remember { mutableStateOf<Int?>(null) }    // botón en edición (PIN correcto)

    // Se refresca cuando cambia cualquier ajuste (desde PANTALLA, desde los ajustes o a distancia desde Control)
    DisposableEffect(Unit) {
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> rev++ }
        prefs.registerListener(l)
        onDispose { prefs.unregisterListener(l) }
    }
    BackHandler { showApps = false; showDisplay = false } // el botón Atrás nunca saca a Mamá del launcher

    val style = remember(rev) { prefs.style }
    val mode = remember(rev) { prefs.themeMode }
    val high = remember(rev) { prefs.highContrast }
    val size = remember(rev) { prefs.uiSize }
    val items = remember(rev, style) { prefs.homeItems(style) }
    val favs = remember(rev) { prefs.favorites }
    val p = paletteFor(style, mode, high)
    val d = LocalDensity.current

    Box(Modifier.fillMaxSize().background(p.bg)) {
        // El tamaño elegido escala todo el launcher (iconos, letras y botones)
        CompositionLocalProvider(LocalDensity provides Density(d.density * size.scale, d.fontScale)) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp)) {
                ClockHeader(p, onLongPress = { askPin = true })
                Spacer(Modifier.height(12.dp))
                when {
                    showDisplay -> DisplayPanel(p, prefs, style) { showDisplay = false }
                    showApps -> AllApps(p, prefs) { showApps = false }
                    style == LauncherStyle.UN_BOTON -> BigButtons(p, prefs, items, Modifier.weight(1f), { pinForEdit = it }) { showDisplay = true }
                    else -> TilesGrid(p, style, prefs, items, favs, Modifier.weight(1f), { pinForEdit = it }, { showDisplay = true }) { showApps = true }
                }
            }
        }
    }

    if (askPin) PinDialog(prefs.pin, onDismiss = { askPin = false }) { askPin = false; onOpenSettings() }
    pinForEdit?.let { i -> PinDialog(prefs.pin, onDismiss = { pinForEdit = null }) { pinForEdit = null; editIndex = i } }
    editIndex?.let { i ->
        EditButtonDialog(prefs, style, items, i.coerceIn(0, (items.size - 1).coerceAtLeast(0))) { editIndex = null }
    }
}

/** Menú al dejar presionado un botón (tras el PIN): cambiar la app, agregar otro botón o quitarlo. */
@Composable
private fun EditButtonDialog(prefs: Prefs, style: LauncherStyle, items: List<HomeItem>, index: Int, onClose: () -> Unit) {
    val max = if (style == LauncherStyle.UN_BOTON) HomeDefaults.MAX_BUTTONS else HomeDefaults.MAX_TILES
    var pick by remember { mutableStateOf<String?>(null) } // "replace" | "add"
    val current = items.getOrNull(index)
    if (pick != null) {
        ItemPickerDialog(exclude = items.map { it.id }.toSet(), onDismiss = { pick = null }) { chosen ->
            val l = items.toMutableList()
            if (pick == "replace" && current != null) l[index] = chosen else l.add((index + 1).coerceAtMost(l.size), chosen)
            prefs.setHomeItems(style, l); onClose()
        }
        return
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Botón: ${current?.label ?: ""}", fontSize = 24.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { pick = "replace" }, modifier = Modifier.fillMaxWidth().height(60.dp)) { Text("Cambiar por otra app", fontSize = 20.sp) }
                if (items.size < max) Button(onClick = { pick = "add" }, modifier = Modifier.fillMaxWidth().height(60.dp)) {
                    Text("Agregar otro botón (${items.size} de $max)", fontSize = 20.sp)
                }
                if (items.size > 1) OutlinedButton(onClick = {
                    prefs.setHomeItems(style, items.filterIndexed { j, _ -> j != index }); onClose()
                }, modifier = Modifier.fillMaxWidth().height(60.dp)) { Text("Quitar este botón", fontSize = 20.sp) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } }
    )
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
        Text(SimpleDateFormat("HH:mm", es).format(now), color = p.text, fontSize = 96.sp, fontWeight = FontWeight.Black, maxLines = 1)
        Text(
            SimpleDateFormat("EEEE, d 'de' MMMM", es).format(now).replaceFirstChar { it.uppercase() },
            color = p.sub, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
        )
        Text("🔋 $battery%", color = if (battery <= 15) Color(0xFFE53935) else p.sub, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TilesGrid(
    p: Palette, style: LauncherStyle, prefs: Prefs, items: List<HomeItem>, favs: List<com.mamaos.core.Favorite>,
    modifier: Modifier, onLongPress: (Int) -> Unit, openDisplay: () -> Unit, onMore: () -> Unit,
) {
    val ctx = LocalContext.current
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
                BigTile(p, i + 6, f.name.uppercase(), { m, c -> Icon(Icons.Filled.Person, null, tint = c, modifier = m) },
                    sub = f.relation, wide = list) { AppLauncher.call(ctx, f.phone) }
            }
            items(items.size) { i ->
                val it = items[i]
                BigTile(p, i, it.label.uppercase(), { m, c -> HomeItemIcon(it, c, m) }, danger = isDanger(it), wide = list,
                    onLongClick = { onLongPress(i) }) { runHomeItem(ctx, prefs, it, openDisplay) }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onMore, modifier = Modifier.fillMaxWidth().height(70.dp),
            shape = RoundedCornerShape(18.dp), border = BorderStroke(p.borderW, p.sub)
        ) { Text("TODAS LAS APPS", color = p.text, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BigTile(
    p: Palette, index: Int, label: String, icon: @Composable (Modifier, Color) -> Unit,
    sub: String = "", danger: Boolean = false, wide: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
) {
    val bg = if (danger) Color(0xFFD32F2F) else p.tileBg(index)
    val fg = if (danger) Color.White else p.tileText
    val shape = RoundedCornerShape(24.dp)
    Surface(
        shape = shape,
        color = bg,
        border = if (danger) null else p.tileBorder?.let { BorderStroke(p.borderW, it) },
        modifier = Modifier.fillMaxWidth().height(if (wide) 96.dp else 150.dp).clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        if (wide) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                icon(Modifier.size(56.dp), fg)
                Spacer(Modifier.width(18.dp))
                Column {
                    Text(label, color = fg, fontSize = 32.sp, fontWeight = FontWeight.Black, maxLines = 1)
                    if (sub.isNotEmpty()) Text(sub, color = fg, fontSize = 20.sp)
                }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                icon(Modifier.size(72.dp), fg)
                Spacer(Modifier.height(6.dp))
                Text(label, color = fg, fontSize = 24.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 2)
                if (sub.isNotEmpty()) Text(sub, color = fg, fontSize = 16.sp)
            }
        }
    }
}

/** Estilo 4: de 1 a 4 botones gigantes. Dejar presionado (con PIN) para cambiar, agregar o quitar. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BigButtons(p: Palette, prefs: Prefs, items: List<HomeItem>, modifier: Modifier, onLongPress: (Int) -> Unit, openDisplay: () -> Unit) {
    val ctx = LocalContext.current
    val list = items.take(4).ifEmpty { listOf(HomeItem("b:phone", "TELÉFONO")) }
    @Composable
    fun Btn(it: HomeItem, m: Modifier, big: Boolean) {
        val danger = isDanger(it)
        val bg = if (danger) Color(0xFFD32F2F) else p.accent
        val fg = if (danger) Color.White else p.accentText
        val shape = RoundedCornerShape(if (big) 48.dp else 32.dp)
        val i = list.indexOf(it)
        Surface(
            shape = shape, color = bg,
            border = if (p.borderW > 2.dp) BorderStroke(p.borderW, p.text) else null,
            modifier = m.clip(shape).combinedClickable(onClick = { runHomeItem(ctx, prefs, it, openDisplay) }, onLongClick = { onLongPress(i) })
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(8.dp)) {
                HomeItemIcon(it, fg, Modifier.size(if (big) 160.dp else 84.dp))
                Spacer(Modifier.height(if (big) 16.dp else 8.dp))
                Text(it.label.uppercase(), color = fg, fontSize = if (big) 44.sp else 26.sp, fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center, maxLines = 2)
            }
        }
    }
    val gap = 14.dp
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        when (list.size) {
            1 -> Btn(list[0], Modifier.fillMaxWidth(0.9f).aspectRatio(1f), big = true)
            2 -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                list.forEach { Btn(it, Modifier.fillMaxWidth().weight(1f), big = false) }
            }
            else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                list.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEach { Btn(it, Modifier.weight(1f).fillMaxHeight(), big = false) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** "PANTALLA": Mamá (o quien la ayude) cambia tamaño, contraste y claro/oscuro sin PIN. */
@Composable
private fun DisplayPanel(p: Palette, prefs: Prefs, style: LauncherStyle, onBack: () -> Unit) {
    @Composable
    fun Choice(text: String, selected: Boolean, m: Modifier, onClick: () -> Unit) {
        Surface(
            onClick = onClick, shape = RoundedCornerShape(18.dp),
            color = if (selected) p.accent else p.bg,
            border = BorderStroke(if (selected) p.borderW + 2.dp else p.borderW, if (selected) p.text else p.sub),
            modifier = m.heightIn(min = 72.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(8.dp)) {
                Text((if (selected) "✓ " else "") + text, color = if (selected) p.accentText else p.text,
                    fontSize = 24.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            }
        }
    }
    @Composable
    fun Title(t: String) = Text(t, color = p.text, fontSize = 26.sp, fontWeight = FontWeight.Black,
        modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth().height(72.dp), shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.accentText)) {
            Text("⬅  LISTO", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
        Title("TAMAÑO")
        UiSize.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                row.forEach { s -> Choice(s.label, prefs.uiSize == s, Modifier.weight(1f)) { prefs.uiSize = s } }
            }
        }
        Title("MODO")
        val dark = isDark(style, prefs.themeMode)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Choice("☀ CLARO", !dark, Modifier.weight(1f)) { prefs.themeMode = ThemeMode.CLARO }
            Choice("☾ OSCURO", dark, Modifier.weight(1f)) { prefs.themeMode = ThemeMode.OSCURO }
        }
        Title("CONTRASTE")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Choice("NORMAL", !prefs.highContrast, Modifier.weight(1f)) { prefs.highContrast = false }
            Choice("ALTO", prefs.highContrast, Modifier.weight(1f)) { prefs.highContrast = true }
        }
        Spacer(Modifier.height(16.dp))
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
                    border = p.tileBorder?.let { BorderStroke(p.borderW, it) }, modifier = Modifier.height(170.dp)) {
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
        text = { Column {
            OutlinedTextField(
                value = text, onValueChange = { text = it.filter(Char::isDigit).take(8); error = false },
                label = { Text("PIN") }, isError = error, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
            )
            Text(
                if (com.mamaos.BuildConfig.STANDALONE) "¿Lo olvidaste? Ajustes de Android → Apps → MamaOS Basic → Borrar datos (vuelve a 1234)."
                else "¿Lo olvidaste? Desde Control MamaOS puedes poner un PIN nuevo.",
                fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)
            )
        } },
        confirmButton = { TextButton(onClick = { if (text == pin) onOk() else error = true }) { Text("Entrar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
