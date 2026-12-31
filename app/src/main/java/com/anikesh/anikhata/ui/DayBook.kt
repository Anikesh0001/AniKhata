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
fun DayBook(go: (String) -> Unit, bar: @Composable () -> Unit) {
    var picked by rememberSaveable { mutableStateOf("") } // empty means today, whichever day that is
    var choosing by rememberSaveable { mutableStateOf(false) }
    var q by rememberSaveable { mutableStateOf("") }
    val today = LocalDate.now()
    val day = if (picked.isEmpty()) today else LocalDate.parse(picked)
    val book = load(today) { App.repo.book(today) }
    fun show(d: LocalDate) { picked = if (d >= today) "" else d.toString() }

    Page(App.prefs.displayName, bottom = bar, actions = {
        IconButton({ App.prefs.hideAmounts = !App.prefs.hideAmounts }) {
            Icon(if (App.prefs.hideAmounts) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, t("Hide or show amounts", "रकम छिपाएं या दिखाएं"))
        }
    }) {
        val b = book ?: return@Page
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ show(day.minusDays(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, t("Day before", "पिछला दिन")) }
            TextButton({ choosing = true }, Modifier.weight(1f)) {
                Icon(Icons.Filled.CalendarMonth, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(if (day == today) t("Today, ", "आज, ") + day.show() else day.show(), style = MaterialTheme.typography.titleMedium)
            }
            IconButton({ show(day.plusDays(1)) }, enabled = day < today) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, t("Day after", "अगला दिन")) }
        }
        val got = b.receipts.filter { it.date == day }
        val given = b.loans.filter { it.start == day }
        // The two facing columns of a day book, received and given, with the red margin between.
        val rule = LocalInks.current.rule
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).drawBehind {
                for (dx in listOf(-2.dp, 2.dp)) drawLine(rule, Offset(size.width / 2 + dx.toPx(), 0f), Offset(size.width / 2 + dx.toPx(), size.height), 1.dp.toPx())
            }) {
                Figure(t("Received", "जमा"), got.filter { !it.voided }.sumOf { it.amount }.shown(), Modifier.weight(1f).padding(16.dp), LocalInks.current.received)
                Figure(t("Given", "दिया"), given.sumOf { it.principal }.shown(), Modifier.weight(1f).padding(start = 20.dp, top = 16.dp, bottom = 16.dp, end = 12.dp))
            }
        }
        Field(t("Search customer", "ग्राहक खोजें"), q, { q = it }, trailing = {
            if (q.isEmpty()) Icon(Icons.Filled.Search, null) else IconButton({ q = "" }) { Icon(Icons.Filled.Close, t("Clear search", "खोज हटाएं")) }
        })
        if (q.isNotBlank()) {
            val found = b.customers.filter { it.matches(q) }
            if (found.isEmpty()) Hint(t("Nobody matches this search.", "इस खोज से कोई नहीं मिला।"), Modifier.padding(top = 12.dp))
            found.take(30).forEach { c -> CustomerLine(b, c) { go("customer/${c.id}") } }
            if (found.size > 30) Hint(t("${found.size - 30} more. Type a little more of the name.", "${found.size - 30} और हैं। नाम थोड़ा और लिखें।"), Modifier.padding(top = 12.dp))
            return@Page
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ go("pick-customer") }, Modifier.weight(1f).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text(t("Give loan", "लोन दें")) }
            BigIconButton(Icons.Filled.PersonAdd, t("New customer", "नया ग्राहक"), Modifier.weight(1f)) { go("customer-new") }
        }
        val waiting = b.loans.filter { !it.closed && b.state(it).dueNow > 0 }.distinctBy { it.customerId }.size
        BigIconButton(Icons.Filled.NotificationsActive, t("Reminders", "याद दिलाएं") + if (waiting > 0) " ($waiting)" else "", Modifier.fillMaxWidth().padding(top = 8.dp)) { go("reminders") }

        if (day == today) {
            val active = b.loans.filter { !it.closed }
            val due = active.filter { b.state(it).dueNow > 0 }.sortedByDescending { b.state(it).daysLate }
            Row(Modifier.padding(top = 20.dp)) {
                Figure(t("Still to receive", "लेना बाकी"), active.sumOf { b.state(it).toClose }.shown(), Modifier.weight(1f))
                Figure(t("Overdue", "देर से बाकी"), active.sumOf { b.state(it).overdue }.shown(), Modifier.weight(1f).padding(start = 12.dp), LocalInks.current.late)
            }
            val (target, collected) = LoanEngine.dayTarget(b.loans, b.receiptsByLoan, today)
            if (target > 0) {
                Hint(t("Collected ${collected.shown()} of ${target.shown()} due today", "आज के ${target.shown()} में से ${collected.shown()} जमा"), Modifier.padding(top = 14.dp))
                LinearProgressIndicator({ collected.toFloat() / target }, Modifier.fillMaxWidth().padding(top = 6.dp), color = LocalInks.current.received, drawStopIndicator = {})
            }
            Section(t("Collect today", "आज लेना है") + if (due.isEmpty()) "" else " (${due.size})")
            if (due.isEmpty()) Hint(if (b.loans.isEmpty()) t("Nothing here yet. Give your first loan, or add an old one with its real date.", "अभी कुछ नहीं है। पहला लोन दें, या पुराना लोन उसकी असली तारीख के साथ जोड़ें।") else t("Nobody has a payment due today.", "आज किसी का भुगतान बाकी नहीं है।"))
            due.forEach { l ->
                val s = b.state(l)
                val c = b.customerById[l.customerId]
                Line(c?.name ?: "?", if (s.daysLate > 0) lateText(s.daysLate) + " · ${l.code}" else "${l.type.label} · ${l.code}", s.dueNow.shown(), subColor = if (s.daysLate > 0) LocalInks.current.late else androidx.compose.ui.graphics.Color.Unspecified,
                    lead = { Avatar(c?.name ?: "?", c?.photoId ?: "") }) { go("collect/${l.id}") }
            }
            val last = App.prefs.lastBackup
            if (b.loans.isNotEmpty() && System.currentTimeMillis() - last > 7 * 86_400_000L) Panel {
                Text(if (last == 0L) t("Your book has no backup", "आपके खाते का बैकअप नहीं है") else t("Last backup was over a week ago", "पिछला बैकअप एक हफ़्ते से पुराना है"), style = MaterialTheme.typography.titleMedium)
                Hint(t("If this phone is lost, the records go with it.", "फ़ोन खो गया तो सारा रिकॉर्ड भी चला जाएगा।"))
                TextButton({ go("backup") }, contentPadding = PaddingValues(0.dp)) { Text(t("Back up now", "अभी बैकअप लें")) }
            }
        }
        if (given.isNotEmpty()) {
            Section(t("Given", "दिया"))
            given.forEach { l -> Line(b.customerById[l.customerId]?.name ?: "?", "${l.type.label} · ${l.code}", l.principal.shown()) { go("loan/${l.id}") } }
        }
        if (got.isNotEmpty()) {
            Section(t("Received", "जमा"))
            got.forEach { ReceiptLine(it, b.customerById[it.customerId]?.name, go) }
        }
        if (day != today && given.isEmpty() && got.isEmpty()) Hint(t("No entries on this day. To add one, open the loan and choose this date.", "इस दिन कोई एंट्री नहीं है। जोड़ने के लिए लोन खोलें और यह तारीख चुनें।"), Modifier.padding(top = 20.dp))
    }
    if (choosing) PickDate(day, max = today, onDismiss = { choosing = false }) { show(it); choosing = false }
}

fun lateText(days: Int) = if (days == 1) t("1 day late", "1 दिन देर") else t("$days days late", "$days दिन देर")

@Composable
fun ReceiptLine(r: Receipt, name: String?, go: (String) -> Unit) = Line(
    name ?: r.date.show(), listOf(r.kind.label, r.mode.label, r.collector, if (r.voided) t("Cancelled", "रद्द") else "").filter { it.isNotBlank() }.joinToString(" · "),
    r.amount.shown(), r.code, if (r.voided) MaterialTheme.colorScheme.onSurfaceVariant else LocalInks.current.received, struck = r.voided,
) { go("receipt/${r.id}") }

@Composable
fun Reminders(go: (String) -> Unit, back: () -> Unit) {
    val book = load { App.repo.book() }
    val context = LocalContext.current
    Page(t("Reminders", "याद दिलाएं"), back) {
        val b = book ?: return@Page
        val people = b.loans.filter { !it.closed && b.state(it).dueNow > 0 }.groupBy { it.customerId }.toList()
            .sortedByDescending { (_, l) -> l.maxOf { b.state(it).daysLate } }
        Hint(t("The message opens ready to send. You press send.", "मैसेज तैयार खुलेगा। भेजना आपको है।"))
        MessageLanguage(Modifier.padding(top = 4.dp))
        if (people.isEmpty()) Hint(t("Everyone is up to date. People appear here when a payment is due today or late.", "किसी का भुगतान बाकी नहीं है। जिसका भुगतान आज का या देर से है, वह यहां दिखेगा।"), Modifier.padding(top = 20.dp))
        people.forEach { (id, loans) ->
            val c = b.customerById[id] ?: return@forEach
            val due = loans.sumOf { b.state(it).dueNow }
            val late = loans.maxOf { b.state(it).daysLate }
            val sent = loans.maxOf { it.remindedAt }
            val sentToday = sent > 0 && java.time.Instant.ofEpochMilli(sent).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == b.today
            Panel {
                Row(Modifier.clickable { go("customer/$id") }, verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.name, c.photoId); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Hint(if (late > 0) lateText(late) else t("Due today", "आज देना है"), color = if (late > 0) LocalInks.current.late else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(due.shown(), style = MaterialTheme.typography.titleMedium)
                }
                if (c.phone.isEmpty()) Hint(t("No mobile number saved.", "मोबाइल नंबर नहीं है।"), Modifier.padding(top = 8.dp))
                else MessageButtons(c.phone, { Messages.reminder(c, due, late, loans.any { it.hasInstalments }) }, Modifier.padding(top = 12.dp)) { App.repo.markReminded(loans.map { it.id }) }
                if (sentToday) Hint(t("Reminded today", "आज याद दिलाया"), Modifier.padding(top = 6.dp), LocalInks.current.received)
            }
        }
    }
}

@Composable
fun MessageButtons(phone: String, text: () -> String, modifier: Modifier = Modifier, onSent: () -> Unit = {}) {
    val context = LocalContext.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BigIconButton(Icons.AutoMirrored.Filled.Chat, "WhatsApp", Modifier.weight(1f)) { if (Share.whatsApp(context, phone, text())) onSent() }
        BigIconButton(Icons.Filled.Sms, "SMS", Modifier.weight(1f)) { if (Share.sms(context, phone, text())) onSent() }
    }
}
