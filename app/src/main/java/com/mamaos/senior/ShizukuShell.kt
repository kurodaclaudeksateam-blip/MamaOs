package com.mamaos.senior

import android.content.Context
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/**
 * Ejecuta comandos con permisos de ADB (usuario "shell") desde el propio teléfono usando Shizuku.
 * Shizuku se inicia una vez con "Depuración inalámbrica" (Android 11+) o con root, sin PC.
 */
object ShizukuShell {
    const val PKG = "moe.shizuku.privileged.api"
    const val REQUEST_CODE = 4242

    enum class State(val label: String) {
        NOT_INSTALLED("Shizuku no está instalado"),
        NOT_RUNNING("Shizuku está instalado pero no iniciado"),
        NO_PERMISSION("Falta dar permiso a MamaOS en Shizuku"),
        READY("Listo"),
    }

    fun state(ctx: Context): State {
        val installed = runCatching { ctx.packageManager.getPackageInfo(PKG, 0) }.isSuccess
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        return when {
            running && runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false) -> State.READY
            running -> State.NO_PERMISSION
            installed -> State.NOT_RUNNING
            else -> State.NOT_INSTALLED
        }
    }

    fun isRoot() = runCatching { Shizuku.getUid() == 0 }.getOrDefault(false)

    fun requestPermission() = runCatching { Shizuku.requestPermission(REQUEST_CODE) }

    data class Result(val code: Int, val output: String) { val ok get() = code == 0 }

    /** Ejecuta un comando de shell a través de Shizuku. */
    fun run(cmd: String): Result = try {
        // Shizuku.newProcess está oculto en la API 13; es la forma habitual de lanzar procesos remotos.
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        )
        m.isAccessible = true
        val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
        val out = p.inputStream.bufferedReader().readText()
        val err = p.errorStream.bufferedReader().readText()
        Result(p.waitFor(), (out + err).trim())
    } catch (e: Throwable) {
        Result(-1, (e.cause ?: e).message ?: e.javaClass.simpleName)
    }
}
