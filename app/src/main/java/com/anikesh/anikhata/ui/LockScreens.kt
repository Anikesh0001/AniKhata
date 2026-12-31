package com.anikesh.anikhata.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.anikesh.anikhata.App
import com.anikesh.anikhata.core.Phone
import com.anikesh.anikhata.data.Crypto
import com.anikesh.anikhata.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Welcome() {
    var name by rememberSaveable { mutableStateOf("") }
    var business by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    val badPhone = phone.isNotEmpty() && Phone.normalize(phone) == null
    Page("AniKhata", bottom = {
        BottomAction(t("Start my book", "खाता शुरू करें"), name.isNotBlank() && !badPhone) {
            App.prefs.business = business.trim(); App.prefs.phone = Phone.normalize(phone) ?: ""
            App.prefs.ownerName = name.trim()
        }
    }) {
        Choices(listOf(false, true), App.prefs.hindi, { if (it) "हिन्दी" else "English" }) { App.prefs.hindi = it }
        Text(t("Your lending book, on your phone only", "आपका उधार खाता, सिर्फ़ आपके फ़ोन में"), Modifier.padding(top = 20.dp), style = MaterialTheme.typography.headlineMedium)
        Hint(t("No account, no ads. Nothing leaves this phone unless you share it.", "न अकाउंट, न विज्ञापन। आपके शेयर किए बिना कुछ भी फ़ोन से बाहर नहीं जाता।"), Modifier.padding(top = 8.dp, bottom = 12.dp))
        Field(t("Your name", "आपका नाम"), name, { name = it })
        Field(t("Business name (optional)", "व्यापार का नाम (ज़रूरी नहीं)"), business, { business = it }, hint = t("Shown on receipts and reminders", "रसीद और याद दिलाने वाले मैसेज पर दिखेगा"))
        Field(t("Your mobile (optional)", "आपका मोबाइल (ज़रूरी नहीं)"), phone, { phone = it }, keyboard = KeyboardType.Phone, error = if (badPhone) t("Enter a 10 digit mobile number", "10 अंकों का मोबाइल नंबर डालें") else null)
        Hint(t("Moving from another phone? Start the book, then use Settings, Backup, Restore.", "दूसरे फ़ोन से आ रहे हैं? खाता शुरू करें, फिर सेटिंग, बैकअप, रीस्टोर चुनें।"), Modifier.padding(top = 16.dp))
    }
}

@Composable
fun PinPad(title: String, message: String?, enabled: Boolean = true, onFingerprint: (() -> Unit)? = null, onPin: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    fun press(d: String) {
        if (!enabled || pin.length >= 4) return
        pin += d
        if (pin.length == 4) { val done = pin; pin = ""; onPin(done) }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Row(Modifier.padding(vertical = 24.dp).semantics { contentDescription = "${pin.length}/4" }, Arrangement.spacedBy(16.dp)) {
            repeat(4) { Box(Modifier.size(16.dp).background(if (it < pin.length) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)) }
        }
        Box(Modifier.heightIn(min = 44.dp)) { if (message != null) Hint(message, color = LocalInks.current.late) }
        listOf("123", "456", "789").forEach { row -> Row { row.forEach { d -> Key { TextButton({ press("$d") }, Modifier.size(80.dp), enabled) { Text("$d", style = MaterialTheme.typography.headlineMedium) } } } } }
        Row {
            Key { if (onFingerprint != null) IconButton(onFingerprint, Modifier.size(80.dp)) { Icon(Icons.Filled.Fingerprint, t("Use fingerprint", "फ़िंगरप्रिंट से खोलें"), Modifier.size(32.dp)) } }
            Key { TextButton({ press("0") }, Modifier.size(80.dp), enabled) { Text("0", style = MaterialTheme.typography.headlineMedium) } }
            Key { IconButton({ pin = pin.dropLast(1) }, Modifier.size(80.dp)) { Icon(Icons.AutoMirrored.Filled.Backspace, t("Delete", "मिटाएं")) } }
        }
    }
}

@Composable private fun Key(content: @Composable () -> Unit) = Box(Modifier.size(88.dp, 84.dp), Alignment.Center) { content() }

@Composable
fun LockScreen(activity: MainActivity?) {
    val scope = rememberCoroutineScope()
    var wrong by remember { mutableStateOf(false) }
    var wait by remember { mutableLongStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    val finger = App.prefs.biometric && activity?.canUseFingerprint == true
    val open = { App.prefs.pinFails = 0; Lock.leftAt = 0; Lock.locked = false }
    BackHandler { activity?.moveTaskToBack(true) }
    LaunchedEffect(Unit) { if (finger) activity?.askFingerprint(open) }
    LaunchedEffect(App.prefs.pinWaitUntil) {
        while (true) { wait = (App.prefs.pinWaitUntil - System.currentTimeMillis()) / 1000; if (wait <= 0) break; delay(500) }
    }
    PinPad(
        t("Enter your PIN", "अपना पिन डालें"),
        when {
            wait > 0 -> t("Too many wrong tries. Wait $wait seconds.", "कई बार गलत पिन। $wait सेकंड रुकें।")
            wrong -> t("Wrong PIN. Try again.", "गलत पिन। फिर से डालें।")
            else -> null
        },
        enabled = wait <= 0 && !busy, onFingerprint = if (finger) ({ activity?.askFingerprint(open) }) else null,
    ) { pin ->
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.Default) { Crypto.checkPin(pin, App.prefs.pinHash) }
            busy = false
            if (ok) open() else {
                wrong = true
                App.prefs.pinFails += 1
                // 30 seconds after five misses, doubling each time after that, up to an hour.
                val over = App.prefs.pinFails - 5
                if (over >= 0) App.prefs.pinWaitUntil = System.currentTimeMillis() + (30_000L shl over.coerceAtMost(7).toInt()).coerceAtMost(3_600_000L)
            }
        }
    }
}
