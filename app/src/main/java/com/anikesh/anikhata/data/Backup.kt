package com.anikesh.anikhata.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One password-protected file with the whole book in it: every record, photo and document. */
class Backup(private val context: Context, private val repo: Repo, private val prefs: Prefs) {

    class NewerVersion : IOException("Backup is from a newer version of the app")

    fun write(out: OutputStream, password: String) {
        ZipOutputStream(Crypto.encryptTo(out, password)).use { zip ->
            zip.putNextEntry(ZipEntry("data.json"))
            zip.write(dump().toString().toByteArray())
            zip.closeEntry()
            repo.attachmentDir.listFiles().orEmpty().forEach { f ->
                zip.putNextEntry(ZipEntry("attachments/${f.name}"))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        prefs.lastBackup = System.currentTimeMillis()
    }

    private fun dump(): JSONObject {
        val tables = JSONObject()
        for (t in Db.TABLES) {
            val rows = JSONArray()
            repo.db.rawQuery("SELECT * FROM $t", null).use { c ->
                while (c.moveToNext()) {
                    val row = JSONObject()
                    for (i in 0 until c.columnCount) when (c.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> {}
                        Cursor.FIELD_TYPE_INTEGER -> row.put(c.getColumnName(i), c.getLong(i))
                        Cursor.FIELD_TYPE_FLOAT -> row.put(c.getColumnName(i), c.getDouble(i))
                        else -> row.put(c.getColumnName(i), c.getString(i))
                    }
                    // This phone's key cannot be moved, so the number travels under the backup's password.
                    if (t == "customers") row.put("aadhaar_enc", Crypto.decrypt(row.optString("aadhaar_enc")))
                    rows.put(row)
                }
            }
            tables.put(t, rows)
        }
        val settings = JSONObject()
        Prefs.PORTABLE.forEach { settings.put(it, prefs.sp.getString(it, "")) }
        return JSONObject().put("schema", Db.VERSION).put("createdAt", System.currentTimeMillis()).put("tables", tables).put("settings", settings)
    }

    /**
     * Replaces the whole book. The file is read and checked completely before
     * anything is touched, so a wrong password or damaged file changes nothing.
     */
    fun restore(input: InputStream, password: String) {
        val temp = File(context.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            var json: JSONObject? = null
            ZipInputStream(Crypto.decryptFrom(input, password)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.name == "data.json") json = JSONObject(String(zip.readBytes()))
                    else if (e.name.matches(Regex("attachments/[0-9a-f-]{36}"))) File(temp, e.name.substringAfter('/')).outputStream().use { zip.copyTo(it) }
                }
            }
            val data = json ?: throw Crypto.NotABackup()
            if (data.getInt("schema") > Db.VERSION) throw NewerVersion()
            load(data.getJSONObject("tables"))
            val old = repo.attachmentDir.listFiles().orEmpty().map { it.name }.toSet()
            val new = temp.listFiles().orEmpty()
            new.forEach { it.copyTo(repo.file(it.name), overwrite = true) }
            (old - new.map { it.name }.toSet()).forEach { repo.file(it).delete() }
            val settings = data.getJSONObject("settings")
            prefs.restore(settings.keys().asSequence().associateWith { settings.getString(it) })
            repo.changed()
        } finally { temp.deleteRecursively() }
    }

    private fun load(tables: JSONObject) {
        val db = repo.db
        db.beginTransaction()
        try {
            Db.TABLES.reversed().sortedBy { listOf("receipts", "loans", "customers").indexOf(it).let { i -> if (i < 0) 9 else i } }
                .forEach { db.delete(it, null, null) }
            for (t in Db.TABLES) {
                val rows = tables.optJSONArray(t) ?: continue
                val columns = db.rawQuery("SELECT * FROM $t LIMIT 0", null).use { it.columnNames.toSet() }
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    if (t == "customers") row.put("aadhaar_enc", Crypto.encrypt(row.optString("aadhaar_enc")))
                    val v = ContentValues()
                    row.keys().forEach { k ->
                        if (k in columns) when (val x = row.get(k)) {
                            is Int -> v.put(k, x); is Long -> v.put(k, x); is Double -> v.put(k, x); else -> v.put(k, x.toString())
                        }
                    }
                    db.insertOrThrow(t, null, v)
                }
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}
