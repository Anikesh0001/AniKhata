package com.anikesh.anikhata.export

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import androidx.core.content.FileProvider
import com.anikesh.anikhata.t
import java.io.File

object Share {
    fun newFile(context: Context, name: String): File =
        File(File(context.cacheDir, "exports").apply { mkdirs() }, name.replace(Regex("[^\\p{L}\\p{M}\\p{N}._-]+"), "-"))

    fun uri(context: Context, file: File, name: String = file.name): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file, name)

    fun toast(context: Context, s: String) = Toast.makeText(context, s, Toast.LENGTH_LONG).show()

    private fun start(context: Context, i: Intent): Boolean = try {
        context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: ActivityNotFoundException) { false }

    fun files(context: Context, files: List<File>, mime: String) {
        val uris = ArrayList(files.map { uri(context, it) })
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        i.type = mime
        i.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        start(context, Intent.createChooser(i, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    /** Opens the chat with the message typed in. The user presses send. */
    fun whatsApp(context: Context, phone: String, text: String): Boolean {
        val ok = start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/91$phone?text=" + Uri.encode(text))))
        if (!ok) toast(context, t("WhatsApp is not installed", "WhatsApp इंस्टॉल नहीं है"))
        return ok
    }

    /** The phone's normal messages app, with the message typed in. Needs no SMS permission. */
    fun sms(context: Context, phone: String, text: String): Boolean {
        val ok = start(context, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:+91$phone")).putExtra("sms_body", text))
        if (!ok) toast(context, t("No messages app found", "मैसेज ऐप नहीं मिला"))
        return ok
    }

    fun dial(context: Context, phone: String) { start(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:+91$phone"))) }

    fun open(context: Context, file: File, name: String, mime: String) {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri(context, file, name), mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (!start(context, i)) toast(context, t("No app on this phone can open this file", "इस फ़ाइल को खोलने वाला ऐप नहीं है"))
    }

    fun print(context: Context, pdf: File) {
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, c: CancellationSignal?, cb: LayoutResultCallback, b: Bundle?) =
                cb.onLayoutFinished(PrintDocumentInfo.Builder(pdf.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), old != new)
            override fun onWrite(p: Array<out PageRange>?, out: ParcelFileDescriptor, c: CancellationSignal?, cb: WriteResultCallback) = try {
                pdf.inputStream().use { i -> ParcelFileDescriptor.AutoCloseOutputStream(out).use { i.copyTo(it) } }
                cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) { cb.onWriteFailed(e.message) }
        }
        context.getSystemService(PrintManager::class.java).print(pdf.name, adapter, null)
    }
}
