package com.anikesh.anikhata

import android.app.Application
import android.content.Context
import com.anikesh.anikhata.data.Prefs
import com.anikesh.anikhata.data.Repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        init(this)
        // Shared statements and downloaded updates are only needed once.
        listOf("exports", "updates").forEach { File(cacheDir, it).deleteRecursively() }
        // Android may stop the app while the camera is open, so a photo just taken has to outlive a restart.
        File(cacheDir, "camera").listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86_400_000L }?.forEach { it.delete() }
    }

    companion object {
        lateinit var prefs: Prefs
        lateinit var repo: Repo
        /** For work that must finish even if its screen goes away, like copying a photo in. */
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        fun init(context: Context) {
            prefs = Prefs(context)
            repo = Repo(context)
        }
    }
}

/** The text in the chosen language. Both sit side by side so neither is forgotten. */
fun t(en: String, hi: String): String = if (inHindi) hi else en

private val forced = ThreadLocal<Boolean?>()
val inHindi: Boolean get() = forced.get() ?: App.prefs.hindi

/** Runs [block] in the customer's language, whatever language the app itself is in. */
fun <T> inLanguage(hindi: Boolean, block: () -> T): T {
    val before = forced.get()
    forced.set(hindi)
    try { return block() } finally { forced.set(before) }
}
