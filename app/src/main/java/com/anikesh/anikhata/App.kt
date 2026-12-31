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
        listOf("exports", "updates", "camera").forEach { File(cacheDir, it).deleteRecursively() }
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
fun t(en: String, hi: String): String = if (App.prefs.hindi) hi else en
