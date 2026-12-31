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

internal fun Customer.matches(q: String): Boolean {
    val s = q.trim()
    if (s.isEmpty()) return true
    val digits = Aadhaar.digits(s)
    return name.contains(s, true) || father.contains(s, true) || area.contains(s, true) || code.contains(s, true) || (digits.length >= 3 && (phone.contains(digits) || (digits.length == 4 && aadhaarLast4 == digits)))
}

@Composable
fun CustomerList(go: (String) -> Unit, bar: @Composable () -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    val book = load { App.repo.book() }
    Page(t("Customers", "ग्राहक"), bottom = bar, scroll = false, actions = {
        IconButton({ go("export-all") }) { Icon(Icons.Filled.Download, t("Export", "एक्सपोर्ट")) }
        IconButton({ go("customer-new") }) { Icon(Icons.Filled.PersonAdd, t("New customer", "नया ग्राहक")) }
    }) {
        val b = book ?: return@Page
        CustomerRows(b, q, { q = it }, t("No customers yet. Add your first one.", "अभी कोई ग्राहक नहीं। पहला ग्राहक जोड़ें।")) { go("customer/${it.id}") }
    }
}

@Composable
private fun CustomerRows(b: Book, q: String, onQ: (String) -> Unit, empty: String, onClick: (Customer) -> Unit) {
    val shown = b.customers.filter { it.matches(q) }
    if (b.customers.isNotEmpty()) Field(t("Search name, mobile or area", "नाम, मोबाइल या इलाका खोजें"), q, onQ, Modifier.padding(horizontal = 16.dp), trailing = { Icon(Icons.Filled.Search, null) })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp)) {
        if (shown.isEmpty()) item { Hint(if (b.customers.isEmpty()) empty else t("Nobody matches this search.", "इस खोज से कोई नहीं मिला।"), Modifier.padding(top = 20.dp)) }
        items(shown, { it.id }) { c -> CustomerLine(b, c) { onClick(c) } }
    }
}

@Composable
fun CustomerLine(b: Book, c: Customer, onClick: () -> Unit) {
    val loans = b.loansByCustomer[c.id].orEmpty()
    val late = loans.maxOfOrNull { b.state(it).daysLate } ?: 0
    val owes = b.owes(c.id)
    Line(c.name, listOf(c.area, c.phone).filter { it.isNotBlank() }.joinToString(" · "), if (loans.isEmpty()) "" else owes.shown(),
        when { late > 0 -> lateText(late); loans.isNotEmpty() && owes == 0L -> t("Settled", "चुकता"); else -> "" }, if (late > 0) LocalInks.current.late else androidx.compose.ui.graphics.Color.Unspecified,
        lead = { Avatar(c.name, c.photoId) }, onClick = onClick)
}

@Composable
fun PickCustomer(go: (String) -> Unit, back: () -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    val book = load { App.repo.book() }
    Page(t("Who is the loan for?", "लोन किसे देना है?"), back, scroll = false, actions = { TextButton({ go("customer-new") }) { Text(t("New", "नया")) } }) {
        val b = book ?: return@Page
        CustomerRows(b, q, { q = it }, t("Add the customer first, then give the loan.", "पहले ग्राहक जोड़ें, फिर लोन दें।")) { go("loan-new/${it.id}") }
    }
}

@Composable
fun CustomerScreen(id: String, go: (String) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val data = load(id) { App.repo.customer(id) to App.repo.book() }
    var menu by remember { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var aadhaar by remember { mutableStateOf<String?>(null) }
    val c = data?.first
    val loans = data?.second?.loansByCustomer?.get(id).orEmpty()
    Page(c?.name ?: "", back, actions = {
        IconButton({ go("customer-edit/$id") }) { Icon(Icons.Filled.Edit, t("Edit", "बदलें")) }
        IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, t("More", "और")) }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(t("Delete customer", "ग्राहक हटाएं")) }, { menu = false
                if (loans.any { !it.closed }) Share.toast(context, t("Close or delete the active loans first", "पहले चालू लोन बंद करें या हटाएं")) else deleting = true })
        }
    }) {
        if (data == null || c == null) return@Page
        val b = data.second
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Opens the photo full size, or the form to add one.
            Box(Modifier.clip(CircleShape).clickable(onClickLabel = t("Customer photo", "ग्राहक की फ़ोटो")) {
                if (c.photoId.isEmpty()) go("customer-edit/$id") else Share.open(context, App.repo.file(c.photoId), c.name + ".jpg", "image/*")
            }) { Avatar(c.name, c.photoId, 64.dp) }
            Spacer(Modifier.width(16.dp))
            Figure(t("Balance to pay", "बाकी रकम"), b.owes(id).shown(), Modifier.weight(1f))
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ go("loan-new/$id") }, Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text(t("Give loan", "लोन दें")) }
            BigIconButton(Icons.Filled.Description, t("Statement", "स्टेटमेंट"), Modifier.weight(1f)) { go("export/$id") }
        }
        if (c.phone.isNotEmpty()) {
            val due = loans.sumOf { b.state(it).dueNow }
            val late = loans.maxOfOrNull { b.state(it).daysLate } ?: 0
            if (due > 0) { Section(t("Send reminder", "याद दिलाएं") + " · " + due.shown()); MessageLanguage() }
            val instalment = loans.any { it.hasInstalments && b.state(it).dueNow > 0 }
            MessageButtons(c.phone, { if (due > 0) Messages.reminder(c, due, late, instalment) else "" }, Modifier.padding(top = 8.dp)) { if (due > 0) App.repo.markReminded(loans.filter { b.state(it).dueNow > 0 }.map { it.id }) }
        }
        Section(t("Loans", "लोन"))
        if (loans.isEmpty()) Hint(t("No loans yet.", "अभी कोई लोन नहीं।"))
        loans.sortedBy { it.closed }.forEach { LoanLine(it, b.state(it), go) }

        Section(t("Details", "जानकारी"))
        Fact(t("Customer code", "ग्राहक कोड"), c.code)
        if (c.father.isNotEmpty()) Fact(t("Father's name", "पिता का नाम"), c.father)
        if (c.phone.isNotEmpty()) Row(Modifier.clickable { Share.dial(context, c.phone) }) { Fact(t("Mobile", "मोबाइल"), c.phone, MaterialTheme.colorScheme.primary) }
        if (c.area.isNotEmpty()) Fact(t("Area", "इलाका"), c.area)
        if (c.address.isNotEmpty()) Fact(t("Address", "पता"), c.address)
        if (c.aadhaarLast4.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Fact(t("Aadhaar", "आधार"), aadhaar?.let(Aadhaar::format) ?: Aadhaar.masked(c.aadhaarLast4)) }
            TextButton({
                aadhaar = if (aadhaar != null) null else runCatching { Crypto.decrypt(c.aadhaarEnc) }
                    .onFailure { Share.toast(context, t("Could not read it on this phone. Edit the customer and enter it again.", "इस फ़ोन पर नहीं खुला। ग्राहक में दोबारा डालें।")) }.getOrNull()
            }) { Text(if (aadhaar == null) t("Show", "दिखाएं") else t("Hide", "छिपाएं")) }
        }
        if (c.notes.isNotEmpty()) Fact(t("Notes", "नोट"), c.notes)
        Files(id)
        val receipts = b.receipts.filter { it.customerId == id }
        if (receipts.isNotEmpty()) {
            Section(t("Payments", "जमा") + " (${receipts.size})")
            var all by rememberSaveable { mutableStateOf(false) }
            (if (all) receipts else receipts.take(10)).forEach { ReceiptLine(it, null, go) }
            if (!all && receipts.size > 10) TextButton({ all = true }) { Text(t("Show all", "सभी दिखाएं")) }
        }
    }
    if (deleting) Confirm(t("Delete this customer?", "यह ग्राहक हटाएं?"), t("Their Aadhaar number, photos and documents are erased. Closed loans stay in your reports.", "आधार नंबर, फ़ोटो और कागज़ मिट जाएंगे। बंद लोन रिपोर्ट में रहेंगे।"), t("Delete", "हटाएं"), { deleting = false }) { back(); App.repo.deleteCustomer(id) }
}

@Composable
fun LoanLine(l: Loan, s: LoanState, go: (String) -> Unit) = Line(
    "${l.principal.shown()} · ${l.type.label}", "${l.code} · ${l.start.show()}" + if (s.daysLate > 0) " · " + lateText(s.daysLate) else "",
    if (l.closed) t("Closed", "बंद") else s.toClose.shown(), if (l.closed) "" else t("left", "बाकी"),
    if (l.closed) MaterialTheme.colorScheme.onSurfaceVariant else androidx.compose.ui.graphics.Color.Unspecified, subColor = if (s.daysLate > 0) LocalInks.current.late else androidx.compose.ui.graphics.Color.Unspecified,
) { go("loan/${l.id}") }

@Composable
fun CustomerForm(id: String, back: () -> Unit, done: (String) -> Unit) {
    val context = LocalContext.current
    var ready by rememberSaveable { mutableStateOf(id.isEmpty()) }
    var name by rememberSaveable { mutableStateOf("") }
    var father by rememberSaveable { mutableStateOf("") }
    var photo by rememberSaveable { mutableStateOf("") } // a new picture, waiting for Save
    var noPhoto by rememberSaveable { mutableStateOf(false) }
    var phone by rememberSaveable { mutableStateOf("") }
    var area by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    // Not saved state: a full Aadhaar number should not be written there in the clear.
    var aadhaar by remember { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }
    val old = load(id) { if (id.isEmpty()) null else App.repo.customer(id) }
    val others = load { App.repo.customers() }.orEmpty()
    LaunchedEffect(old) { if (!ready && old != null) { name = old.name; father = old.father; phone = old.phone; area = old.area; address = old.address; notes = old.notes; ready = true } }

    // One contact, chosen in the phone's own picker, so no permission to read them all.
    val contact = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.data?.let { uri ->
            runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use {
                    if (it.moveToFirst()) { if (name.isBlank()) name = it.getString(0) ?: ""; phone = (it.getString(1) ?: "").let { n -> Phone.normalize(n) ?: n } }
                }
            }.onFailure { Share.toast(context, t("Could not read that contact", "वह कॉन्टैक्ट नहीं खुला")) }
        }
    }
    val picker = rememberFacePicker { photo = it.path; noPhoto = false }
    val badPhone = Phone.normalize(phone) == null
    val hasAadhaar = !old?.aadhaarLast4.isNullOrEmpty()
    // Required for every customer; one already saved is kept when the box is left empty.
    val badAadhaar = if (aadhaar.isEmpty()) !hasAadhaar else !Aadhaar.isValid(aadhaar)
    val same = Phone.normalize(phone)?.let { p -> others.firstOrNull { it.phone == p && it.id != id } }
    Page(if (id.isEmpty()) t("New customer", "नया ग्राहक") else t("Edit customer", "ग्राहक बदलें"), back, bottom = {
        BottomAction(t("Save customer", "ग्राहक सेव करें"), ready) {
            tried = true
            if (name.isNotBlank() && !badPhone && !badAadhaar) {
                val c = (old ?: Customer("", "", "")).copy(name = name.trim(), father = father.trim(), phone = Phone.normalize(phone)!!, area = area.trim(), address = address.trim(), notes = notes.trim())
                runCatching { App.repo.saveCustomer(c, aadhaar.ifEmpty { null }) }
                    .onSuccess { saved ->
                        // The customer is safe by now, so a bad picture only costs the picture.
                        runCatching {
                            if (photo.isNotEmpty()) File(photo).let { f -> App.repo.setCustomerPhoto(saved.id, t("Customer photo", "ग्राहक की फ़ोटो") + ".jpg", f); f.delete() }
                            else if (noPhoto) App.repo.clearCustomerPhoto(saved.id)
                        }.onFailure { Share.toast(context, t("Customer saved, but not the photo. Add it again.", "ग्राहक सेव हुआ, पर फ़ोटो नहीं। फिर से जोड़ें।")) }
                        done(saved.id)
                    }.onFailure { Share.toast(context, t("Could not save: ", "सेव नहीं हुआ: ") + it.message) }
            }
        }
    }) {
        val shownPhoto = when { photo.isNotEmpty() -> File(photo); noPhoto || old?.photoId.isNullOrEmpty() -> null; else -> App.repo.file(old!!.photoId) }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(name.ifBlank { "?" }, "", 80.dp, shownPhoto); Spacer(Modifier.width(16.dp))
            Column {
                Text(t("Customer photo", "ग्राहक की फ़ोटो"), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(picker.camera, { Text(t("Camera", "कैमरा")) }, leadingIcon = { Icon(Icons.Filled.PhotoCamera, null, Modifier.size(18.dp)) })
                    AssistChip(picker.gallery, { Text(t("Gallery", "गैलरी")) }, leadingIcon = { Icon(Icons.Filled.Image, null, Modifier.size(18.dp)) })
                }
                if (shownPhoto != null) TextButton({ photo = ""; noPhoto = true }, contentPadding = PaddingValues(0.dp)) { Text(t("Remove photo", "फ़ोटो हटाएं")) }
            }
        }
        Field(t("Name", "नाम"), name, { name = it }, error = if (tried && name.isBlank()) t("Enter the name", "नाम डालें") else null)
        Field(t("Father's name", "पिता का नाम"), father, { father = it })
        Field(t("Mobile", "मोबाइल"), phone, { phone = it }, keyboard = KeyboardType.Phone, error = if (badPhone && (tried || phone.length >= 10)) t("Enter a 10 digit mobile number", "10 अंकों का मोबाइल नंबर डालें") else null,
            hint = same?.let { t("${it.name} already has this number", "यह नंबर ${it.name} का भी है") },
            trailing = { IconButton({ runCatching { contact.launch(android.content.Intent(android.content.Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) } }) { Icon(Icons.Filled.Contacts, t("Choose from contacts", "कॉन्टैक्ट से चुनें")) } })
        Field(t("Aadhaar number", "आधार नंबर"), aadhaar, { v -> aadhaar = Aadhaar.digits(v).take(12) }, keyboard = KeyboardType.Number,
            error = if (badAadhaar && aadhaar.isEmpty() && tried) t("Enter the 12 digit Aadhaar number", "12 अंकों का आधार नंबर डालें") else if (badAadhaar && aadhaar.isNotEmpty() && (tried || aadhaar.length == 12)) t("This is not a valid Aadhaar number. Check the digits.", "यह सही आधार नंबर नहीं है। अंक जांचें।") else null,
            hint = when {
                aadhaar.isNotEmpty() -> Aadhaar.format(aadhaar)
                hasAadhaar -> t("Saved: ${Aadhaar.masked(old!!.aadhaarLast4)}. Leave empty to keep it.", "सेव है: ${Aadhaar.masked(old.aadhaarLast4)}। वही रखना है तो खाली छोड़ें।")
                else -> t("Stored encrypted. Never printed in full.", "एन्क्रिप्ट करके रखा जाता है। पूरा कभी प्रिंट नहीं होता।")
            })
        Field(t("Area", "इलाका"), area, { area = it })
        Field(t("Address", "पता"), address, { address = it }, lines = 2)
        Field(t("Notes", "नोट"), notes, { notes = it }, lines = 2)
        if (id.isEmpty()) Hint(t("After saving you can add photos and documents.", "सेव करने के बाद फ़ोटो और कागज़ जोड़ सकते हैं।"), Modifier.padding(top = 12.dp))
    }
}
