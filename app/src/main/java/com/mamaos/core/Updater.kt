package com.mamaos.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.mamaos.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Actualizaciones desde Supabase:
 *  - Tabla public.mamaos_versions (flavor, version_code, version_name, apk_path, notes): la última versión publicada.
 *  - Bucket público "mamaos" de Storage: el archivo APK (apk_path).
 * Funciona en Pro y en Basic (Basic solo usa internet para esto).
 */
object Updater {
    data class Release(val code: Int, val name: String, val apkPath: String, val notes: String)

    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    private val base get() = BuildConfig.UPDATE_URL.trimEnd('/')
    val configured get() = base.isNotEmpty() && BuildConfig.UPDATE_KEY.isNotEmpty()

    /** Última versión publicada para esta APK (pro/basic), o null si no hay red. */
    fun latest(): Release? {
        if (!configured) return null
        val url = "$base/rest/v1/mamaos_versions?select=version_code,version_name,apk_path,notes" +
            "&flavor=eq.${BuildConfig.FLAVOR}&order=version_code.desc&limit=1"
        return runCatching {
            http.newCall(Request.Builder().url(url).header("apikey", BuildConfig.UPDATE_KEY).build()).execute().use { r ->
                if (!r.isSuccessful) return null
                val arr = JSONArray(r.body!!.string())
                if (arr.length() == 0) return null
                val o = arr.getJSONObject(0)
                Release(o.getInt("version_code"), o.getString("version_name"), o.getString("apk_path"), o.optString("notes"))
            }
        }.getOrNull()
    }

    fun isNewer(r: Release) = r.code > BuildConfig.VERSION_CODE

    /** Descarga el APK al caché. [progress] recibe 0..100 (o -1 si no se conoce el tamaño). */
    fun download(ctx: Context, r: Release, progress: (Int) -> Unit): File? {
        val dir = File(ctx.cacheDir, "update").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "MamaOS-${r.name}.apk")
        val url = "$base/storage/v1/object/public/mamaos/${r.apkPath}"
        return runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body!!
                val total = body.contentLength()
                body.byteStream().use { input ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024); var done = 0L; var last = -2
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            o.write(buf, 0, n); done += n
                            val pct = if (total > 0) (done * 100 / total).toInt() else -1
                            if (pct != last) { last = pct; progress(pct) }
                        }
                    }
                }
            }
            out
        }.getOrNull()
    }

    /** Android pide permiso una vez para que MamaOS pueda instalar su actualización. */
    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(ctx: Context) = runCatching {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Abre el instalador de Android con el APK descargado (la persona confirma "Actualizar"). */
    fun install(ctx: Context, apk: File) {
        // Pro con bloqueo de instalaciones activo: se abre una ventana de 10 min para poder actualizar MamaOS
        if (!BuildConfig.STANDALONE) runCatching { com.mamaos.senior.InstallGuard.allowFor(ctx, 10) }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
