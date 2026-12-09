package com.mamaos.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.mamaos.control.ControlService
import com.mamaos.senior.GuardianService

object Services {
    /** Arranca el servicio correspondiente al rol elegido. */
    fun start(ctx: Context) {
        if (com.mamaos.BuildConfig.STANDALONE) return // versión test: sin servicios de red
        val prefs = Prefs(ctx)
        // Detiene el servicio del otro rol (por si se cambió de rol)
        if (prefs.role != Role.SENIOR) ctx.stopService(Intent(ctx, GuardianService::class.java))
        if (prefs.role != Role.CONTROL) ctx.stopService(Intent(ctx, ControlService::class.java))
        val cls = when (prefs.role) {
            Role.SENIOR -> GuardianService::class.java
            Role.CONTROL -> ControlService::class.java
            Role.NONE -> return
        }
        runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, cls)) }
    }

    /** Activa la pantalla de inicio (launcher) solo para el rol Mamá. */
    fun setHomeEnabled(ctx: Context, enabled: Boolean) {
        ctx.packageManager.setComponentEnabledSetting(
            ComponentName(ctx, "com.mamaos.HomeAlias"),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }
}
