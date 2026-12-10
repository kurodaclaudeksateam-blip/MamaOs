package com.mamaos.senior

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import com.mamaos.BuildConfig
import com.mamaos.core.HomeItem
import com.mamaos.core.Prefs

/** Botones integrados que se pueden poner en la pantalla de inicio (además de cualquier app instalada). */
data class Builtin(val id: String, val label: String, val icon: ImageVector, val danger: Boolean = false)

object Builtins {
    val all = listOf(
        Builtin("b:phone", "TELÉFONO", Icons.Filled.Call),
        Builtin("b:whatsapp", "WHATSAPP", Icons.Filled.Chat),
        Builtin("b:messages", "MENSAJES", Icons.Filled.Sms),
        Builtin("b:camera", "CÁMARA", Icons.Filled.PhotoCamera),
        Builtin("b:photos", "FOTOS", Icons.Filled.Photo),
        Builtin("b:contacts", "CONTACTOS", Icons.Filled.Contacts),
        Builtin("b:display", "PANTALLA", Icons.Filled.FormatSize),
        Builtin("b:voice", "MENSAJE DE VOZ", Icons.Filled.Mic),
        Builtin("b:sos", "S.O.S.", Icons.Filled.NotificationsActive, danger = true),
    ).filter { !(BuildConfig.STANDALONE && it.id == "b:voice") } // Basic no tiene Control
    fun of(id: String) = all.firstOrNull { it.id == id }
}

/** Ejecuta la acción de un botón. [openDisplay] abre los ajustes de pantalla dentro del launcher. */
fun runHomeItem(ctx: Context, prefs: Prefs, item: HomeItem, openDisplay: () -> Unit) {
    when (item.id) {
        "b:phone" -> AppLauncher.phone(ctx)
        "b:whatsapp" -> AppLauncher.pkg(ctx, "com.whatsapp")
        "b:messages" -> AppLauncher.messages(ctx)
        "b:camera" -> AppLauncher.camera(ctx)
        "b:photos" -> AppLauncher.gallery(ctx)
        "b:contacts" -> AppLauncher.contacts(ctx)
        "b:display" -> openDisplay()
        "b:voice" -> VoiceMessageActivity.record(ctx)
        "b:sos" -> if (BuildConfig.STANDALONE) {
            // Basic: sin Control, el SOS llama directo al primer contacto (o abre el marcador)
            prefs.favorites.firstOrNull()?.let { f -> AppLauncher.call(ctx, f.phone) } ?: AppLauncher.phone(ctx)
        } else {
            ctx.startService(Intent(ctx, GuardianService::class.java).setAction(GuardianService.ACTION_SOS))
        }
        else -> if (item.id.startsWith("app:")) AppLauncher.pkg(ctx, item.id.removePrefix("app:"))
    }
}

fun isDanger(item: HomeItem) = Builtins.of(item.id)?.danger == true

/** Ícono del botón: vector para los integrados, ícono real para las apps. */
@Composable
fun HomeItemIcon(item: HomeItem, tint: Color, modifier: Modifier) {
    val b = Builtins.of(item.id)
    if (b != null) { Icon(b.icon, null, tint = tint, modifier = modifier); return }
    val ctx = LocalContext.current
    val pkg = item.id.removePrefix("app:")
    val bmp = remember(pkg) {
        runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(192, 192).asImageBitmap() }.getOrNull()
    }
    if (bmp != null) Image(bmp, null, modifier) else Icon(Icons.Filled.Apps, null, tint = tint, modifier = modifier)
}
