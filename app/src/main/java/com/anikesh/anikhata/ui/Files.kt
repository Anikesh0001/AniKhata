package com.anikesh.anikhata.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.anikesh.anikhata.App
import com.anikesh.anikhata.BuildConfig
import com.anikesh.anikhata.core.*
import com.anikesh.anikhata.data.*
import com.anikesh.anikhata.export.*
import com.anikesh.anikhata.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private const val MAX_FILE = 50L * 1024 * 1024

/** Photos and documents kept with a customer or a loan. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Files(ownerId: String, isCustomer: Boolean = true) {
    val context = LocalContext.current.applicationContext
    val here = LocalContext.current
    val list = load(ownerId) { App.repo.attachments(ownerId) }.orEmpty()
    var camera by rememberSaveable { mutableStateOf("") }
    var chosen by remember { mutableStateOf<Attachment?>(null) }
    var deleting by remember { mutableStateOf<Attachment?>(null) }

    fun add(uris: List<android.net.Uri>) { App.scope.launch {
        uris.forEach { uri ->
            runCatching { withContext(Dispatchers.IO) {
                val cr = context.contentResolver
                var name = ""
                var size = 0L
                cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use {
                    if (it.moveToFirst()) { name = it.getString(0) ?: ""; size = if (it.isNull(1)) 0 else it.getLong(1) }
                }
                if (size > MAX_FILE) error(t("The file is over 50 MB", "फ़ाइल 50 MB से बड़ी है"))
                val mime = cr.getType(uri) ?: "application/octet-stream"
                App.repo.addAttachment(ownerId, name.ifBlank { if (mime.startsWith("image/")) "Photo.jpg" else "Document" }, mime, cr.openInputStream(uri)!!)
            } }.onFailure { Share.toast(context, t("Could not add the file. ", "फ़ाइल नहीं जुड़ी। ") + (it.message ?: "")) }
        }
    } }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { add(it) }
    val docs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { add(it) }
    val shoot = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = File(camera)
        if (ok && camera.isNotEmpty()) App.scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                // Camera originals are huge; this size still reads clearly on paper.
                val small = File(f.path + ".small")
                val bmp = decode(f, 2000) ?: error("")
                small.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
                App.repo.addAttachment(ownerId, t("Photo", "फ़ोटो") + " ${LocalDate.now()}.jpg", "image/jpeg", small.inputStream())
                f.delete(); small.delete()
            } }.onFailure { Share.toast(context, t("Could not save the photo", "फ़ोटो सेव नहीं हुई")) }
        }
    }

    Section(t("Photos and documents", "फ़ोटो और कागज़"))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip({
            val f = File(File(context.cacheDir, "camera").apply { mkdirs() }, "${System.currentTimeMillis()}.jpg")
            camera = f.path
            runCatching { shoot.launch(Share.uri(context, f)) }.onFailure { Share.toast(context, t("No camera app found", "कैमरा ऐप नहीं मिला")) }
        }, { Text(t("Take photo", "फ़ोटो खींचें")) }, leadingIcon = { Icon(Icons.Filled.PhotoCamera, null, Modifier.size(18.dp)) })
        AssistChip({ photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, { Text(t("Gallery", "गैलरी")) }, leadingIcon = { Icon(Icons.Filled.Image, null, Modifier.size(18.dp)) })
        AssistChip({ runCatching { docs.launch(arrayOf("*/*")) } }, { Text(t("Document", "कागज़")) }, leadingIcon = { Icon(Icons.Filled.AttachFile, null, Modifier.size(18.dp)) })
    }
    if (list.isEmpty()) Hint(if (isCustomer) t("Keep an ID card, agreement or shop photo here.", "पहचान पत्र, कागज़ या दुकान की फ़ोटो यहां रखें।") else t("Keep the agreement or cheque photo here.", "एग्रीमेंट या चेक की फ़ोटो यहां रखें।"))
    list.forEach { a ->
        Line(a.name, java.time.Instant.ofEpochMilli(a.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate().show() + " · " + android.text.format.Formatter.formatShortFileSize(context, a.size), lead = {
            val pic = if (a.isImage) rememberPicture(App.repo.file(a.id), 150) else null
            Box(Modifier.size(44.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) {
                if (pic != null) Image(pic, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(if (a.isImage) Icons.Filled.Image else Icons.Filled.Description, null)
            }
        }) { chosen = a }
    }
    chosen?.let { a ->
        AlertDialog({ chosen = null }, { TextButton({ chosen = null }) { Text(t("Close", "बंद करें")) } }, title = { Text(a.name, maxLines = 2, overflow = TextOverflow.Ellipsis) }, text = {
            Column {
                TextButton({ chosen = null; Share.open(here, App.repo.file(a.id), a.name, a.mime) }) { Text(t("Open", "खोलें")) }
                if (isCustomer && a.isImage) TextButton({ chosen = null; App.repo.customer(ownerId)?.let { App.repo.saveCustomer(it.copy(photoId = a.id), null) } }) { Text(t("Use as customer photo", "ग्राहक की फ़ोटो बनाएं")) }
                TextButton({ chosen = null; deleting = a }) { Text(t("Delete", "हटाएं")) }
            }
        })
    }
    deleting?.let { a -> Confirm(t("Delete this file?", "यह फ़ाइल हटाएं?"), a.name, t("Delete", "हटाएं"), { deleting = null }) { App.repo.deleteAttachment(a.id) } }
}

class FacePicker(val camera: () -> Unit, val gallery: () -> Unit)

/** One picture for a customer, shrunk and turned upright, handed over as a temporary file. */
@Composable
fun rememberFacePicker(onPhoto: (File) -> Unit): FacePicker {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var shot by rememberSaveable { mutableStateOf("") }
    val latest by rememberUpdatedState(onPhoto)
    fun temp(kind: String) = File(File(context.cacheDir, "camera").apply { mkdirs() }, "$kind-${System.currentTimeMillis()}.jpg")
    fun use(read: (File) -> File) = scope.launch {
        runCatching { withContext(Dispatchers.IO) {
            val raw = read(temp("raw"))
            val bmp = decode(raw, 1000) ?: error("not a picture")
            temp("face").also { f -> f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }; raw.delete() }
        } }.onSuccess { latest(it) }.onFailure { Share.toast(context, t("Could not use that photo", "वह फ़ोटो नहीं खुली")) }
    }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok && shot.isNotEmpty()) use { File(shot) } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) use { f -> context.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } }; f }
    }
    return FacePicker({
        val f = temp("shot"); shot = f.path
        runCatching { take.launch(Share.uri(context, f)) }.onFailure { Share.toast(context, t("No camera app found", "कैमरा ऐप नहीं मिला")) }
    }, { runCatching { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } })
}
