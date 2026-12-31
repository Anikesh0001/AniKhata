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
import com.anikesh.anikhata.inLanguage
import com.anikesh.anikhata.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Composable
fun LoanForm(id: String, customerId: String, back: () -> Unit, done: (String) -> Unit) {
    val context = LocalContext.current
    var ready by rememberSaveable { mutableStateOf(id.isEmpty()) }
    var type by rememberSaveable { mutableStateOf(LoanType.DAILY) }
    var principal by rememberSaveable { mutableStateOf("") }
    var start by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var count by rememberSaveable { mutableStateOf("") }
    var instalment by rememberSaveable { mutableStateOf("") }
    var total by rememberSaveable { mutableStateOf("") }
    var rate by rememberSaveable { mutableStateOf("") }
    var dueDate by rememberSaveable { mutableStateOf("") }
    var fee by rememberSaveable { mutableStateOf("") }
    var penalty by rememberSaveable { mutableStateOf("") }
    var fromStart by rememberSaveable { mutableStateOf(true) }
    var skip by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf("") }
    var more by rememberSaveable { mutableStateOf(false) }
    var tried by rememberSaveable { mutableStateOf(false) }

    val old = load(id) { if (id.isEmpty()) null else App.repo.loan(id) }
    val live = load(id) { if (id.isEmpty()) emptyList() else App.repo.receiptsOfLoan(id).filter { !it.voided } }
    val customer = load(customerId, old?.customerId) { App.repo.customer(old?.customerId ?: customerId) }
    fun amt(v: Long) = if (v == 0L) "" else Money.plain(v)
    LaunchedEffect(old) {
        if (!ready && old != null) {
            type = old.type; principal = amt(old.principal); start = old.start.toString(); count = if (old.count == 0) "" else "${old.count}"
            instalment = amt(old.instalment); total = amt(old.total); rate = if (old.rate == 0.0) "" else "${old.rate}".removeSuffix(".0"); dueDate = old.dueDate?.toString() ?: ""
            fee = amt(old.fee); penalty = amt(old.penalty); skip = old.skipSundays; fromStart = old.fromStart; notes = old.notes; more = old.fee > 0 || old.penalty > 0 || old.notes.isNotEmpty(); ready = true
        }
    }

    val receipts = live.orEmpty()
    val inst = type != LoanType.INTEREST_ONLY
    val p = Money.parse(principal) ?: 0
    val terms = if (inst) LoanEngine.resolveTerms(count.toIntOrNull() ?: 0, Money.parse(instalment), Money.parse(total)) else null
    val r = if (rate.isBlank()) 0.0 else rate.toDoubleOrNull() ?: -1.0
    val startDate = LocalDate.parse(start)
    val paid = receipts.filter { it.kind == ReceiptKind.INSTALMENT || it.kind == ReceiptKind.PRINCIPAL }.sumOf { it.amount }
    val first = receipts.minOfOrNull { it.date }
    val problem: String? = when {
        p <= 0 -> t("Enter the amount given", "दी गई रकम डालें")
        first != null && startDate > first -> t("A payment was received on ${first.show()}. The loan cannot start after it.", "${first.show()} को रकम जमा हुई थी। लोन उसके बाद शुरू नहीं हो सकता।")
        inst && (count.toIntOrNull() ?: 0) !in 1..3650 -> t("Enter how many instalments", "कितनी किस्तें हैं, डालें")
        inst && terms == null -> if (instalment.isBlank() && total.isBlank()) t("Enter the instalment or the total to pay", "किस्त या कुल रकम डालें") else t("The instalments do not add up to the total. Leave one of them empty.", "किस्तें कुल रकम से मेल नहीं खातीं। दोनों में से एक खाली छोड़ें।")
        inst && terms!!.total < p -> t("The total to pay is less than the amount given", "कुल रकम दी गई रकम से कम है")
        inst && terms!!.total < paid -> t("${paid.rs()} is already received, more than this total", "${paid.rs()} पहले ही जमा है, जो इस कुल से ज़्यादा है")
        !inst && r !in 0.0..100.0 -> t("Enter the interest per month, 0 to 100", "महीने का ब्याज 0 से 100 तक डालें")
        !inst && p < paid -> t("${paid.rs()} is already received, more than this amount", "${paid.rs()} पहले ही जमा है, जो इस रकम से ज़्यादा है")
        !inst && dueDate.isNotEmpty() && LocalDate.parse(dueDate) <= startDate -> t("The return date must be after the loan date", "लौटाने की तारीख लोन की तारीख के बाद होनी चाहिए")
        else -> null
    }
    Page(if (id.isEmpty()) t("Give loan", "लोन दें") else t("Edit loan", "लोन बदलें"), back, bottom = {
        BottomAction(t("Save loan", "लोन सेव करें"), ready && customer != null && live != null) {
            tried = true
            if (problem == null) runCatching {
                val base = old ?: Loan("", "", customerId, type, p, startDate)
                App.repo.saveLoan(base.copy(type = type, principal = p, start = startDate, count = terms?.count ?: 0, instalment = terms?.instalment ?: 0, total = terms?.total ?: 0,
                    rate = if (inst) 0.0 else r, dueDate = if (inst || dueDate.isEmpty()) null else LocalDate.parse(dueDate), fee = Money.parse(fee) ?: 0, penalty = Money.parse(penalty) ?: 0,
                    skipSundays = inst && skip, fromStart = inst && fromStart, notes = notes.trim()))
            }.onSuccess { done(it.id) }.onFailure { Share.toast(context, t("Could not save: ", "सेव नहीं हुआ: ") + it.message) }
        }
    }) {
        Hint(customer?.name ?: "")
        // Payments already taken only make sense for the kind of loan they were taken on.
        val types = if (receipts.isEmpty() || old == null) LoanType.entries else LoanType.entries.filter { (it != LoanType.INTEREST_ONLY) == old.hasInstalments }
        Choices(types, type, { it.label }) { if (it != type) fromStart = it == LoanType.DAILY; type = it }
        if (!inst) Hint(t("No instalments. The money comes back whenever they can pay. Set interest to 0 for an interest-free loan.", "कोई किस्त नहीं। जब हो सके तब लौटाएं। बिना ब्याज के लोन के लिए ब्याज 0 रखें।"), Modifier.padding(top = 6.dp))
        AmountField(t("Amount given", "दी गई रकम"), principal, { principal = it })
        DateField(t("Date given", "देने की तारीख"), start, { start = it }, hint = t("Old loan? Choose the real date.", "पुराना लोन है? असली तारीख चुनें।"))
        if (inst) {
            Field(when (type) { LoanType.DAILY -> t("How many days", "कितने दिन"); LoanType.WEEKLY -> t("How many weeks", "कितने हफ़्ते"); else -> t("How many months", "कितने महीने") }, count, { v -> count = v.filter { it.isDigit() }.take(4) }, keyboard = KeyboardType.Number)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AmountField(t("Each instalment", "हर किस्त"), instalment, { instalment = it }, Modifier.weight(1f))
                AmountField(t("Total to pay", "कुल देना है"), total, { total = it }, Modifier.weight(1f))
            }
            Hint(t("Fill either one. The other is worked out.", "कोई एक भरें। दूसरा अपने आप निकलेगा।"), Modifier.padding(top = 4.dp))
            Hint(t("First instalment", "पहली किस्त"), Modifier.padding(top = 14.dp))
            Choices(listOf(true, false), fromStart, {
                if (it) t("Same day as the loan", "लोन वाले दिन ही") else when (type) { LoanType.DAILY -> t("Next day", "अगले दिन"); LoanType.WEEKLY -> t("After a week", "एक हफ़्ते बाद"); else -> t("After a month", "एक महीने बाद") }
            }) { fromStart = it }
            // Instalments run every day. Only a loan saved with Sundays off, before 1.4.1, can still switch that.
            if (old?.skipSundays == true) Toggle(t("Skip Sundays", "रविवार छोड़ें"), t("Nothing falls due on a Sunday", "रविवार को कुछ देना नहीं होगा"), skip) { skip = it }
        } else {
            Field(t("Interest per month (%)", "महीने का ब्याज (%)"), rate, { v -> rate = v.filter { it.isDigit() || it == '.' }.take(6) }, keyboard = KeyboardType.Decimal, hint = if (p > 0 && r > 0) t("${Money.percentOf(p, r).rs()} each month", "हर महीने ${Money.percentOf(p, r).rs()}") else null)
            DateField(t("Return by (optional)", "कब तक लौटाना है (ज़रूरी नहीं)"), dueDate, { dueDate = it }, min = startDate.plusDays(1), max = null, clearable = true)
        }
        if (!more) TextButton({ more = true }, contentPadding = PaddingValues(0.dp)) { Text(t("Add fee, penalty or notes", "फ़ीस, जुर्माना या नोट जोड़ें")) }
        else {
            AmountField(t("Processing fee", "प्रोसेसिंग फ़ीस"), fee, { fee = it }, hint = t("Taken when the loan is given. Counted as profit.", "लोन देते समय ली गई। मुनाफ़े में गिनी जाएगी।"))
            AmountField(t("Penalty for each missed payment", "हर चूकी किस्त पर जुर्माना"), penalty, { penalty = it })
            Field(t("Notes", "नोट"), notes, { notes = it }, lines = 2)
        }
        if (problem == null) Panel {
            if (terms != null) {
                val preview = Loan("", "", "", type, p, startDate, terms.count, terms.instalment, terms.total, skipSundays = skip, fromStart = fromStart)
                val s = LoanEngine.schedule(preview)
                Fact(t("Instalments", "किस्तें"), "${terms.count} × ${terms.instalment.rs()}")
                if (s.last().amount != terms.instalment) Fact(t("Last instalment", "आखिरी किस्त"), s.last().amount.rs())
                Fact(t("Total to pay", "कुल देना है"), terms.total.rs())
                Fact(t("Interest in this", "इसमें ब्याज"), (terms.total - p).rs())
                if (terms.total > p) Fact(t("Flat interest", "फ़्लैट ब्याज"), t("about ", "करीब ") + "%.1f".format(java.util.Locale.ENGLISH, LoanEngine.flatMonthlyPercent(type, p, terms.total, terms.count)).removeSuffix(".0") + t("% per month", "% महीना"))
                Fact(t("First due", "पहली किस्त"), s.first().date.show())
                Fact(t("Last due", "आखिरी तारीख"), s.last().date.show())
            } else {
                Fact(t("Interest each month", "हर महीने ब्याज"), Money.percentOf(p, r).rs())
                if (r > 0) Fact(t("First interest due", "पहला ब्याज"), startDate.plusMonths(1).show())
                if (dueDate.isNotEmpty()) Fact(t("Return by", "कब तक लौटाना है"), LocalDate.parse(dueDate).show())
            }
            (Money.parse(fee) ?: 0).let { if (it in 1..p) Fact(t("Cash to hand over", "हाथ में देना है"), (p - it).rs()) }
        } else if (tried) Hint(problem, Modifier.padding(top = 14.dp), MaterialTheme.colorScheme.error)
    }
}

@Composable
fun LoanScreen(id: String, go: (String) -> Unit, back: () -> Unit) {
    val data = load(id) { App.repo.loan(id)?.let { l -> Triple(l, App.repo.customer(l.customerId), App.repo.receiptsOfLoan(id)) } }
    var menu by remember { mutableStateOf(false) }
    var ask by rememberSaveable { mutableStateOf("") }
    val l = data?.first
    Page(l?.code ?: "", back, actions = {
        if (l != null) {
            if (!l.closed) IconButton({ go("loan-edit/$id") }) { Icon(Icons.Filled.Edit, t("Edit", "बदलें")) }
            IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, t("More", "और")) }
            DropdownMenu(menu, { menu = false }) {
                if (l.closed) DropdownMenuItem({ Text(t("Reopen loan", "लोन फिर खोलें")) }, { menu = false; ask = "reopen" })
                else DropdownMenuItem({ Text(t("Close loan", "लोन बंद करें")) }, { menu = false; go("close/$id") })
                DropdownMenuItem({ Text(t("Delete loan", "लोन हटाएं")) }, { menu = false; ask = "delete" })
            }
        }
    }) {
        if (data == null || l == null) return@Page
        val (_, c, receipts) = data
        val s = LoanEngine.state(l, receipts, LocalDate.now())
        Line(c?.name ?: "?", "${l.type.label} · ${l.principal.shown()} · ${l.start.show()}", lead = { Avatar(c?.name ?: "?", c?.photoId ?: "") }) { go("customer/${l.customerId}") }
        Row(Modifier.padding(top = 16.dp)) {
            Figure(t("Balance", "बाकी"), if (l.closed) t("Closed", "बंद") else s.toClose.shown(), Modifier.weight(1f))
            Figure(t("Received so far", "अब तक जमा"), (s.paid + s.interestPaid + s.penaltyPaid).shown(), Modifier.weight(1f).padding(start = 12.dp), LocalInks.current.received)
        }
        if (l.hasInstalments && !l.closed) {
            LinearProgressIndicator({ if (l.total == 0L) 0f else s.paid.toFloat() / l.total }, Modifier.fillMaxWidth().padding(top = 14.dp), color = LocalInks.current.received, drawStopIndicator = {})
            Hint(t("${s.instalmentsPaid} of ${l.count} instalments paid", "${l.count} में से ${s.instalmentsPaid} किस्तें जमा"), Modifier.padding(top = 6.dp))
        }
        if (!l.closed) {
            if (s.dueNow > 0) Hint((if (s.daysLate > 0) lateText(s.daysLate) + " · " else "") + t("${s.dueNow.shown()} due now", "अभी ${s.dueNow.shown()} देना है"), Modifier.padding(top = 10.dp), if (s.daysLate > 0) LocalInks.current.late else MaterialTheme.colorScheme.onSurface)
            Button({ go("collect/$id") }, Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) { Text(t("Receive payment", "रकम जमा करें"), style = MaterialTheme.typography.titleMedium) }
            if (s.toClose == 0L) Hint(t("Everything is paid. You can close this loan from the menu.", "सब चुकता है। मेनू से लोन बंद कर सकते हैं।"), Modifier.padding(top = 10.dp), LocalInks.current.received)
        }
        Section(t("Terms", "शर्तें"))
        if (l.hasInstalments) {
            Fact(t("Instalments", "किस्तें"), "${l.count} × ${l.instalment.shown()}")
            Fact(t("Total to pay", "कुल देना है"), l.total.shown())
            Fact(t("First due", "पहली किस्त"), LoanEngine.schedule(l).first().date.show())
            Fact(t("Last due", "आखिरी तारीख"), LoanEngine.schedule(l).last().date.show())
        } else {
            Fact(t("Interest per month", "महीने का ब्याज"), if (l.rate == 0.0) t("Interest free", "बिना ब्याज") else "${l.rate}".removeSuffix(".0") + "%")
            if (!l.closed) Fact(t("Principal left", "मूल बाकी"), s.principalLeft.shown())
            if (!l.closed && l.rate > 0) { Fact(t("Interest due", "ब्याज बाकी"), s.interestDue.shown()); Fact(t("Building up this month", "इस महीने अब तक"), s.runningInterest.shown()) }
            l.dueDate?.let { Fact(t("Return by", "कब तक लौटाना है"), it.show()) }
        }
        if (!l.closed) s.nextDue?.let { Fact(if (it < LocalDate.now()) t("Due since", "कब से बाकी") else t("Next due", "अगली तारीख"), it.show()) }
        if (l.penalty > 0) Fact(t("Penalty due", "जुर्माना बाकी"), s.penaltyDue.shown() + if (s.missed > 0) " (${s.missed} × ${l.penalty.shown()})" else "")
        if (l.fee > 0) Fact(t("Processing fee", "प्रोसेसिंग फ़ीस"), l.fee.shown())
        l.closedOn?.let { Fact(t("Closed on", "बंद हुआ"), it.show()) }
        if (l.discount > 0) Fact(t("Discount given", "छूट दी"), l.discount.shown())
        Fact(if (l.closed) t("Profit on this loan", "इस लोन पर मुनाफ़ा") else t("Profit so far", "अब तक मुनाफ़ा"), LoanEngine.profit(l, receipts).shown())
        if (l.notes.isNotEmpty()) Fact(t("Notes", "नोट"), l.notes)
        if (l.hasInstalments) Days(l, receipts, go)
        Section(t("Payments", "जमा") + if (receipts.isEmpty()) "" else " (${receipts.size})")
        if (receipts.isEmpty()) Hint(t("Nothing received yet.", "अभी कुछ जमा नहीं हुआ।"))
        receipts.forEach { ReceiptLine(it, null, go) }
        Files(id, false)
    }
    if (ask == "delete") Confirm(t("Delete this loan?", "यह लोन हटाएं?"), t("The loan, its payments and its files disappear from the book and all reports. This is for entries made by mistake.", "लोन, उसकी जमा रकम और फ़ाइलें खाते और रिपोर्ट से हट जाएंगी। यह सिर्फ़ गलती से बनी एंट्री के लिए है।"), t("Delete", "हटाएं"), { ask = "" }) { back(); App.repo.deleteLoan(id) }
    if (ask == "reopen") Confirm(t("Reopen this loan?", "यह लोन फिर खोलें?"), t("Payments stay. Any discount given at closing is taken back.", "जमा रकम रहेगी। बंद करते समय दी छूट वापस हो जाएगी।"), t("Reopen", "खोलें"), { ask = "" }) { App.repo.reopenLoan(id) }
}

/** Every instalment up to today, and any paid ahead, with the payment that filled it. */
@Composable
private fun Days(l: Loan, receipts: List<Receipt>, go: (String) -> Unit) {
    val today = LocalDate.now()
    val list = LoanEngine.days(l, receipts).filter { it.parts.isNotEmpty() || (!l.closed && it.date <= today) }.reversed()
    if (list.isEmpty()) return
    var all by rememberSaveable { mutableStateOf(false) }
    val inks = LocalInks.current
    Section(if (l.type == LoanType.DAILY) t("Day by day", "रोज़ का हिसाब") else t("Instalment by instalment", "हर किस्त का हिसाब"))
    (if (all) list else list.take(10)).forEach { d ->
        val on = d.paidOn
        val late = !d.full && d.date < today
        val sub = when {
            on == null -> if (late) t("Not paid", "नहीं दिया") else t("Due today", "आज देना है")
            !d.full -> t("Part paid, ${(d.amount - d.paid).shown()} left", "कुछ जमा, ${(d.amount - d.paid).shown()} बाकी")
            on > d.date -> t("Paid late, on ${on.show()}", "देर से, ${on.show()} को जमा")
            on < d.date -> t("Paid ahead, on ${on.show()}", "पहले ही, ${on.show()} को जमा")
            else -> t("Paid", "जमा")
        }
        Line(d.date.show(), sub, (if (d.parts.isEmpty()) d.amount else d.paid).shown(), d.parts.lastOrNull()?.first?.code ?: "",
            if (d.full) inks.received else if (late) inks.late else androidx.compose.ui.graphics.Color.Unspecified,
            if (late) inks.late else androidx.compose.ui.graphics.Color.Unspecified) {
            val r = d.parts.lastOrNull()?.first
            go(if (d.full && r != null) "receipt/${r.id}" else "collect/${l.id}")
        }
    }
    if (!all && list.size > 10) TextButton({ all = true }) { Text(t("Show all ${list.size}", "सभी ${list.size} दिखाएं")) }
}

/** Where one payment went, date by date. */
@Composable
private fun Covers(list: List<Due>) {
    if (list.size < 2) return
    Panel {
        Text(t("Goes to these dates", "इन तारीखों में जाएगा"), style = MaterialTheme.typography.titleMedium)
        list.take(10).forEach { Fact(it.date.show(), it.amount.rs()) }
        if (list.size > 10) Hint(t("and ${list.size - 10} more, up to ${list.last().date.show()}", "और ${list.size - 10}, ${list.last().date.show()} तक"))
    }
}

/** Names that can have taken the money: the owner, and anyone who collects for them. */
@Composable
private fun CollectorChoice(selected: String, onSelect: (String) -> Unit) {
    val names = load { App.repo.collectors().filter { it.active }.map { it.name } }.orEmpty()
    if (names.isEmpty()) return
    Hint(t("Received by", "किसने लिया"), Modifier.padding(top = 14.dp))
    Choices((listOf(App.prefs.ownerName) + names + selected).filter { it.isNotBlank() }.distinct(), selected, { it }, onSelect = onSelect)
}

@Composable
fun CollectForm(loanId: String, receiptId: String, onDate: String?, back: () -> Unit, done: (String) -> Unit) {
    val context = LocalContext.current
    var ready by rememberSaveable { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(ReceiptKind.INSTALMENT) }
    var mode by rememberSaveable { mutableStateOf(PayMode.CASH) }
    var date by rememberSaveable { mutableStateOf(onDate ?: LocalDate.now().toString()) }
    var collector by rememberSaveable { mutableStateOf(App.prefs.ownerName) }
    var note by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }
    val data = load(loanId, receiptId) {
        val old = if (receiptId.isEmpty()) null else App.repo.receipt(receiptId)
        val l = App.repo.loan(old?.loanId ?: loanId)!!
        Triple(l, App.repo.customer(l.customerId), App.repo.receiptsOfLoan(l.id)) to old
    }
    val loan = data?.first?.first
    val old = data?.second
    // The payment being edited must not count against its own limit.
    val others = data?.first?.third.orEmpty().filter { it.id != receiptId }
    val now = loan?.let { LoanEngine.state(it, others, LocalDate.now()) }
    fun suggest(k: ReceiptKind) = now?.let { s ->
        when (k) {
            ReceiptKind.INSTALMENT -> if (s.dueNow > 0) s.dueNow else minOf(loan.instalment, s.balance)
            ReceiptKind.INTEREST -> s.interestDue
            ReceiptKind.PRINCIPAL -> if (loan.dueDate != null && loan.dueDate <= LocalDate.now()) s.principalLeft else 0
            ReceiptKind.PENALTY -> s.penaltyDue
        }
    } ?: 0
    fun fill(k: ReceiptKind) { kind = k; amount = suggest(k).let { if (it == 0L) "" else Money.plain(it) } }
    LaunchedEffect(data != null) {
        if (!ready && data != null) {
            if (old != null) { amount = Money.plain(old.amount); kind = old.kind; mode = old.mode; date = old.date.toString(); collector = old.collector; note = old.note }
            else fill(if (loan!!.hasInstalments) ReceiptKind.INSTALMENT else if (now!!.interestDue > 0) ReceiptKind.INTEREST else ReceiptKind.PRINCIPAL)
            ready = true
        }
    }
    val a = Money.parse(amount) ?: 0
    val max = when (kind) {
        ReceiptKind.INSTALMENT -> now?.balance
        ReceiptKind.PRINCIPAL -> now?.principalLeft
        ReceiptKind.PENALTY -> now?.penaltyDue
        ReceiptKind.INTEREST -> null // interest may be paid ahead
    }
    val problem = when {
        loan?.closed == true -> t("This loan is closed. Reopen it to change payments.", "यह लोन बंद है। बदलने के लिए लोन फिर खोलें।")
        a <= 0 -> t("Enter the amount received", "जमा हुई रकम डालें")
        max != null && a > max -> t("Only ${max.rs()} is left to pay here", "यहां सिर्फ़ ${max.rs()} बाकी है")
        else -> null
    }
    Page(if (receiptId.isEmpty()) t("Receive payment", "रकम जमा करें") else t("Edit payment", "जमा बदलें"), back, bottom = {
        BottomAction(if (a > 0) t("Save ${a.rs()}", "${a.rs()} सेव करें") else t("Save", "सेव करें"), ready) {
            tried = true
            if (problem == null && loan != null) runCatching {
                App.repo.saveReceipt((old ?: Receipt("", "", loan.id, loan.customerId, a, kind, mode, LocalDate.parse(date))).copy(amount = a, kind = kind, mode = mode, date = LocalDate.parse(date), collector = collector, note = note.trim()))
            }.onSuccess { done(it.id) }.onFailure { Share.toast(context, t("Could not save: ", "सेव नहीं हुआ: ") + it.message) }
        }
    }) {
        if (loan == null || now == null) return@Page
        Hint("${data.first.second?.name} · ${loan.code} · " + t("balance ${now.toClose.rs()}", "बाकी ${now.toClose.rs()}"))
        val kinds = (if (loan.hasInstalments) listOf(ReceiptKind.INSTALMENT) else listOf(ReceiptKind.INTEREST, ReceiptKind.PRINCIPAL)) + if (now.penaltyDue > 0 || old?.kind == ReceiptKind.PENALTY) listOf(ReceiptKind.PENALTY) else emptyList()
        if (kinds.size > 1) Choices(kinds, kind, { it.label }) { if (old == null) fill(it) else kind = it }
        AmountField(t("Amount received", "जमा रकम"), amount, { amount = it }, error = if (tried || (max != null && a > max)) problem else null)
        if (kind == ReceiptKind.INSTALMENT && problem == null) {
            val trial = (old ?: Receipt("new", "", loan.id, loan.customerId, a, kind, mode, LocalDate.now(), createdAt = Long.MAX_VALUE)).copy(amount = a, kind = kind, date = LocalDate.parse(date), voided = false)
            Covers(LoanEngine.covers(loan, others + trial, trial.id))
        }
        DateField(t("Date received", "जमा की तारीख"), date, { date = it }, min = loan.start, hint = t("Paid earlier? Choose that day. Balances and penalties adjust.", "पहले जमा हुआ था? वही दिन चुनें। बाकी और जुर्माना अपने आप ठीक होगा।"))
        Hint(t("Paid by", "भुगतान का तरीका"), Modifier.padding(top = 14.dp))
        Choices(PayMode.entries, mode, { it.label }) { mode = it }
        CollectorChoice(collector) { collector = it }
        Field(t("Note (optional)", "नोट (ज़रूरी नहीं)"), note, { note = it })
    }
}

@Composable
fun ReceiptScreen(id: String, go: (String) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var voiding by rememberSaveable { mutableStateOf(false) }
    val data = load(id) {
        App.repo.receipt(id)?.let { r ->
            val l = App.repo.loan(r.loanId) ?: return@let null
            val all = App.repo.receiptsOfLoan(l.id)
            Triple(Triple(r, l, App.repo.customer(r.customerId) ?: return@let null), LoanEngine.balanceAfter(l, all, r), LoanEngine.covers(l, all, r.id))
        }
    }
    Page(data?.first?.first?.code ?: "", back, actions = {
        if (data != null && !data.first.first.voided && !data.first.second.closed) IconButton({ go("receipt-edit/$id") }) { Icon(Icons.Filled.Edit, t("Edit", "बदलें")) }
    }) {
        val (r, l, c) = data?.first ?: return@Page
        val balance = data.second
        val covers = data.third
        fun pdf(then: (File) -> Unit) { scope.launch {
            runCatching { withContext(Dispatchers.IO) { Share.newFile(context, "Receipt-${r.code}.pdf").also { f -> PdfPages().also { inLanguage(App.prefs.messageHindi) { Documents.receipt(it, c, l, r, balance, covers) } }.save(f) } } }
                .onSuccess(then).onFailure { Share.toast(context, t("Could not make the PDF", "PDF नहीं बनी")) }
        } }
        Figure(if (r.voided) t("Cancelled receipt", "रद्द रसीद") else t("Received", "जमा"), r.amount.rs(), color = if (r.voided) MaterialTheme.colorScheme.onSurfaceVariant else LocalInks.current.received)
        Panel {
            Fact(t("From", "किससे"), c.name)
            Fact(t("Date", "तारीख"), r.date.show())
            Fact(t("Towards", "किस मद में"), r.kind.label)
            if (covers.size == 1) Fact(t("Paid for", "किस तारीख का"), covers[0].date.show())
            Fact(t("Paid by", "भुगतान"), r.mode.label)
            if (r.collector.isNotEmpty()) Fact(t("Received by", "लेने वाला"), r.collector)
            if (!r.voided) Fact(t("Balance after this", "इसके बाद बाकी"), balance.rs())
            if (r.note.isNotEmpty()) Fact(t("Note", "नोट"), r.note)
        }
        Covers(covers)
        MessageLanguage(Modifier.padding(top = 12.dp))
        if (c.phone.isNotEmpty()) MessageButtons(c.phone, { Messages.receipt(c, l, r, balance, covers) }, Modifier.padding(top = 8.dp))
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigIconButton(Icons.Filled.Share, t("Share PDF", "PDF भेजें"), Modifier.weight(1f)) { pdf { Share.files(context, listOf(it), "application/pdf") } }
            BigIconButton(Icons.Filled.Print, t("Print", "प्रिंट"), Modifier.weight(1f)) { pdf { Share.print(context, it) } }
        }
        TextButton({ go("loan/${l.id}") }, Modifier.padding(top = 8.dp)) { Text(t("Open loan ${l.code}", "लोन ${l.code} खोलें")) }
        if (l.closed) Hint(t("This loan is closed. Reopen it to change this payment.", "यह लोन बंद है। बदलने के लिए लोन फिर खोलें।"))
        else if (!r.voided) TextButton({ voiding = true }) { Text(t("Cancel this receipt", "यह रसीद रद्द करें"), color = MaterialTheme.colorScheme.error) }
    }
    if (voiding) Confirm(t("Cancel this receipt?", "यह रसीद रद्द करें?"), t("The amount goes back on the balance. The receipt stays in the book, marked cancelled.", "रकम फिर से बाकी में जुड़ जाएगी। रसीद खाते में रद्द लिखकर रहेगी।"), t("Cancel receipt", "रसीद रद्द करें"), { voiding = false }) { App.repo.voidReceipt(id) }
}

@Composable
fun CloseForm(id: String, back: () -> Unit) {
    val context = LocalContext.current
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var running by rememberSaveable { mutableStateOf(false) }
    var collected by rememberSaveable { mutableStateOf("") }
    var typed by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(PayMode.CASH) }
    var collector by rememberSaveable { mutableStateOf(App.prefs.ownerName) }
    val data = load(id) { App.repo.loan(id)?.let { Triple(it, App.repo.customer(it.customerId), App.repo.receiptsOfLoan(id)) } }
    val l = data?.first
    val on = LocalDate.parse(date)
    val s = l?.let { LoanEngine.state(it, data.third, on) }
    val due = (s?.toClose ?: 0) + if (running) s?.runningInterest ?: 0 else 0
    LaunchedEffect(due) { if (!typed) collected = Money.plain(due) }
    val got = if (collected.isBlank()) 0 else Money.parse(collected) ?: -1
    val problem = if (got < 0) t("Enter a valid amount", "सही रकम डालें") else if (got > due) t("Only ${due.rs()} is due", "सिर्फ़ ${due.rs()} बाकी है") else null
    Page(t("Close loan", "लोन बंद करें"), back, bottom = {
        BottomAction(if (got > 0) t("Receive ${got.rs()} and close", "${got.rs()} लेकर बंद करें") else t("Close loan", "लोन बंद करें"), l != null && !l.closed && problem == null) {
            runCatching { App.repo.closeLoan(l!!, on, running, got, mode, collector) }.onSuccess { back() }.onFailure { Share.toast(context, t("Could not close: ", "बंद नहीं हुआ: ") + it.message) }
        }
    }) {
        if (l == null || s == null) return@Page
        Hint("${data.second?.name} · ${l.code}")
        DateField(t("Closing date", "बंद करने की तारीख"), date, { date = it }, min = maxOf(l.start, data.third.filter { !it.voided }.maxOfOrNull { it.date } ?: l.start))
        Panel {
            if (l.hasInstalments) Fact(t("Instalments left", "किस्तें बाकी"), s.balance.rs())
            else { Fact(t("Principal left", "मूल बाकी"), s.principalLeft.rs()); Fact(t("Interest due", "ब्याज बाकी"), s.interestDue.rs()) }
            if (s.penaltyDue > 0) Fact(t("Penalty due", "जुर्माना बाकी"), s.penaltyDue.rs())
            if (running) Fact(t("Interest for the unfinished month", "अधूरे महीने का ब्याज"), s.runningInterest.rs())
            Fact(t("Total due", "कुल बाकी"), due.rs())
        }
        if (s.runningInterest > 0) Toggle(t("Charge interest up to the closing date", "बंद करने की तारीख तक का ब्याज लें"), t("${s.runningInterest.rs()} for the unfinished month", "अधूरे महीने का ${s.runningInterest.rs()}"), running) { running = it }
        AmountField(t("Amount received now", "अभी जमा रकम"), collected, { collected = it; typed = true }, error = problem)
        if (problem == null && got < due) Hint(t("${(due - got).rs()} will be written off as a discount.", "${(due - got).rs()} छूट मानी जाएगी।"), Modifier.padding(top = 6.dp), LocalInks.current.late)
        if (got > 0) { Hint(t("Paid by", "भुगतान का तरीका"), Modifier.padding(top = 14.dp)); Choices(PayMode.entries, mode, { it.label }) { mode = it }; CollectorChoice(collector) { collector = it } }
    }
}
