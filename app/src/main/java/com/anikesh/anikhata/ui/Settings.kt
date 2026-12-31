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

@Composable
private fun Item(title: String, sub: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) =
    Line(title, sub, lead = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }, onClick = onClick)

@Composable
fun SettingsHome(go: (String) -> Unit, bar: @Composable () -> Unit) = Page(t("Settings", "सेटिंग"), bottom = bar) {
    Item(t("Profile", "प्रोफ़ाइल"), t("Your name, business, UPI and receipt footer", "नाम, व्यापार, UPI और रसीद का फ़ुटर"), Icons.Filled.Store) { go("profile") }
    Item(t("Backup and restore", "बैकअप और रीस्टोर"), if (App.prefs.lastBackup == 0L) t("Never backed up", "अभी तक बैकअप नहीं लिया") else t("Last backup ", "पिछला बैकअप ") + java.time.Instant.ofEpochMilli(App.prefs.lastBackup).atZone(java.time.ZoneId.systemDefault()).toLocalDate().show(), Icons.Filled.Backup) { go("backup") }
    Item(t("Security", "सुरक्षा"), t("PIN, fingerprint and screenshots", "पिन, फ़िंगरप्रिंट और स्क्रीनशॉट"), Icons.Filled.Lock) { go("security") }
    Item(t("Collectors", "वसूली करने वाले"), t("People who receive money for you", "जो आपके लिए रकम लेते हैं"), Icons.Filled.Badge) { go("collectors") }
    Item(t("Export", "एक्सपोर्ट"), t("Statements and lists as PDF or Excel", "स्टेटमेंट और सूची PDF या Excel में"), Icons.Filled.Download) { go("export-all") }
    Item(t("Updates and about", "अपडेट और जानकारी"), t("Version ", "वर्शन ") + BuildConfig.VERSION_NAME, Icons.Filled.SystemUpdate) { go("about") }
    Section(t("Language", "भाषा"))
    Choices(listOf(false, true), App.prefs.hindi, { if (it) "हिन्दी" else "English" }) { App.prefs.hindi = it }
    Section(t("Appearance", "रंग"))
    Choices(listOf("system", "light", "dark"), App.prefs.theme, { when (it) { "light" -> t("Light", "हल्का"); "dark" -> t("Dark", "गहरा"); else -> t("Same as phone", "फ़ोन जैसा") } }) { App.prefs.theme = it }
}

@Composable
fun ProfileForm(back: () -> Unit) {
    val p = App.prefs
    var name by rememberSaveable { mutableStateOf(p.ownerName) }
    var business by rememberSaveable { mutableStateOf(p.business) }
    var role by rememberSaveable { mutableStateOf(p.role) }
    var phone by rememberSaveable { mutableStateOf(p.phone) }
    var upi by rememberSaveable { mutableStateOf(p.upi) }
    var footer by rememberSaveable { mutableStateOf(p.footer) }
    val badPhone = Phone.normalize(phone) == null
    val badUpi = upi.isNotBlank() && !upi.trim().matches(Regex("[\\w.-]{2,}@[A-Za-z][\\w.-]+"))
    Page(t("Profile", "प्रोफ़ाइल"), back, bottom = {
        BottomAction(t("Save profile", "प्रोफ़ाइल सेव करें"), name.isNotBlank() && !badPhone && !badUpi) {
            p.ownerName = name.trim(); p.business = business.trim(); p.role = role.trim(); p.phone = Phone.normalize(phone)!!; p.upi = upi.trim(); p.footer = footer.trim(); back()
        }
    }) {
        Field(t("Your name", "आपका नाम"), name, { name = it }, hint = t("Reminders say they are from this name", "याद दिलाने वाला मैसेज इसी नाम से जाएगा"))
        Field(t("Your role", "आपका पद"), role, { role = it }, hint = t("Written after your name in messages: ", "मैसेज में नाम के बाद: ") + name.trim() + if (role.isBlank()) "" else " (${role.trim()})")
        Field(t("Business name", "व्यापार का नाम"), business, { business = it }, hint = t("Printed on receipts, and above your name in messages", "रसीद पर, और मैसेज में आपके नाम के ऊपर"))
        Field(t("Mobile", "मोबाइल"), phone, { phone = it }, keyboard = KeyboardType.Phone, hint = t("Added to messages you send", "आपके भेजे मैसेज में जुड़ेगा"), error = if (badPhone) t("Enter a 10 digit mobile number", "10 अंकों का मोबाइल नंबर डालें") else null)
        Field(t("UPI ID", "UPI आईडी"), upi, { upi = it }, keyboard = KeyboardType.Email, error = if (badUpi) t("It should look like name@bank", "यह name@bank जैसा होना चाहिए") else null, hint = t("Added to reminders so people can pay you", "याद दिलाने वाले मैसेज में जुड़ेगा"))
        Field(t("Receipt footer", "रसीद का फ़ुटर"), footer, { footer = it }, lines = 2, hint = t("For example: Thank you for your payment", "जैसे: भुगतान के लिए धन्यवाद"))
    }
}

@Composable
fun Security(activity: MainActivity?, back: () -> Unit) {
    var step by remember { mutableStateOf("") } // "", "change", "new", "again", "off"
    var first by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val p = App.prefs
    if (step.isNotEmpty()) {
        androidx.activity.compose.BackHandler { step = "" }
        PinPad(when (step) { "new" -> t("Choose a 4 digit PIN", "4 अंकों का पिन चुनें"); "again" -> t("Enter it once more", "एक बार फिर डालें"); else -> t("Enter your current PIN", "अभी का पिन डालें") }, message) { pin ->
            when (step) {
                "new" -> { first = pin; message = null; step = "again" }
                "again" -> if (pin == first) scope.launch { p.pinHash = withContext(Dispatchers.Default) { Crypto.hashPin(pin) }; p.pinFails = 0; step = "" } else { message = t("The two PINs do not match. Start again.", "दोनों पिन अलग हैं। फिर से शुरू करें।"); step = "new" }
                "change" -> scope.launch {
                    if (withContext(Dispatchers.Default) { Crypto.checkPin(pin, p.pinHash) }) { message = null; step = "new" } else message = t("Wrong PIN. Try again.", "गलत पिन। फिर से डालें।")
                }
                else -> scope.launch {
                    if (withContext(Dispatchers.Default) { Crypto.checkPin(pin, p.pinHash) }) { p.pinHash = ""; p.biometric = false; step = "" } else message = t("Wrong PIN. Try again.", "गलत पिन। फिर से डालें।")
                }
            }
        }
        return
    }
    Page(t("Security", "सुरक्षा"), back) {
        val on = p.pinHash.isNotEmpty()
        Toggle(t("Lock with a PIN", "पिन से लॉक करें"), t("Asked when the app opens, and after a minute away", "ऐप खोलने पर और एक मिनट बाहर रहने पर पूछा जाएगा"), on) { message = null; step = if (it) "new" else "off" }
        if (on && activity?.canUseFingerprint == true) Toggle(t("Fingerprint", "फ़िंगरप्रिंट"), t("Open without typing the PIN", "बिना पिन डाले खोलें"), p.biometric) { p.biometric = it }
        if (on) TextButton({ message = null; step = "change" }) { Text(t("Change PIN", "पिन बदलें")) }
        if (on) TextButton({ Lock.locked = true }) { Text(t("Lock now", "अभी लॉक करें")) }
        Toggle(t("Block screenshots", "स्क्रीनशॉट रोकें"), t("Also hides the app in the recent apps list", "हाल के ऐप्स में भी नहीं दिखेगा"), p.blockScreenshots) { p.blockScreenshots = it }
        Panel { Hint(t("There is no \"forgot PIN\", because nobody else has your data. If you forget it, you must clear the app and restore your backup.", "\"पिन भूल गए\" का विकल्प नहीं है, क्योंकि आपका डेटा किसी और के पास नहीं है। भूलने पर ऐप साफ़ करके बैकअप से वापस लाना होगा।")) }
    }
}

@Composable
fun BackupScreen(back: () -> Unit) {
    val context = LocalContext.current
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var restorePass by remember { mutableStateOf("") }
    var from by remember { mutableStateOf<android.net.Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    val backup = remember { Backup(context.applicationContext, App.repo, App.prefs) }
    val folder = App.prefs.backupFolder
    val folderName = remember(folder) { if (folder.isEmpty()) "" else runCatching { backup.folderName(android.net.Uri.parse(folder)) }.getOrDefault("") }
    val passProblem = when {
        pass.length < 8 -> t("Type a password of at least 8 characters", "कम से कम 8 अक्षर का पासवर्ड डालें")
        pass != again -> t("Type the same password in both boxes", "दोनों जगह वही पासवर्ड डालें")
        else -> null
    }
    fun run(ok: String, work: () -> Unit) {
        busy = true
        App.scope.launch {
            runCatching { withContext(Dispatchers.IO) { work() } }.onSuccess { Share.toast(context, ok) }.onFailure {
                Share.toast(context, when (it) {
                    is Crypto.WrongPassword -> t("Wrong password, or the file is damaged. Nothing was changed.", "गलत पासवर्ड या फ़ाइल खराब है। कुछ नहीं बदला।")
                    is Crypto.NotABackup -> t("This is not an AniKhata backup.", "यह AniKhata का बैकअप नहीं है।")
                    is Backup.NewerVersion -> t("This backup is from a newer version. Update the app first.", "यह बैकअप नए वर्शन का है। पहले ऐप अपडेट करें।")
                    is Backup.FolderGone -> t("That folder cannot be opened now. Choose the folder again.", "वह फ़ोल्डर अभी नहीं खुला। फ़ोल्डर फिर से चुनें।")
                    else -> t("It did not work: ", "नहीं हुआ: ") + it.message
                })
            }
            busy = false
        }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val word = pass
        if (uri != null) run(t("Backup saved", "बैकअप सेव हो गया")) { context.contentResolver.openOutputStream(uri, "wt")!!.use { backup.write(it, word) } }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching {
            val rights = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, rights)
            val old = App.prefs.backupFolder
            App.prefs.backupFolder = uri.toString()
            if (old.isNotEmpty() && old != uri.toString()) runCatching { context.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(old), rights) }
        }.onFailure { Share.toast(context, t("This folder cannot be used. Choose another one.", "यह फ़ोल्डर काम नहीं करेगा। दूसरा चुनें।")) }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from = it; restorePass = "" }
    val keys = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password)
    val hide = if (visible) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation()
    Page(t("Backup and restore", "बैकअप और रीस्टोर"), back) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Section(t("Back up", "बैकअप लें"))
        Hint(t("One locked file with every record, photo and document. Save it to Google Drive or send it to another phone.", "एक लॉक फ़ाइल जिसमें सारा रिकॉर्ड, फ़ोटो और कागज़ होंगे। इसे Google Drive में रखें या दूसरे फ़ोन पर भेजें।"))
        Text(t("1. Folder", "1. फ़ोल्डर"), Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleSmall)
        Line(if (folderName.isEmpty()) t("Choose folder", "फ़ोल्डर चुनें") else folderName, if (folderName.isEmpty()) t("Where backups are saved on this phone or SD card", "फ़ोन या SD कार्ड में बैकअप कहां रखना है") else t("Tap to choose another folder", "दूसरा फ़ोल्डर चुनने के लिए दबाएं"),
            lead = { Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.primary) }) { runCatching { pickFolder.launch(null) }.onFailure { Share.toast(context, t("No files app found", "फ़ाइल ऐप नहीं मिला")) } }
        Hint(t("Android does not allow the Download folder itself. Open or make a folder, then tap \"Use this folder\".", "Android सीधे Download फ़ोल्डर नहीं चुनने देता। कोई फ़ोल्डर खोलें या नया बनाएं, फिर \"Use this folder\" दबाएं।"), Modifier.padding(top = 6.dp))
        Text(t("2. Password", "2. पासवर्ड"), Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth().padding(top = 10.dp), label = { Text(t("Backup password", "बैकअप पासवर्ड")) }, singleLine = true, visualTransformation = hide, keyboardOptions = keys, shape = MaterialTheme.shapes.medium,
            supportingText = { Text(t("At least 8 characters. Without it the file cannot be opened, not even by us.", "कम से कम 8 अक्षर। इसके बिना फ़ाइल कोई नहीं खोल सकता।")) },
            trailingIcon = { IconButton({ visible = !visible }) { Icon(if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, t("Show password", "पासवर्ड दिखाएं")) } })
        OutlinedTextField(again, { again = it }, Modifier.fillMaxWidth(), label = { Text(t("Same password again", "वही पासवर्ड फिर से")) }, singleLine = true, visualTransformation = hide, keyboardOptions = keys, shape = MaterialTheme.shapes.medium,
            isError = again.isNotEmpty() && again != pass, supportingText = { if (again.isNotEmpty() && again != pass) Text(t("The passwords do not match", "पासवर्ड अलग हैं")) })
        val fileName = "AniKhata-${LocalDate.now()}.akb"
        val problem = passProblem ?: if (folder.isEmpty()) t("Choose a folder first", "पहले फ़ोल्डर चुनें") else null
        if (tried && problem != null) Hint(problem, Modifier.padding(bottom = 6.dp), MaterialTheme.colorScheme.error)
        Button({
            tried = true
            if (folder.isNotEmpty() && passProblem == null) {
                val word = pass
                run(t("Backup saved in ", "बैकअप यहां सेव हुआ: ") + folderName) { backup.writeToFolder(android.net.Uri.parse(folder), fileName, word) }
            }
        }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy, shape = MaterialTheme.shapes.medium) { Text(t("Save backup", "बैकअप सेव करें")) }
        OutlinedButton({ tried = true; if (passProblem == null) create.launch(fileName) }, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), enabled = !busy, shape = MaterialTheme.shapes.medium) { Text(t("Save to Google Drive or elsewhere", "Google Drive या कहीं और सेव करें")) }
        Section(t("Restore", "रीस्टोर"))
        Hint(t("Replaces everything now in this app with the backup.", "इस ऐप का सारा डेटा हटकर बैकअप वाला आ जाएगा।"))
        OutlinedButton({ open.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp), enabled = !busy, shape = MaterialTheme.shapes.medium) { Text(t("Choose backup file", "बैकअप फ़ाइल चुनें")) }
    }
    from?.let { uri ->
        AlertDialog({ from = null }, {
            TextButton({ val word = restorePass; from = null; run(t("Your book is restored", "आपका खाता वापस आ गया")) { context.contentResolver.openInputStream(uri)!!.use { backup.restore(it, word) } } }, enabled = restorePass.isNotEmpty()) { Text(t("Replace and restore", "बदलकर रीस्टोर करें")) }
        }, dismissButton = { TextButton({ from = null }) { Text(t("Cancel", "रद्द करें")) } }, title = { Text(t("Restore this backup?", "यह बैकअप रीस्टोर करें?")) }, text = {
            Column {
                Text(t("Everything in the app now will be replaced.", "ऐप में अभी जो है सब बदल जाएगा।"))
                OutlinedTextField(restorePass, { restorePass = it }, Modifier.padding(top = 12.dp), label = { Text(t("Backup password", "बैकअप पासवर्ड")) }, singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), keyboardOptions = keys)
            }
        })
    }
}

@Composable
fun Collectors(back: () -> Unit) {
    val list = load { App.repo.collectors() }
    var editing by remember { mutableStateOf<Collector?>(null) }
    Page(t("Collectors", "वसूली करने वाले"), back, actions = { TextButton({ editing = Collector("", "", "", true) }) { Text(t("Add", "जोड़ें")) } }) {
        Hint(t("Add people who receive money for you. You pick who took each payment, and Reports shows totals for each person.", "जो आपके लिए रकम लेते हैं उन्हें जोड़ें। हर जमा पर चुनें किसने ली, और रिपोर्ट में हर एक का जोड़ देखें।"))
        list?.forEach { c -> Line(c.name, listOf(c.phone, if (c.active) "" else t("Not active", "बंद")).filter { it.isNotEmpty() }.joinToString(" · "), lead = { Avatar(c.name, "") }) { editing = c } }
    }
    editing?.let { c ->
        var name by remember { mutableStateOf(c.name) }
        var phone by remember { mutableStateOf(c.phone) }
        var active by remember { mutableStateOf(c.active) }
        val bad = phone.isNotBlank() && Phone.normalize(phone) == null
        AlertDialog({ editing = null }, { TextButton({ App.repo.saveCollector(c.copy(name = name.trim(), phone = Phone.normalize(phone) ?: "", active = active)); editing = null }, enabled = name.isNotBlank() && !bad) { Text(t("Save", "सेव करें")) } },
            dismissButton = { TextButton({ editing = null }) { Text(t("Cancel", "रद्द करें")) } }, title = { Text(if (c.id.isEmpty()) t("Add collector", "जोड़ें") else t("Edit collector", "बदलें")) }, text = {
                Column {
                    Field(t("Name", "नाम"), name, { name = it })
                    Field(t("Mobile (optional)", "मोबाइल (ज़रूरी नहीं)"), phone, { phone = it }, keyboard = KeyboardType.Phone, error = if (bad) t("Enter a 10 digit mobile number", "10 अंकों का मोबाइल नंबर डालें") else null)
                    if (c.id.isNotEmpty()) Toggle(t("Active", "चालू"), null, active) { active = it }
                }
            })
    }
}

@Composable
fun About(back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf("") }
    var update by remember { mutableStateOf<Update?>(null) }
    var progress by remember { mutableFloatStateOf(-1f) }
    var file by remember { mutableStateOf<File?>(null) }
    fun check() = scope.launch {
        state = t("Checking", "देख रहे हैं")
        runCatching { Updater.check() }.onSuccess { update = it; state = if (it == null) t("You have the latest version.", "आपके पास सबसे नया वर्शन है।") else "" }
            .onFailure { state = t("Could not check. Are you online?", "पता नहीं चला। क्या इंटरनेट चालू है?") }
    }
    LaunchedEffect(Unit) { check() }
    Page(t("Updates and about", "अपडेट और जानकारी"), back) {
        Figure("AniKhata", t("Version ", "वर्शन ") + BuildConfig.VERSION_NAME)
        val u = update
        if (u == null) { Hint(state, Modifier.padding(top = 12.dp)); TextButton({ check() }, contentPadding = PaddingValues(0.dp)) { Text(t("Check again", "फिर देखें")) } }
        else Panel {
            Text(t("Version ${u.version} is ready", "वर्शन ${u.version} आ गया है"), style = MaterialTheme.typography.titleMedium)
            if (u.notes.isNotBlank()) Hint(u.notes.take(1500), Modifier.padding(top = 6.dp))
            if (progress >= 0 && file == null) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().padding(top = 12.dp))
            if (state.isNotEmpty()) Hint(state, Modifier.padding(top = 8.dp), MaterialTheme.colorScheme.error)
            Button({
                val f = file
                if (f != null) Updater.install(context, f) else scope.launch {
                    progress = 0f; state = ""
                    runCatching { Updater.download(context, u) { progress = it } }.onSuccess { file = it; Updater.install(context, it) }.onFailure { progress = -1f; state = t("Download failed. Try again.", "डाउनलोड नहीं हुआ। फिर कोशिश करें।") }
                }
            }, Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp), enabled = progress < 0 || file != null, shape = MaterialTheme.shapes.medium) { Text(if (file != null) t("Install", "इंस्टॉल करें") else t("Download and install", "डाउनलोड करके इंस्टॉल करें")) }
            Hint(t("Your records stay. Taking a backup first is still a good idea.", "आपका रिकॉर्ड रहेगा। फिर भी पहले बैकअप लेना अच्छा है।"), Modifier.padding(top = 8.dp))
        }
        Section(t("Privacy", "प्राइवेसी"))
        Hint(t("Your book is stored only on this phone. The app uses the internet for one thing: checking for updates. It has no ads and no tracking.", "आपका खाता सिर्फ़ इस फ़ोन में है। ऐप इंटरनेट सिर्फ़ अपडेट देखने के लिए इस्तेमाल करता है। न विज्ञापन, न ट्रैकिंग।"))
    }
}
