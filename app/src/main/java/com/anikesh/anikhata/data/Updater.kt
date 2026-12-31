package com.anikesh.anikhata.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.anikesh.anikhata.BuildConfig
import com.anikesh.anikhata.core.Version
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class Update(val version: String, val apkUrl: String, val notes: String)

/**
 * Looks at the project's newest GitHub release and installs it over this one.
 * The request carries nothing about the user or the book. Android itself refuses
 * an APK that is not signed with the same key as the installed app.
 */
object Updater {
    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = 30_000
        setRequestProperty("User-Agent", "AniKhata")
    }

    fun parse(json: String, current: String): Update? {
        val r = JSONObject(json)
        val version = r.getString("tag_name").removePrefix("v")
        if (!Version.isNewer(version, current)) return null
        val assets = r.getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val url = a.getString("browser_download_url")
            if (a.getString("name").endsWith(".apk") && url.startsWith("https://")) return Update(version, url, r.optString("body"))
        }
        return null
    }

    /** Null when up to date. Throws when it could not find out. */
    suspend fun check(): Update? = withContext(Dispatchers.IO) {
        val c = open("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
        try {
            when (c.responseCode) {
                200 -> parse(c.inputStream.bufferedReader().readText(), BuildConfig.VERSION_NAME)
                404 -> null // nothing published yet
                else -> throw IOException("HTTP ${c.responseCode}")
            }
        } finally { c.disconnect() }
    }

    suspend fun download(context: Context, update: Update, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "AniKhata-${update.version.filter { it.isDigit() || it == '.' }}.apk")
        val c = open(update.apkUrl)
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val size = c.contentLengthLong
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (size > 0) progress(done.toFloat() / size)
                    }
                    if (size > 0 && done != size) throw IOException("Download was cut short")
                }
            }
            file
        } finally { c.disconnect() }
    }

    /** Returns false when the user was sent to allow installs first and should tap again. */
    fun install(context: Context, file: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}
