package com.mamaos.senior

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.UserManager
import com.mamaos.core.Prefs

/**
 * Bloqueo de instalaciones. Requiere que MamaOS sea "device owner", lo cual se configura una sola vez
 * por ADB (ver tools/optimizar.ps1):  adb shell dpm set-device-owner com.mamaos/.senior.MamaDeviceAdmin
 *
 * - Bloquea instalar apps (Play Store y APK) y desinstalar MamaOS.
 * - Cuando Control MamaOS aprueba una solicitud, se desbloquea por X minutos y se vuelve a bloquear sola.
 * - Sin device owner, MamaOS igual avisa a Control cada vez que se instala algo.
 */
object InstallGuard {
    private val RESTRICTIONS = listOf(
        UserManager.DISALLOW_INSTALL_APPS,
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
        UserManager.DISALLOW_UNINSTALL_APPS,
    )

    private fun dpm(ctx: Context) = ctx.getSystemService(DevicePolicyManager::class.java)

    fun isOwner(ctx: Context) = dpm(ctx).isDeviceOwnerApp(ctx.packageName)

    fun isUnlocked(ctx: Context) = System.currentTimeMillis() < Prefs(ctx).installUnlockedUntil

    fun lock(ctx: Context) {
        if (!isOwner(ctx)) return
        val admin = MamaDeviceAdmin.component(ctx)
        val d = dpm(ctx)
        RESTRICTIONS.forEach { d.addUserRestriction(admin, it) }
        d.setUninstallBlocked(admin, ctx.packageName, true)
    }

    fun allowFor(ctx: Context, minutes: Int) {
        Prefs(ctx).installUnlockedUntil = System.currentTimeMillis() + minutes * 60_000L
        if (!isOwner(ctx)) return
        val admin = MamaDeviceAdmin.component(ctx)
        dpm(ctx).clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_APPS)
        dpm(ctx).clearUserRestriction(admin, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)
    }

    /** Se llama periódicamente: vuelve a bloquear cuando vence el permiso. */
    fun tick(ctx: Context) {
        if (!isUnlocked(ctx)) lock(ctx)
    }
}
