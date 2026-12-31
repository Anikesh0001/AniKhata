package com.anikesh.anikhata.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import com.anikesh.anikhata.App
import com.anikesh.anikhata.core.*
import com.anikesh.anikhata.data.Book
import com.anikesh.anikhata.t
import java.io.File
import java.time.LocalDate

/** Where finished pages go. Tests draw the same pages onto bitmaps. */
interface Pages {
    fun begin(number: Int): Canvas
    fun end()
}

class PdfPages : Pages {
    private val doc = PdfDocument()
    private var page: PdfDocument.Page? = null
    override fun begin(number: Int): Canvas = doc.startPage(PdfDocument.PageInfo.Builder(Sheet.W, Sheet.H, number).create()).also { page = it }.canvas
    override fun end() { doc.finishPage(page) }
    fun save(file: File) { file.outputStream().use(doc::writeTo); doc.close() }
}

class Column(val title: String, val width: Float, val right: Boolean = false)

/** An A4 page writer: headings, tables that continue over pages, page numbers. */
class Sheet(private val pages: Pages) {
    companion object {
        const val W = 595
        const val H = 842
        private const val M = 36f
        const val INNER = W - 2 * M
        val INK = Color.rgb(33, 27, 25)
        val SOFT = Color.rgb(112, 101, 96)
        val MAROON = Color.rgb(134, 32, 46)
        val GREEN = Color.rgb(28, 107, 72)
        val RULE = Color.rgb(222, 212, 205)
    }

    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var number = 0
    private lateinit var canvas: Canvas
    private var y = 0f

    init { newPage() }

    private fun newPage() {
        if (number > 0) endPage()
        canvas = pages.begin(++number)
        canvas.drawColor(Color.WHITE)
        y = M
    }

    private fun endPage() {
        text("$number", W - M, H - 20f, 8f, SOFT, right = true)
        text(t("Made with AniKhata on ", "AniKhata से बना, ") + LocalDate.now().show(), M, H - 20f, 8f, SOFT)
        pages.end()
    }

    fun finish() = endPage()

    private fun text(s: String, x: Float, base: Float, size: Float, color: Int = INK, bold: Boolean = false, right: Boolean = false, max: Float = 0f) {
        paint.textSize = size; paint.color = color
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
        val fit = if (max > 0) TextUtils.ellipsize(s, paint, max, TextUtils.TruncateAt.END).toString() else s
        canvas.drawText(fit, x, base, paint)
    }

    private fun rule(at: Float, color: Int = RULE, width: Float = 0.7f) {
        paint.color = color; paint.strokeWidth = width
        canvas.drawLine(M, at, W - M, at, paint)
    }

    fun room(need: Float) { if (y + need > H - 44) newPage() }
    fun gap(h: Float) { y += h }

    fun letterhead(title: String, right: List<String>) {
        val p = App.prefs
        text(p.displayName.ifBlank { "AniKhata" }, M, y + 16, 17f, MAROON, bold = true, max = 330f)
        val contact = listOf(p.phone, p.upi.takeIf { it.isNotBlank() }?.let { "UPI $it" }).filter { !it.isNullOrBlank() }.joinToString("  ·  ")
        if (contact.isNotEmpty()) text(contact, M, y + 30, 9f, SOFT, max = 330f)
        text(title, W - M, y + 16, 12f, bold = true, right = true)
        right.forEachIndexed { i, s -> text(s, W - M, y + 30 + i * 12, 9f, SOFT, right = true) }
        y += 34 + (right.size - 1).coerceAtLeast(0) * 12
        rule(y + 4, MAROON, 1.4f)
        y += 18
    }

    fun heading(s: String, sub: String = "") {
        room(90f)
        text(s, M, y + 12, 13f, bold = true, max = INNER)
        y += 17
        if (sub.isNotEmpty()) { text(sub, M, y + 9, 9f, SOFT, max = INNER); y += 14 }
        y += 6
    }

    fun totals(items: List<Pair<String, String>>) {
        room(44f)
        val w = INNER / items.size
        items.forEachIndexed { i, (label, value) ->
            text(label, M + i * w, y + 9, 8.5f, SOFT, max = w - 6)
            text(value, M + i * w, y + 25, 13f, bold = true, max = w - 6)
        }
        y += 38
    }

    fun line(label: String, value: String) {
        room(18f)
        text(label, M, y + 11, 10f, SOFT, max = 180f)
        text(value, M + 190, y + 11, 10f, max = INNER - 190)
        y += 17
    }

    fun note(s: String) {
        if (s.isBlank()) return
        s.lines().forEach { room(16f); text(it, M, y + 11, 9.5f, SOFT, max = INNER); y += 14 }
    }

    fun table(cols: List<Column>, rows: List<List<String>>, footer: List<String>? = null, strike: (Int) -> Boolean = { false }) {
        fun row(cells: List<String>, color: Int, bold: Boolean, size: Float, struck: Boolean = false) {
            var x = M
            paint.isStrikeThruText = struck
            cols.forEachIndexed { i, c ->
                if (c.right) text(cells[i], x + c.width - 4, y + 11, size, color, bold, right = true, max = c.width - 6)
                else text(cells[i], x, y + 11, size, color, bold, max = c.width - 6)
                x += c.width
            }
            paint.isStrikeThruText = false
        }
        fun head() { row(cols.map { it.title }, SOFT, true, 8.5f); y += 16; rule(y); y += 2 }
        room(54f); head()
        rows.forEachIndexed { i, r ->
            if (y + 17 > H - 44) { newPage(); head() }
            row(r, INK, false, 9f, strike(i))
            y += 16; rule(y); y += 1
        }
        if (footer != null) { room(20f); row(footer, INK, true, 9.5f); y += 18 }
        y += 12
    }
}

object Documents {
    private fun ledgerCols() = listOf(
        Column(t("Date", "तारीख"), 66f), Column(t("Loan", "लोन"), 48f), Column(t("Details", "विवरण"), 189f),
        Column(t("Given / charged", "दिया / लगा"), 76f, true), Column(t("Received", "जमा"), 70f, true), Column(t("Balance", "बाकी"), 74f, true),
    )

    private fun ledger(sheet: Sheet, s: Statement) {
        var bal = s.opening
        val rows = ArrayList<List<String>>()
        if (s.from != null) rows += listOf(s.from.show(), "", t("Opening balance", "शुरुआती बाकी"), "", "", bal.rs())
        s.entries.forEach {
            bal += it.debit - it.credit
            rows += listOf(it.date.show(), it.loanCode, it.label, if (it.debit > 0) it.debit.rs() else "", if (it.credit > 0) it.credit.rs() else "", bal.rs())
        }
        sheet.table(ledgerCols(), rows, listOf("", "", t("Total", "कुल"), s.debit.rs(), s.credit.rs(), s.closing.rs()))
    }

    private fun period(from: LocalDate?, to: LocalDate) =
        if (from == null) t("Up to ${to.show()}", "${to.show()} तक") else "${from.show()} - ${to.show()}"

    fun customer(pages: Pages, c: Customer, loans: List<Loan>, receipts: List<Receipt>, from: LocalDate?, to: LocalDate, aadhaar: Boolean) {
        val s = Ledger.statement(loans, receipts, from, to)
        Sheet(pages).apply {
            letterhead(t("Statement", "स्टेटमेंट"), listOf(period(from, to)))
            heading(c.name, listOf(if (c.father.isBlank()) "" else t("Father/Husband: ", "पिता/पति: ") + c.father, c.code, c.phone, c.area, if (aadhaar && c.aadhaarLast4.isNotEmpty()) "Aadhaar ${Aadhaar.masked(c.aadhaarLast4)}" else "")
                .filter { it.isNotBlank() }.joinToString("  ·  "))
            totals(listOf(t("Given / charged", "दिया / लगा") to s.debit.rs(), t("Received", "जमा") to (s.entries.filter { it.type == EntryType.RECEIVED }.sumOf { it.credit }).rs(),
                t("Balance to pay", "बाकी रकम") to s.closing.rs()))
            ledger(this, s)
            note(App.prefs.footer)
            finish()
        }
    }

    fun everyone(pages: Pages, book: Book, from: LocalDate?, to: LocalDate, details: Boolean) {
        val list = book.customers.mapNotNull { c ->
            val loans = book.loansByCustomer[c.id].orEmpty()
            if (loans.isEmpty()) null else c to Ledger.statement(loans, loans.flatMap(book::receiptsOf), from, to)
        }
        fun List<Entry>.of(e: EntryType) = filter { it.type == e }.sumOf { it.debit + it.credit }
        Sheet(pages).apply {
            letterhead(t("All customers", "सभी ग्राहक"), listOf(period(from, to)))
            totals(listOf(
                t("Customers", "ग्राहक") to "${list.size}",
                t("Loans given", "लोन दिए") to list.sumOf { it.second.entries.of(EntryType.GIVEN) }.rs(),
                t("Received", "जमा") to list.sumOf { it.second.entries.of(EntryType.RECEIVED) }.rs(),
                t("Balance to receive", "लेना बाकी") to list.sumOf { it.second.closing }.rs(),
            ))
            table(
                listOf(Column(t("Customer", "ग्राहक"), 163f), Column(t("Mobile", "मोबाइल"), 80f), Column(t("Given", "दिया"), 90f, true), Column(t("Received", "जमा"), 90f, true), Column(t("Balance", "बाकी"), 100f, true)),
                list.map { (c, s) -> listOf(c.name, c.phone, s.entries.of(EntryType.GIVEN).rs(), s.entries.of(EntryType.RECEIVED).rs(), s.closing.rs()) },
            )
            if (details) list.forEach { (c, s) -> heading(c.name, listOf(c.code, c.phone, c.area).filter { it.isNotBlank() }.joinToString("  ·  ")); ledger(this, s) }
            finish()
        }
    }

    fun receipt(pages: Pages, c: Customer, loan: Loan, r: Receipt, balance: Long, covers: List<Due> = emptyList()) {
        Sheet(pages).apply {
            letterhead(t("Receipt", "रसीद") + if (r.voided) " (${t("CANCELLED", "रद्द")})" else "", listOf(r.code, r.date.show()))
            heading(r.amount.rs(), t("Received from ${c.name}", "${c.name} से जमा"))
            line(t("Towards", "किस मद में"), r.kind.label)
            if (covers.isNotEmpty()) line(t("Paid for", "किस तारीख का"), covers.span())
            line(t("Paid by", "भुगतान"), r.mode.label)
            line(t("Loan", "लोन"), "${loan.code} · ${loan.type.label} · ${loan.principal.rs()}")
            line(t("Balance after this", "इसके बाद बाकी"), balance.rs())
            if (r.collector.isNotBlank()) line(t("Received by", "लेने वाला"), r.collector)
            if (r.note.isNotBlank()) line(t("Note", "नोट"), r.note)
            gap(14f)
            note(App.prefs.footer)
            finish()
        }
    }
}

object CsvFiles {
    fun customer(c: Customer, loans: List<Loan>, receipts: List<Receipt>, from: LocalDate?, to: LocalDate): String =
        Csv.BOM + Csv.row("Date", "Customer", "Loan", "Details", "Given/charged", "Received", "Balance") + rows(c, Ledger.statement(loans, receipts, from, to))

    fun everyone(book: Book, from: LocalDate?, to: LocalDate): String =
        Csv.BOM + Csv.row("Date", "Customer", "Loan", "Details", "Given/charged", "Received", "Balance") + book.customers.joinToString("") { c ->
            val loans = book.loansByCustomer[c.id].orEmpty()
            if (loans.isEmpty()) "" else rows(c, Ledger.statement(loans, loans.flatMap(book::receiptsOf), from, to))
        }

    private fun rows(c: Customer, s: Statement): String = buildString {
        var bal = s.opening
        if (s.from != null) append(Csv.row(s.from, c.name, "", "Opening balance", "", "", num(bal)))
        s.entries.forEach {
            bal += it.debit - it.credit
            append(Csv.row(it.date, c.name, it.loanCode, it.label, if (it.debit > 0) num(it.debit) else "", if (it.credit > 0) num(it.credit) else "", num(bal)))
        }
    }

    private fun num(p: Long) = Money.plain(p).toBigDecimal()

    fun customers(book: Book) = Csv.BOM + Csv.row("Code", "Name", "Father's or husband's name", "Mobile", "Area", "Address", "Aadhaar", "Notes", "Balance") +
        book.customers.joinToString("") { Csv.row(it.code, it.name, it.father, it.phone, it.area, it.address, Aadhaar.masked(it.aadhaarLast4), it.notes, num(book.owes(it.id))) }

    fun loans(book: Book) = Csv.BOM + Csv.row("Code", "Customer", "Type", "Amount given", "Date", "Instalments", "Instalment", "Total to pay", "Interest % per month", "Return by", "Fee", "Penalty", "Paid", "Balance", "Overdue", "Penalty due", "Closed on", "Discount", "Notes") +
        book.loans.joinToString("") { l ->
            val s = book.state(l)
            Csv.row(l.code, book.customerById[l.customerId]?.name ?: "(deleted)", l.type.name, num(l.principal), l.start, l.count, num(l.instalment), num(l.total), l.rate, l.dueDate ?: "", num(l.fee), num(l.penalty),
                num(s.paid + s.interestPaid), num(s.balance), num(s.overdue), num(s.penaltyDue), l.closedOn ?: "", num(l.discount), l.notes)
        }

    fun receipts(book: Book): String {
        val loans = book.loans.associateBy { it.id }
        return Csv.BOM + Csv.row("Code", "Date", "Customer", "Loan", "Amount", "Towards", "Mode", "Received by", "Note", "Cancelled") +
            book.receipts.joinToString("") { Csv.row(it.code, it.date, book.customerById[it.customerId]?.name ?: "(deleted)", loans[it.loanId]?.code, num(it.amount), it.kind.name, it.mode.name, it.collector, it.note, if (it.voided) "YES" else "") }
    }
}
