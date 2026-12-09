package com.mamaos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mamaos.control.ControlPairingScreen
import com.mamaos.control.ControlScreen
import com.mamaos.core.Prefs
import com.mamaos.core.Role
import com.mamaos.core.Services
import com.mamaos.senior.LauncherScreen
import com.mamaos.senior.SeniorSettingsScreen

/**
 * Una sola APK con dos roles:
 *  - Teléfono de Mamá: launcher grande + optimizador + protección (ubicación, alertas, bloqueo de instalaciones).
 *  - Control MamaOS: panel del familiar (ubicación, alertas, mensajes de voz, aprobar instalaciones).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        setContent {
            MaterialTheme(colorScheme = MamaColors) {
                Surface(Modifier.fillMaxSize()) { Root(prefs) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Services.start(this) // el launcher es visible tras reiniciar: asegura que el servicio corra
    }
}

/** Paleta de marca: verde azulado + amarillo cálido, clara y sin morados. */
private val MamaColors = lightColorScheme(
    primary = Color(0xFF0F766E), onPrimary = Color.White,
    primaryContainer = Color(0xFFCCFBF1), onPrimaryContainer = Color(0xFF042F2E),
    secondary = Color(0xFFF59E0B), onSecondary = Color(0xFF1F1300),
    secondaryContainer = Color(0xFFFFF3C4), onSecondaryContainer = Color(0xFF3A2A00),
    tertiary = Color(0xFF0284C7), onTertiary = Color.White,
    background = Color(0xFFF7FAFA), onBackground = Color(0xFF10201F),
    surface = Color(0xFFF7FAFA), onSurface = Color(0xFF10201F),
    surfaceVariant = Color(0xFFE3EEED), onSurfaceVariant = Color(0xFF3F4F4E),
    surfaceContainerLow = Color(0xFFFFFFFF), surfaceContainer = Color(0xFFF0F6F5),
    outline = Color(0xFF8AA3A1),
)

private enum class Screen { MAIN, SETTINGS }

@Composable
private fun Root(prefs: Prefs) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Versión test: siempre es el teléfono de Mamá y no necesita emparejarse con Control.
    if (BuildConfig.STANDALONE && prefs.role != Role.SENIOR) {
        prefs.role = Role.SENIOR
        Services.setHomeEnabled(ctx, true)
    }
    fun ready() = if (BuildConfig.STANDALONE) prefs.setupDone else prefs.isPaired
    var role by remember { mutableStateOf(prefs.role) }
    var paired by remember { mutableStateOf(ready()) }
    var screen by remember { mutableStateOf(Screen.MAIN) }
    val resetRole = { prefs.role = Role.NONE; role = Role.NONE; screen = Screen.MAIN; Services.start(ctx) }

    when (role) {
        Role.NONE -> RoleSelect { r ->
            prefs.role = r; role = r; paired = ready()
            Services.setHomeEnabled(ctx, r == Role.SENIOR)
            Services.start(ctx)
        }
        Role.SENIOR ->
            if (!paired || screen == Screen.SETTINGS) SeniorSettingsScreen(prefs,
                onDone = {
                    if (BuildConfig.STANDALONE) prefs.setupDone = true
                    paired = ready(); screen = Screen.MAIN
                }, onResetRole = resetRole)
            else LauncherScreen(prefs, onOpenSettings = { screen = Screen.SETTINGS })
        Role.CONTROL ->
            if (!paired || screen == Screen.SETTINGS) ControlPairingScreen(prefs,
                onDone = { paired = prefs.isPaired; screen = Screen.MAIN }, onResetRole = resetRole)
            else ControlScreen(prefs, onRepair = { screen = Screen.SETTINGS })
    }
}

@Composable
private fun RoleSelect(onPick: (Role) -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color(0xFF0D1520)).systemBarsPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("MamaOS", color = Color(0xFFFFD54F), fontSize = 52.sp, fontWeight = FontWeight.Black)
        Text("¿Cómo se usará este teléfono?", color = Color.White, fontSize = 24.sp, textAlign = TextAlign.Center)
        RoleButton("👵  Teléfono de Mamá", "Pantalla fácil con letras grandes, optimizador y protección", Color(0xFFFFD54F), Color.Black) {
            onPick(Role.SENIOR)
        }
        RoleButton("🛡️  Control MamaOS", "Para el familiar: ubicación, alertas, mensajes de voz y permisos", Color(0xFF1565C0), Color.White) {
            onPick(Role.CONTROL)
        }
    }
}

@Composable
private fun RoleButton(title: String, sub: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Surface(onClick = onClick, color = bg, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp)) {
            Text(title, color = fg, fontSize = 30.sp, fontWeight = FontWeight.Black)
            Text(sub, color = fg, fontSize = 18.sp)
        }
    }
}
