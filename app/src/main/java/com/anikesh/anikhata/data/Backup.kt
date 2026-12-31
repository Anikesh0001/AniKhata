package com.anikesh.anikhata.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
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

    class FolderGone : IOException("The backup folder cannot be opened")

    /** Makes a new file in the folder the user chose. Earlier backups there are left alone. */
    fun writeToFolder(folder: Uri, name: String, password: String) {
        val cr = context.contentResolver
        val dir = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        val file = runCatching { DocumentsContract.createDocument(cr, dir, "application/octet-stream", name) }.getOrNull() ?: throw FolderGone()
        val before = prefs.lastBackup
        try {
            (cr.openOutputStream(file, "w") ?: throw FolderGone()).use { write(it, password) }
        } catch (e: Exception) {
            // Half a backup must not be mistaken for a whole one.
            prefs.lastBackup = before
            runCatching { DocumentsContract.deleteDocument(cr, file) }
            throw e
        }
    }

    /** "Backups/AniKhata" for the phone's own storage, otherwise the name the storage app gives it. */
    fun folderName(folder: Uri): String {
        val id = DocumentsContract.getTreeDocumentId(folder)
        if (folder.authority == "com.android.externalstorage.documents") return id.substringAfter(':').ifEmpty { id }
        return runCatching {
            context.contentResolver.query(DocumentsContract.buildDocumentUriUsingTree(folder, id), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: id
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
            load(data.getJSONObject("tables"), data.getInt("schema"))
            val old = repo.attachmentDir.listFiles().orEmpty().map { it.name }.toSet()
            val new = temp.listFiles().orEmpty()
            new.forEach { it.copyTo(repo.file(it.name), overwrite = true) }
            (old - new.map { it.name }.toSet()).forEach { repo.file(it).delete() }
            val settings = data.getJSONObject("settings")
            prefs.restore(settings.keys().asSequence().associateWith { settings.getString(it) })
            repo.changed()
        } finally { temp.deleteRecursively() }
    }

    private fun load(tables: JSONObject, schema: Int) {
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
            if (schema < 4) db.execSQL(Db.DAILY_FROM_START) // the same change an app update makes
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}
