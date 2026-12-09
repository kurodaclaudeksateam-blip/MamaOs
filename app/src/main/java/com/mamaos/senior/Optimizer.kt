package com.mamaos.senior

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/**
 * Optimizaciones que la app aplica sola, después de recibir permisos por ADB una única vez:
 *   adb shell pm grant com.mamaos android.permission.WRITE_SECURE_SETTINGS
 *   adb shell appops set com.mamaos WRITE_SETTINGS allow
 * Las optimizaciones pesadas (desactivar apps basura, limitar procesos) las hace tools/optimizar.ps1 desde la PC.
 */
object Optimizer {

    fun hasSecure(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun hasSystem(ctx: Context) = Settings.System.canWrite(ctx)

    data class Step(val name: String, val ok: Boolean)

    fun applyAll(ctx: Context): List<Step> {
        val r = ctx.contentResolver
        val out = mutableListOf<Step>()
        fun step(name: String, block: () -> Boolean) {
            out += Step(name, runCatching(block).getOrDefault(false))
        }
        // Animaciones más cortas = teléfono más rápido
        step("Animaciones rápidas (0.5x)") {
            Settings.Global.putFloat(r, Settings.Global.WINDOW_ANIMATION_SCALE, 0.5f) &&
                Settings.Global.putFloat(r, Settings.Global.TRANSITION_ANIMATION_SCALE, 0.5f) &&
                Settings.Global.putFloat(r, Settings.Global.ANIMATOR_DURATION_SCALE, 0.5f)
        }
        step("Letra extra grande (130%)") { Settings.System.putFloat(r, Settings.System.FONT_SCALE, 1.3f) }
        step("Pantalla encendida 5 minutos") { Settings.System.putInt(r, Settings.System.SCREEN_OFF_TIMEOUT, 300_000) }
        step("Texto de alto contraste") { Settings.Secure.putInt(r, "high_text_contrast_enabled", 1) }
        if (Build.VERSION.SDK_INT >= 31) {
            step("Texto en negrita") { Settings.Secure.putInt(r, "font_weight_adjustment", 300) }
        }
        step("Brillo automático") {
            Settings.System.putInt(r, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
        }
        step("Sin escaneo WiFi en segundo plano (ahorra batería)") { Settings.Global.putInt(r, "wifi_scan_always_enabled", 0) }
        return out
    }

    /** Comandos que se muestran en pantalla para quien configure desde una PC. */
    const val PC_COMMANDS = """adb shell pm grant com.mamaos android.permission.WRITE_SECURE_SETTINGS
adb shell appops set com.mamaos WRITE_SETTINGS allow
adb shell dpm set-device-owner com.mamaos/.senior.MamaDeviceAdmin
adb shell cmd package set-home-activity com.mamaos/.HomeAlias"""
}
