package com.mamaos.senior

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import com.mamaos.BuildConfig

/**
 * Optimizaciones que se aplican desde el propio teléfono con Shizuku (sin PC).
 * Cada paso tiene su "deshacer" para volver a dejar el teléfono como estaba.
 */
object Optimizer {

    data class Step(
        val id: String,
        val name: String,
        val detail: String,
        val commands: (Context) -> List<String>,
        val undo: (Context) -> List<String> = { emptyList() },
        val defaultOn: Boolean = true,
    )

    /** Apps de fábrica innecesarias conocidas. Se desactivan (no se borran) y se pueden reactivar. */
    private val BLOAT = listOf(
        "com.facebook.appmanager", "com.facebook.services", "com.facebook.system",
        "com.samsung.android.bixby.agent", "com.samsung.android.app.spage", "com.samsung.android.game.gamehome",
        "com.samsung.android.game.gametools", "com.samsung.android.ardrawing", "com.samsung.android.aremoji",
        "com.miui.analytics", "com.miui.msa.global", "com.xiaomi.mipicks", "com.miui.videoplayer",
        "com.netflix.partner.activation", "com.motorola.demo", "com.huawei.himovie.overseas",
        "com.amazon.appmanager", "com.ironsource.appcloud.oobe", "com.aura.oobe.samsung",
    )

    private fun installed(ctx: Context, pkg: String) =
        runCatching { ctx.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    val steps: List<Step> = buildList {
        add(Step("perms", "Permisos especiales para MamaOS",
            "Permite que MamaOS ajuste letra, pantalla y batería por sí misma",
            { c ->
                val p = c.packageName
                buildList {
                    add("pm grant $p android.permission.WRITE_SECURE_SETTINGS")
                    add("appops set $p WRITE_SETTINGS allow")
                    add("appops set $p RUN_ANY_IN_BACKGROUND allow")
                    add("dumpsys deviceidle whitelist +$p")
                    add("pm grant $p android.permission.CALL_PHONE")
                    add("pm grant $p android.permission.POST_NOTIFICATIONS")
                    if (!BuildConfig.STANDALONE) {
                        add("pm grant $p android.permission.ACCESS_FINE_LOCATION")
                        add("pm grant $p android.permission.ACCESS_BACKGROUND_LOCATION")
                        add("appops set $p USE_FULL_SCREEN_INTENT allow")
                    }
                }
            }))
        add(Step("anim", "Animaciones rápidas", "El teléfono se siente más ágil (0.5x)",
            { listOf("settings put global window_animation_scale 0.5", "settings put global transition_animation_scale 0.5",
                "settings put global animator_duration_scale 0.5") },
            { listOf("settings put global window_animation_scale 1", "settings put global transition_animation_scale 1",
                "settings put global animator_duration_scale 1") }))
        add(Step("font", "Letra extra grande", "Todo el sistema al 130%",
            { listOf("settings put system font_scale 1.3") }, { listOf("settings put system font_scale 1.0") }))
        add(Step("bold", "Texto en negrita y alto contraste", "Más fácil de leer con baja visión",
            { listOf("settings put secure font_weight_adjustment 300", "settings put secure high_text_contrast_enabled 1") },
            { listOf("settings put secure font_weight_adjustment 0", "settings put secure high_text_contrast_enabled 0") }))
        add(Step("screen", "Pantalla encendida 5 minutos", "No se apaga mientras lee",
            { listOf("settings put system screen_off_timeout 300000") }, { listOf("settings put system screen_off_timeout 60000") }))
        add(Step("touch", "Toques más tolerantes", "Mantener presionado tarda más (para dedos lentos)",
            { listOf("settings put secure long_press_timeout 1000") }, { listOf("settings put secure long_press_timeout 400") }))
        add(Step("wifi", "Ahorro de batería", "Sin búsqueda de WiFi/Bluetooth en segundo plano",
            { listOf("settings put global wifi_scan_always_enabled 0", "settings put global ble_scan_always_enabled 0") },
            { listOf("settings put global wifi_scan_always_enabled 1", "settings put global ble_scan_always_enabled 1") }))
        add(Step("bloat", "Desactivar apps innecesarias", "Apps de fábrica que consumen memoria (reversible)",
            { c -> BLOAT.filter { installed(c, it) }.map { "pm disable-user --user 0 $it" } },
            { c -> BLOAT.filter { installed(c, it) }.map { "pm enable $it" } }))
        add(Step("cache", "Liberar espacio", "Borra la caché de todas las apps",
            { listOf("pm trim-caches 999G") }))
        add(Step("home", "MamaOS como pantalla de inicio", "Al tocar Inicio siempre vuelve a MamaOS",
            { c ->
                com.mamaos.core.Services.setHomeEnabled(c, true) // la propia app activa su pantalla de inicio
                listOf("cmd package set-home-activity ${c.packageName}/com.mamaos.HomeAlias")
            }))
        if (!BuildConfig.STANDALONE) {
            add(Step("owner", "Bloquear instalaciones sin aprobación",
                "Requiere quitar antes las cuentas (Google/Samsung) del teléfono",
                { c -> listOf("dpm set-device-owner ${c.packageName}/com.mamaos.senior.MamaDeviceAdmin") },
                defaultOn = false))
        }
    }

    data class Log(val step: String, val ok: Boolean, val detail: String)

    /** Ejecuta los pasos elegidos (en un hilo de fondo). */
    fun apply(ctx: Context, ids: Set<String>, undo: Boolean = false): List<Log> =
        steps.filter { it.id in ids }.flatMap { s ->
            val cmds = if (undo) s.undo(ctx) else s.commands(ctx)
            if (cmds.isEmpty()) return@flatMap listOf(Log(s.name, true, if (undo) "nada que deshacer" else "nada que hacer"))
            val results = cmds.map { it to ShizukuShell.run(it) }
            val failed = results.filter { !it.second.ok }
            listOf(Log(s.name, failed.isEmpty(),
                if (failed.isEmpty()) "${cmds.size} comando(s) OK"
                else failed.joinToString("\n") { "${it.first}: ${it.second.output.take(160)}" }))
        }.also { if (!undo) InstallGuard.lock(ctx) }

    fun hasSecure(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
}
