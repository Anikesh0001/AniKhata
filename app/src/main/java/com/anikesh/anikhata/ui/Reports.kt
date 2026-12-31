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

private enum class Span { MONTH, LAST_MONTH, YEAR, ALL, CUSTOM }
private val Span.label get() = when (this) {
    Span.MONTH -> t("This month", "इस महीने"); Span.LAST_MONTH -> t("Last month", "पिछले महीने")
    Span.YEAR -> t("This year", "इस साल"); Span.ALL -> t("All time", "शुरू से"); Span.CUSTOM -> t("Choose dates", "तारीख चुनें")
}
private fun Span.range(from: String, to: String): Pair<LocalDate?, LocalDate> {
    val now = LocalDate.now()
    return when (this) {
        Span.MONTH -> now.withDayOfMonth(1) to now
        Span.LAST_MONTH -> now.minusMonths(1).withDayOfMonth(1) to now.withDayOfMonth(1).minusDays(1)
        Span.YEAR -> now.withDayOfYear(1) to now
        Span.ALL -> null to now
        Span.CUSTOM -> LocalDate.parse(from) to LocalDate.parse(to)
    }
}

@Composable
private fun SpanPicker(span: Span, from: String, to: String, onSpan: (Span) -> Unit, onFrom: (String) -> Unit, onTo: (String) -> Unit) {
    Choices(Span.entries, span, { it.label }, onSelect = onSpan)
    if (span == Span.CUSTOM) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DateField(t("From", "कब से"), from, onFrom, Modifier.weight(1f), max = LocalDate.parse(to))
        DateField(t("To", "कब तक"), to, onTo, Modifier.weight(1f), min = LocalDate.parse(from))
    }
}

@Composable
fun Reports(go: (String) -> Unit, bar: @Composable () -> Unit) {
    var span by rememberSaveable { mutableStateOf(Span.MONTH) }
    var from by rememberSaveable { mutableStateOf(LocalDate.now().withDayOfMonth(1).toString()) }
    var to by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var showInterest by rememberSaveable { mutableStateOf(false) }
    var allCustomers by rememberSaveable { mutableStateOf(false) }
    val book = load { App.repo.book() }
    Page(t("Reports", "रिपोर्ट"), bottom = bar, actions = { IconButton({ go("export-all") }) { Icon(Icons.Filled.Download, t("Export", "एक्सपोर्ट")) } }) {
        SpanPicker(span, from, to, { span = it }, { from = it }, { to = it })
        val b = book ?: return@Page
        val (a, z) = span.range(from, to)
        fun inside(d: LocalDate) = (a == null || d >= a) && d <= z
        val loanById = b.loans.associateBy { it.id }
        val got = b.receipts.filter { !it.voided && inside(it.date) }
        val given = b.loans.filter { inside(it.start) }
        val earned = got.sumOf { r -> loanById[r.loanId]?.let { LoanEngine.earned(it, r) } ?: 0 } + given.sumOf { it.fee }
        val discounts = b.loans.filter { it.closedOn?.let(::inside) == true }.sumOf { it.discount }

        Row(Modifier.padding(top = 18.dp)) {
            Figure(t("Received", "जमा"), got.sumOf { it.amount }.shown(), Modifier.weight(1f), LocalInks.current.received)
            Figure(t("Given", "दिया") + if (given.isEmpty()) "" else if (given.size == 1) t(" (1 loan)", " (1 लोन)") else t(" (${given.size} loans)", " (${given.size} लोन)"), given.sumOf { it.principal }.shown(), Modifier.weight(1f).padding(start = 12.dp))
        }
        Row(Modifier.padding(top = 14.dp)) {
            Figure(t("Earned", "कमाई"), (earned - discounts).shown(), Modifier.weight(1f))
            Figure(t("Payments", "भुगतान"), "${got.size}", Modifier.weight(1f).padding(start = 12.dp))
        }
        Hint(t("Earned is the interest part of what was received, plus penalties and fees, less discounts.", "कमाई यानी जमा रकम में ब्याज का हिस्सा, जुर्माना और फ़ीस, छूट घटाकर।"), Modifier.padding(top = 8.dp))
        if (got.isNotEmpty()) {
            val interest = got.map { r -> r.date to (loanById[r.loanId]?.let { LoanEngine.earned(it, r) } ?: 0) }.filter { it.second > 0 }
            Section(t("Over time", "समय के साथ"), t("All payments", "सभी जमा")) { go("payments") }
            Choices(listOf(false, true), showInterest, { if (it) t("Interest", "ब्याज") else t("Received", "जमा") }) { showInterest = it }
            val points = if (showInterest) interest else got.map { it.date to it.amount }
            if (points.isEmpty()) Hint(t("No interest received in this period.", "इस अवधि में ब्याज नहीं आया।")) else Trend(points, a ?: got.minOf { it.date }, z)
            Fact(t("Average payment", "औसत जमा"), (got.sumOf { it.amount } / got.size / 100 * 100).shown())
            Section(t("How it was paid", "कैसे जमा हुआ"))
            PayMode.entries.forEach { m -> got.filter { it.mode == m }.sumOf { it.amount }.let { if (it > 0) Fact(m.label, it.shown()) } }
            Section(t("What it was for", "किस मद में"))
            ReceiptKind.entries.forEach { k -> got.filter { it.kind == k }.sumOf { it.amount }.let { if (it > 0) Fact(k.label, it.shown()) } }
            fun interestIn(r: List<Receipt>) = r.sumOf { x -> loanById[x.loanId]?.let { LoanEngine.earned(it, x) } ?: 0 }
            val by = got.groupBy { it.collector }
            if (by.size > 1) {
                Section(t("Who received it", "किसने लिया"))
                by.toList().sortedByDescending { (_, r) -> r.sumOf { it.amount } }.forEach { (n, r) ->
                    Line(n.ifBlank { App.prefs.ownerName }, t("${r.size} payments · interest ${interestIn(r).shown()}", "${r.size} जमा · ब्याज ${interestIn(r).shown()}"), r.sumOf { it.amount }.shown())
                }
            }
            val people = got.groupBy { it.customerId }.toList().sortedByDescending { (_, r) -> r.sumOf { it.amount } }
            Section(t("By customer", "ग्राहक के हिसाब से") + " (${people.size})")
            (if (allCustomers) people else people.take(10)).forEach { (id, r) ->
                val c = b.customerById[id]
                Line(c?.name ?: t("Deleted customer", "हटाया गया ग्राहक"), t("Interest ${interestIn(r).shown()} · left ${b.owes(id).shown()}", "ब्याज ${interestIn(r).shown()} · बाकी ${b.owes(id).shown()}"),
                    r.sumOf { it.amount }.shown(), amountColor = LocalInks.current.received, lead = { Avatar(c?.name ?: "?", c?.photoId ?: "") }, onClick = if (c == null) null else ({ go("customer/$id") }))
            }
            if (!allCustomers && people.size > 10) TextButton({ allCustomers = true }) { Text(t("Show all", "सभी दिखाएं")) }
        }
        Section(t("As of today", "आज की स्थिति"))
        val active = b.loans.filter { !it.closed }
        Fact(t("Active loans", "चालू लोन"), "${active.size}")
        Fact(t("Closed loans", "बंद लोन"), "${b.loans.size - active.size}")
        LoanEngine.recoveryPercent(b.loans, b.receiptsByLoan, b.today)?.let { Fact(t("Paid, of all that fell due", "जितना देना था, उसमें से जमा"), "$it%") }
        Fact(t("Your money still out", "आपका पैसा बाहर"), active.sumOf { b.state(it).principalLeft }.shown())
        Fact(t("Total to receive", "कुल लेना है"), active.sumOf { b.state(it).toClose }.shown())
        val late = active.filter { b.state(it).overdue > 0 }.groupBy { it.customerId }.mapValues { (_, l) -> l.sumOf { b.state(it).overdue } to l.maxOf { b.state(it).daysLate } }.toList().sortedByDescending { it.second.first }
        if (late.isNotEmpty()) {
            Section(t("Overdue customers", "देर वाले ग्राहक") + " (${late.size})")
            late.forEach { (id, v) -> b.customerById[id]?.let { c -> Line(c.name, lateText(v.second), v.first.shown(), subColor = LocalInks.current.late, lead = { Avatar(c.name, c.photoId) }) { go("customer/$id") } } }
        }
    }
}

/** Bars of money by date: by day up to a month, by month beyond that. */
@Composable
private fun Trend(got: List<Pair<LocalDate, Long>>, from: LocalDate, to: LocalDate) {
    val days = ChronoUnit.DAYS.between(from, to) + 1
    val byDay = days <= 31
    val buckets: List<Pair<String, Long>> = if (byDay) {
        val sums = got.groupBy { it.first }
        (0 until days).map { from.plusDays(it) }.map { d -> d.show().substringBeforeLast(' ') to sums[d].orEmpty().sumOf { it.second } }
    } else {
        val sums = got.groupBy { it.first.withDayOfMonth(1) }
        generateSequence(from.withDayOfMonth(1)) { it.plusMonths(1) }.takeWhile { it <= to }.toList().takeLast(24).map { m -> m.show().substringAfter(' ') to sums[m].orEmpty().sumOf { it.second } }
    }
    val max = buckets.maxOf { it.second }.coerceAtLeast(1)
    val best = buckets.maxBy { it.second }
    val color = LocalInks.current.received
    val base = MaterialTheme.colorScheme.outlineVariant
    val paidIn = buckets.filter { it.second > 0 }
    Hint(t("Highest: ${best.second.shown()}, ${best.first}", "सबसे ज़्यादा: ${best.second.shown()}, ${best.first}"), Modifier.padding(top = 8.dp))
    // Days with nothing at all are left out: "lowest: zero" would say little.
    if (paidIn.size > 1) paidIn.minBy { it.second }.let { Hint(t("Lowest: ${it.second.shown()}, ${it.first}", "सबसे कम: ${it.second.shown()}, ${it.first}")) }
    Canvas(Modifier.fillMaxWidth().height(120.dp).padding(top = 8.dp)) {
        val step = size.width / buckets.size
        val w = (step * 0.7f).coerceAtMost(28.dp.toPx())
        buckets.forEachIndexed { i, (_, v) ->
            val h = size.height * v / max
            if (v > 0) drawRoundRect(color, Offset(i * step + (step - w) / 2, size.height - h), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx().coerceAtMost(w / 2)))
        }
        drawLine(base, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) { Hint(buckets.first().first); if (buckets.size > 1) Hint(buckets.last().first) }
}

@Composable
fun ExportScreen(customerId: String, back: () -> Unit) {
    val context = LocalContext.current
    var span by rememberSaveable { mutableStateOf(Span.ALL) }
    var from by rememberSaveable { mutableStateOf(LocalDate.now().withDayOfMonth(1).toString()) }
    var to by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var pdf by rememberSaveable { mutableStateOf(true) }
    var details by rememberSaveable { mutableStateOf(false) }
    var aadhaar by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var saving by rememberSaveable { mutableStateOf("") }
    val customer = load(customerId) { if (customerId.isEmpty()) null else App.repo.customer(customerId) }
    val one = customerId.isNotEmpty()

    fun make(then: (File) -> Unit) {
        busy = true
        App.scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                val book = App.repo.book()
                val (a, z) = span.range(from, to)
                val c = if (one) App.repo.customer(customerId)!! else null
                val f = Share.newFile(context, "Statement-${c?.name ?: "All-customers"}-$z.${if (pdf) "pdf" else "csv"}")
                val loans = book.loansByCustomer[customerId].orEmpty()
                if (pdf) PdfPages().also { if (c != null) Documents.customer(it, c, loans, loans.flatMap(book::receiptsOf), a, z, aadhaar) else Documents.everyone(it, book, a, z, details) }.save(f)
                else f.writeText(if (c != null) CsvFiles.customer(c, loans, loans.flatMap(book::receiptsOf), a, z) else CsvFiles.everyone(book, a, z))
                f
            } }.onSuccess(then).onFailure { Share.toast(context, t("Could not make the file: ", "फ़ाइल नहीं बनी: ") + it.message) }
            busy = false
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (uri != null && saving.isNotEmpty()) App.scope.launch {
            runCatching { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { o -> File(saving).inputStream().use { it.copyTo(o) } } } }
                .onSuccess { Share.toast(context, t("Saved", "सेव हो गया")) }.onFailure { Share.toast(context, t("Could not save the file", "फ़ाइल सेव नहीं हुई")) }
        }
    }
    val mime = if (pdf) "application/pdf" else "text/csv"
    Page(if (one) t("Statement", "स्टेटमेंट") else t("Export", "एक्सपोर्ट"), back, bottom = {
        BottomAction(if (busy) t("Preparing", "तैयार हो रहा है") else t("Share", "भेजें"), !busy) { make { Share.files(context, listOf(it), mime) } }
    }) {
        Hint(if (one) customer?.name ?: "" else t("Every customer in one file", "सभी ग्राहक एक फ़ाइल में"))
        Section(t("Period", "अवधि"))
        SpanPicker(span, from, to, { span = it }, { from = it }, { to = it })
        Section(t("File type", "फ़ाइल का प्रकार"))
        Choices(listOf(true, false), pdf, { if (it) "PDF" else "Excel (CSV)" }) { pdf = it }
        if (pdf && !one) Toggle(t("Include every entry", "हर एंट्री शामिल करें"), t("Off: one line for each customer", "बंद: हर ग्राहक की एक लाइन"), details) { details = it }
        if (pdf && !customer?.aadhaarLast4.isNullOrEmpty()) Toggle(t("Print Aadhaar", "आधार छापें"), t("Last 4 digits only: ", "सिर्फ़ आखिरी 4 अंक: ") + Aadhaar.masked(customer!!.aadhaarLast4), aadhaar) { aadhaar = it }
        Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigIconButton(Icons.Filled.Save, t("Save to phone", "फ़ोन में सेव करें"), Modifier.weight(1f)) { make { f ->
                saving = f.path
                runCatching { save.launch(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).addCategory(android.content.Intent.CATEGORY_OPENABLE).setType(mime).putExtra(android.content.Intent.EXTRA_TITLE, f.name)) }
            } }
            if (pdf) BigIconButton(Icons.Filled.Print, t("Print", "प्रिंट"), Modifier.weight(1f)) { make { Share.print(context, it) } }
        }
        if (!one) TextButton({
            busy = true
            App.scope.launch {
                runCatching { withContext(Dispatchers.IO) {
                    val b = App.repo.book()
                    listOf("Customers" to CsvFiles.customers(b), "Loans" to CsvFiles.loans(b), "Payments" to CsvFiles.receipts(b)).map { (n, s) -> Share.newFile(context, "$n-${LocalDate.now()}.csv").apply { writeText(s) } }
                } }.onSuccess { Share.files(context, it, "text/csv") }.onFailure { Share.toast(context, t("Could not make the files", "फ़ाइलें नहीं बनीं")) }
                busy = false
            }
        }, Modifier.padding(top = 12.dp)) { Text(t("Share full lists: customers, loans, payments (3 CSV files)", "पूरी सूची भेजें: ग्राहक, लोन, जमा (3 CSV फ़ाइलें)")) }
    }
}

/** Every payment, newest first, whoever it came from. */
@Composable
fun AllPayments(go: (String) -> Unit, back: () -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    val book = load { App.repo.book() }
    Page(t("All payments", "सभी जमा"), back, scroll = false) {
        val b = book ?: return@Page
        val shown = b.receipts.filter { r -> q.isBlank() || b.customerById[r.customerId]?.name.orEmpty().contains(q.trim(), true) || r.code.contains(q.trim(), true) || Money.parse(q) == r.amount }
        Field(t("Search name, receipt or amount", "नाम, रसीद या रकम खोजें"), q, { q = it }, Modifier.padding(horizontal = 16.dp), trailing = { Icon(Icons.Filled.Search, null) })
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp)) {
            if (shown.isEmpty()) item { Hint(if (b.receipts.isEmpty()) t("Nothing received yet.", "अभी कुछ जमा नहीं हुआ।") else t("No payment matches this search.", "इस खोज से कोई जमा नहीं मिली।"), Modifier.padding(top = 20.dp)) }
            items(shown, { it.id }) { r ->
                Line(b.customerById[r.customerId]?.name ?: t("Deleted customer", "हटाया गया ग्राहक"), listOf(r.date.show(), r.kind.label, r.mode.label, if (r.voided) t("Cancelled", "रद्द") else "").filter { it.isNotEmpty() }.joinToString(" · "),
                    r.amount.shown(), r.code, if (r.voided) MaterialTheme.colorScheme.onSurfaceVariant else LocalInks.current.received, struck = r.voided) { go("receipt/${r.id}") }
            }
        }
    }
}
