package com.anikesh.anikhata.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Settings, held as Compose state so screens follow a change at once. */
class Prefs(context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private inner class Text(val key: String, val default: String = "") {
        private var state by mutableStateOf(sp.getString(key, default) ?: default)
        operator fun getValue(t: Any?, p: Any?) = state
        operator fun setValue(t: Any?, p: Any?, v: String) { state = v; sp.edit().putString(key, v).apply() }
    }
    private inner class Flag(val key: String, val default: Boolean = false) {
        private var state by mutableStateOf(sp.getBoolean(key, default))
        operator fun getValue(t: Any?, p: Any?) = state
        operator fun setValue(t: Any?, p: Any?, v: Boolean) { state = v; sp.edit().putBoolean(key, v).apply() }
    }
    private inner class Number(val key: String) {
        private var state by mutableStateOf(sp.getLong(key, 0))
        operator fun getValue(t: Any?, p: Any?) = state
        operator fun setValue(t: Any?, p: Any?, v: Long) { state = v; sp.edit().putLong(key, v).apply() }
    }

    var ownerName by Text("owner")
    var business by Text("business")
    var phone by Text("phone")
    /** Written after the owner's name in messages: "Name (Dealer)". */
    var role by Text("role", DEFAULTS.getValue("role"))
    var upi by Text("upi")
    var footer by Text("footer")
    var hindi by Flag("hindi")
    /** Language of messages to customers: "en", "hi", or empty to follow the app. */
    var messageLang by Text("messageLang")
    /** The folder chosen for backups, as a document tree address. */
    var backupFolder by Text("backupFolder")
    var theme by Text("theme", "system")
    var pinHash by Text("pin")
    var biometric by Flag("biometric")
    var hideAmounts by Flag("hideAmounts")
    var blockScreenshots by Flag("blockScreenshots")
    var pinFails by Number("pinFails")
    var pinWaitUntil by Number("pinWaitUntil")
    var lastBackup by Number("lastBackup")
    var skippedUpdate by Text("skippedUpdate")

    /** The name customers see. */
    val displayName get() = business.ifBlank { ownerName }

    val messageHindi get() = if (messageLang.isEmpty()) hindi else messageLang == "hi"

    companion object {
        /** Carried in a backup. The PIN and screen settings belong to the phone, not the book. */
        val PORTABLE = listOf("owner", "business", "phone", "role", "upi", "footer")
        val DEFAULTS = mapOf("role" to "Dealer")
    }

    fun restore(values: Map<String, String>) {
        ownerName = values["owner"] ?: ownerName
        business = values["business"] ?: business
        phone = values["phone"] ?: phone
        role = values["role"] ?: role
        upi = values["upi"] ?: upi
        footer = values["footer"] ?: footer
    }
}
