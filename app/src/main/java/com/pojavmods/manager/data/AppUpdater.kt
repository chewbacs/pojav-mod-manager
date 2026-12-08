package com.pojavmods.manager.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.pojavmods.manager.BuildConfig
import org.json.JSONObject
import java.io.File

/** Checks the app's own GitHub releases and installs a newer APK. */
object AppUpdater {
    data class Release(val version: String, val notes: String, val apkUrl: String, val size: Long)

    val enabled: Boolean get() = BuildConfig.UPDATE_REPO.isNotBlank()
    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /** The latest release if it is newer than this build, else null. */
    fun check(): Release? {
        if (!enabled) return null
        val json = JSONObject(Http.get("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest",
            mapOf("Accept" to "application/vnd.github+json")))
        val version = json.getString("tag_name").removePrefix("v")
        if (compare(version, currentVersion) <= 0) return null
        val assets = json.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk") } ?: return null
        return Release(version, json.optString("body").trim(), apk.getString("browser_download_url"), apk.optLong("size"))
    }

    fun download(context: Context, release: Release, progress: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "pojav-mods-${release.version}.apk")
        Http.download(release.apkUrl).use { input ->
            file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (release.size > 0) progress(done.toFloat() / release.size)
                }
            }
        }
        return file
    }

    /** Opens the system installer, or first the "install unknown apps" setting if not allowed yet. */
    fun install(context: Context, apk: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    /** Compares dotted versions numerically: 0.10.0 > 0.9.1. */
    fun compare(a: String, b: String): Int {
        val pa = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
        val pb = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return 0
    }
}
