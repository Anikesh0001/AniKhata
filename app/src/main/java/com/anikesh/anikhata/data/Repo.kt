package com.anikesh.anikhata.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.anikesh.anikhata.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.io.InputStream
import java.time.LocalDate
import java.util.UUID

data class Collector(val id: String, val name: String, val phone: String, val active: Boolean)

/** Everything needed to work out balances, read in one go. */
class Book(val customers: List<Customer>, val loans: List<Loan>, val receipts: List<Receipt>, val today: LocalDate) {
    val customerById = customers.associateBy { it.id }
    val loansByCustomer = loans.groupBy { it.customerId }
    val receiptsByLoan = receipts.groupBy { it.loanId }
    val states: Map<String, LoanState> = loans.associate { it.id to LoanEngine.state(it, receiptsByLoan[it.id].orEmpty(), today) }
    fun receiptsOf(loan: Loan) = receiptsByLoan[loan.id].orEmpty()
    fun state(loan: Loan) = states.getValue(loan.id)
    fun owes(customerId: String) = loansByCustomer[customerId].orEmpty().sumOf { state(it).toClose }
}

class Repo(private val context: Context, dbName: String? = "anikhata.db") {
    /** Goes up on every write; screens reload when it does. */
    val version = MutableStateFlow(0)
    private val helper = Db(context, dbName)
    val db: SQLiteDatabase get() = helper.writableDatabase
    val attachmentDir = File(context.filesDir, "attachments").apply { mkdirs() }

    private fun <T> write(block: () -> T): T {
        db.beginTransaction()
        val r = try { block().also { db.setTransactionSuccessful() } } finally { db.endTransaction() }
        version.value++
        return r
    }

    fun newId(): String = UUID.randomUUID().toString()

    private fun nextCode(prefix: String): String {
        db.execSQL("INSERT OR IGNORE INTO counters(name, value) VALUES (?, 0)", arrayOf(prefix))
        db.execSQL("UPDATE counters SET value = value + 1 WHERE name = ?", arrayOf(prefix))
        return db.rawQuery("SELECT value FROM counters WHERE name = ?", arrayOf(prefix)).use { it.moveToFirst(); "$prefix-" + it.getLong(0).toString().padStart(4, '0') }
    }

    private fun <T> list(sql: String, vararg args: String, map: (Cursor) -> T): List<T> =
        db.rawQuery(sql, args).use { c -> buildList { while (c.moveToNext()) add(map(c)) } }

    // ---- reading

    fun customers() = list("SELECT * FROM customers WHERE deleted = 0 ORDER BY name COLLATE NOCASE", map = ::customer)
    fun customer(id: String) = list("SELECT * FROM customers WHERE id = ?", id, map = ::customer).firstOrNull()
    fun loans() = list("SELECT * FROM loans WHERE deleted = 0 ORDER BY start DESC, created_at DESC", map = ::loan)
    fun loan(id: String) = list("SELECT * FROM loans WHERE id = ? AND deleted = 0", id, map = ::loan).firstOrNull()
    fun loansOf(customerId: String) = list("SELECT * FROM loans WHERE customer_id = ? AND deleted = 0 ORDER BY closed_on IS NOT NULL, start DESC", customerId, map = ::loan)
    fun receipts() = list("SELECT r.* FROM receipts r JOIN loans l ON l.id = r.loan_id WHERE l.deleted = 0 ORDER BY r.date DESC, r.created_at DESC", map = ::receipt)
    fun receipt(id: String) = list("SELECT * FROM receipts WHERE id = ?", id, map = ::receipt).firstOrNull()
    fun receiptsOfLoan(loanId: String) = list("SELECT * FROM receipts WHERE loan_id = ? ORDER BY date DESC, created_at DESC", loanId, map = ::receipt)
    fun receiptsOfCustomer(id: String) = list("SELECT r.* FROM receipts r JOIN loans l ON l.id = r.loan_id WHERE r.customer_id = ? AND l.deleted = 0 ORDER BY r.date DESC, r.created_at DESC", id, map = ::receipt)
    fun collectors() = list("SELECT * FROM collectors ORDER BY active DESC, name COLLATE NOCASE") { Collector(it.s("id"), it.s("name"), it.s("phone"), it.l("active") == 1L) }
    fun attachments(ownerId: String) = list("SELECT * FROM attachments WHERE owner_id = ? ORDER BY created_at DESC", ownerId, map = ::attachment)
    fun book(today: LocalDate = LocalDate.now()) = Book(customers(), loans(), receipts(), today)

    // ---- customers

    /** [aadhaar] null keeps what is stored, empty removes it. */
    fun saveCustomer(c: Customer, aadhaar: String?): Customer = write {
        val isNew = c.id.isEmpty()
        var r = if (isNew) c.copy(id = newId(), code = nextCode("C"), createdAt = System.currentTimeMillis()) else c
        if (aadhaar != null) {
            val n = Aadhaar.digits(aadhaar)
            r = r.copy(aadhaarEnc = Crypto.encrypt(n), aadhaarLast4 = n.takeLast(4))
        }
        put("customers", r.id, isNew, ContentValues().apply {
            put("code", r.code); put("name", r.name); put("phone", r.phone); put("area", r.area); put("address", r.address)
            put("notes", r.notes); put("aadhaar_enc", r.aadhaarEnc); put("aadhaar_last4", r.aadhaarLast4)
            put("photo_id", r.photoId); put("created_at", r.createdAt); put("father", r.father)
        })
        r
    }

    fun deleteCustomer(id: String) {
        check(loansOf(id).none { !it.closed }) { "Customer has active loans" }
        val owners = listOf(id) + loansOf(id).map { it.id }
        val gone = owners.flatMap(::attachments)
        write {
            // The entry stays so old reports still add up, but identity details go.
            db.execSQL("UPDATE customers SET deleted = 1, aadhaar_enc = '', aadhaar_last4 = '', photo_id = '', father = '' WHERE id = ?", arrayOf(id))
            owners.forEach { db.delete("attachments", "owner_id = ?", arrayOf(it)) }
        }
        gone.forEach { file(it.id).delete() }
    }

    // ---- loans

    fun saveLoan(l: Loan): Loan = write {
        val isNew = l.id.isEmpty()
        val r = if (isNew) l.copy(id = newId(), code = nextCode("L"), createdAt = System.currentTimeMillis()) else l
        put("loans", r.id, isNew, ContentValues().apply {
            put("code", r.code); put("customer_id", r.customerId); put("type", r.type.name); put("principal", r.principal)
            put("start", r.start.toString()); put("count", r.count); put("instalment", r.instalment); put("total", r.total)
            put("rate", r.rate); put("due_date", r.dueDate?.toString()); put("fee", r.fee)
            put("skip_sundays", if (r.skipSundays) 1 else 0); put("penalty", r.penalty); put("notes", r.notes)
            put("closed_on", r.closedOn?.toString()); put("discount", r.discount); put("closing_interest", r.closingInterest)
            put("reminded_at", r.remindedAt); put("created_at", r.createdAt); put("from_start", if (r.fromStart) 1 else 0)
        })
        r
    }

    fun deleteLoan(id: String) {
        val gone = attachments(id)
        write {
            db.execSQL("UPDATE loans SET deleted = 1 WHERE id = ?", arrayOf(id))
            db.delete("attachments", "owner_id = ?", arrayOf(id))
        }
        gone.forEach { file(it.id).delete() }
    }

    fun markReminded(ids: List<String>) = write {
        ids.forEach { db.execSQL("UPDATE loans SET reminded_at = ? WHERE id = ?", arrayOf<Any>(System.currentTimeMillis(), it)) }
    }

    fun closeLoan(loan: Loan, on: LocalDate, includeRunning: Boolean, collected: Long, mode: PayMode, collector: String): List<Receipt> {
        val receipts = receiptsOfLoan(loan.id)
        check(!loan.closed)
        check(on >= loan.start && receipts.none { !it.voided && it.date > on }) { "Closing date is before the last receipt" }
        val s = LoanEngine.state(loan, receipts, on)
        val extra = if (includeRunning) s.runningInterest else 0
        val due = s.toClose + extra
        check(collected in 0..due)
        return write {
            val made = LoanEngine.splitClosing(loan, s, extra, collected).map { (kind, amount) ->
                insertReceipt(Receipt("", "", loan.id, loan.customerId, amount, kind, mode, on, collector))
            }
            db.update("loans", ContentValues().apply {
                put("closed_on", on.toString()); put("discount", due - collected); put("closing_interest", extra)
            }, "id = ?", arrayOf(loan.id))
            made
        }
    }

    fun reopenLoan(id: String) = write {
        db.execSQL("UPDATE loans SET closed_on = NULL, discount = 0, closing_interest = 0 WHERE id = ?", arrayOf(id))
    }

    // ---- receipts

    private fun insertReceipt(r: Receipt): Receipt {
        val n = r.copy(id = newId(), code = nextCode("R"), createdAt = System.currentTimeMillis())
        put("receipts", n.id, true, values(n))
        return n
    }

    fun saveReceipt(r: Receipt): Receipt = write {
        if (r.id.isEmpty()) insertReceipt(r) else r.also { put("receipts", r.id, false, values(r)) }
    }

    fun voidReceipt(id: String) = write { db.execSQL("UPDATE receipts SET voided = 1 WHERE id = ?", arrayOf(id)) }

    private fun values(r: Receipt) = ContentValues().apply {
        put("code", r.code); put("loan_id", r.loanId); put("customer_id", r.customerId); put("amount", r.amount)
        put("kind", r.kind.name); put("mode", r.mode.name); put("date", r.date.toString()); put("collector", r.collector)
        put("note", r.note); put("voided", if (r.voided) 1 else 0); put("created_at", r.createdAt)
    }

    // ---- collectors and files

    fun saveCollector(c: Collector) = write {
        val isNew = c.id.isEmpty()
        put("collectors", if (isNew) newId() else c.id, isNew, ContentValues().apply {
            put("name", c.name); put("phone", c.phone); put("active", if (c.active) 1 else 0)
        })
    }

    fun file(attachmentId: String) = File(attachmentDir, attachmentId)

    /** Copies the file into the app's private folder; the original can be deleted afterwards. */
    fun addAttachment(ownerId: String, name: String, mime: String, input: InputStream): Attachment {
        val id = newId()
        val target = file(id)
        try {
            input.use { i -> target.outputStream().use { o -> i.copyTo(o) } }
            val a = Attachment(id, ownerId, name, mime, target.length(), System.currentTimeMillis())
            write {
                put("attachments", id, true, ContentValues().apply {
                    put("owner_id", ownerId); put("name", name); put("mime", mime); put("size", a.size); put("created_at", a.createdAt)
                })
            }
            return a
        } catch (e: Exception) { target.delete(); throw e }
    }

    /** The picture is kept with the customer's other files and shown as their face. */
    fun setCustomerPhoto(customerId: String, name: String, photo: File) {
        val a = addAttachment(customerId, name, "image/jpeg", photo.inputStream())
        write { db.execSQL("UPDATE customers SET photo_id = ? WHERE id = ?", arrayOf(a.id, customerId)) }
    }

    fun clearCustomerPhoto(customerId: String) = write { db.execSQL("UPDATE customers SET photo_id = '' WHERE id = ?", arrayOf(customerId)) }

    fun deleteAttachment(id: String) {
        write {
            db.delete("attachments", "id = ?", arrayOf(id))
            db.execSQL("UPDATE customers SET photo_id = '' WHERE photo_id = ?", arrayOf(id))
        }
        file(id).delete()
    }

    private fun put(table: String, id: String, isNew: Boolean, v: ContentValues) {
        if (isNew) { v.put("id", id); db.insertOrThrow(table, null, v) }
        else check(db.update(table, v, "id = ?", arrayOf(id)) == 1)
    }

    fun changed() { version.value++ }
    fun close() = helper.close()

    private fun Cursor.s(n: String) = getString(getColumnIndexOrThrow(n)) ?: ""
    private fun Cursor.l(n: String) = getLong(getColumnIndexOrThrow(n))
    private fun Cursor.day(n: String) = s(n).takeIf { it.isNotEmpty() }?.let(LocalDate::parse)

    private fun customer(c: Cursor) = Customer(c.s("id"), c.s("code"), c.s("name"), c.s("phone"), c.s("area"), c.s("address"), c.s("notes"),
        c.s("aadhaar_enc"), c.s("aadhaar_last4"), c.s("photo_id"), c.l("created_at"), c.s("father"))
    private fun loan(c: Cursor) = Loan(c.s("id"), c.s("code"), c.s("customer_id"), LoanType.valueOf(c.s("type")), c.l("principal"), c.day("start")!!,
        c.l("count").toInt(), c.l("instalment"), c.l("total"), c.getDouble(c.getColumnIndexOrThrow("rate")), c.day("due_date"), c.l("fee"),
        c.l("skip_sundays") == 1L, c.l("penalty"), c.s("notes"), c.day("closed_on"), c.l("discount"), c.l("closing_interest"), c.l("reminded_at"), c.l("created_at"), c.l("from_start") == 1L)
    private fun receipt(c: Cursor) = Receipt(c.s("id"), c.s("code"), c.s("loan_id"), c.s("customer_id"), c.l("amount"), ReceiptKind.valueOf(c.s("kind")),
        PayMode.valueOf(c.s("mode")), c.day("date")!!, c.s("collector"), c.s("note"), c.l("voided") == 1L, c.l("created_at"))
    private fun attachment(c: Cursor) = Attachment(c.s("id"), c.s("owner_id"), c.s("name"), c.s("mime"), c.l("size"), c.l("created_at"))
}

class Db(context: Context, name: String?) : SQLiteOpenHelper(context, name, null, VERSION) {
    companion object {
        const val VERSION = 4
        val TABLES = listOf("customers", "loans", "receipts", "collectors", "attachments", "counters")

        /**
         * Daily loans used to begin the day after the loan. Running ones now begin on the
         * loan date, except where the first payment came later: moving those a day earlier
         * would turn payments made on time into late ones. Closed loans are never touched.
         */
        const val DAILY_FROM_START = """UPDATE loans SET from_start = 1 WHERE type = 'DAILY' AND closed_on IS NULL AND start >=
            IFNULL((SELECT MIN(r.date) FROM receipts r WHERE r.loan_id = loans.id AND r.voided = 0 AND r.kind = 'INSTALMENT'), start)"""

        /**
         * To change the database in an app update: raise VERSION and add the next
         * entry here, e.g. 5 to listOf("ALTER TABLE customers ADD COLUMN email TEXT NOT NULL DEFAULT ''").
         * Never edit an entry that has shipped. Installed phones run only the new
         * ones, so everybody's records carry over.
         */
        val MIGRATIONS: Map<Int, List<String>> = mapOf(
            1 to listOf(
                """CREATE TABLE customers(id TEXT PRIMARY KEY, code TEXT NOT NULL, name TEXT NOT NULL, phone TEXT NOT NULL DEFAULT '',
                   area TEXT NOT NULL DEFAULT '', address TEXT NOT NULL DEFAULT '', notes TEXT NOT NULL DEFAULT '',
                   aadhaar_enc TEXT NOT NULL DEFAULT '', aadhaar_last4 TEXT NOT NULL DEFAULT '', photo_id TEXT NOT NULL DEFAULT '',
                   created_at INTEGER NOT NULL, deleted INTEGER NOT NULL DEFAULT 0)""",
                """CREATE TABLE loans(id TEXT PRIMARY KEY, code TEXT NOT NULL, customer_id TEXT NOT NULL REFERENCES customers(id), type TEXT NOT NULL,
                   principal INTEGER NOT NULL, start TEXT NOT NULL, count INTEGER NOT NULL DEFAULT 0, instalment INTEGER NOT NULL DEFAULT 0,
                   total INTEGER NOT NULL DEFAULT 0, rate REAL NOT NULL DEFAULT 0, due_date TEXT, fee INTEGER NOT NULL DEFAULT 0,
                   skip_sundays INTEGER NOT NULL DEFAULT 0, penalty INTEGER NOT NULL DEFAULT 0, notes TEXT NOT NULL DEFAULT '', closed_on TEXT,
                   discount INTEGER NOT NULL DEFAULT 0, closing_interest INTEGER NOT NULL DEFAULT 0, reminded_at INTEGER NOT NULL DEFAULT 0,
                   created_at INTEGER NOT NULL, deleted INTEGER NOT NULL DEFAULT 0)""",
                """CREATE TABLE receipts(id TEXT PRIMARY KEY, code TEXT NOT NULL, loan_id TEXT NOT NULL REFERENCES loans(id), customer_id TEXT NOT NULL,
                   amount INTEGER NOT NULL, kind TEXT NOT NULL, mode TEXT NOT NULL, date TEXT NOT NULL, collector TEXT NOT NULL DEFAULT '',
                   note TEXT NOT NULL DEFAULT '', voided INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL)""",
                "CREATE TABLE collectors(id TEXT PRIMARY KEY, name TEXT NOT NULL, phone TEXT NOT NULL DEFAULT '', active INTEGER NOT NULL DEFAULT 1)",
                """CREATE TABLE attachments(id TEXT PRIMARY KEY, owner_id TEXT NOT NULL, name TEXT NOT NULL, mime TEXT NOT NULL,
                   size INTEGER NOT NULL, created_at INTEGER NOT NULL)""",
                "CREATE TABLE counters(name TEXT PRIMARY KEY, value INTEGER NOT NULL)",
                "CREATE INDEX idx_loans_customer ON loans(customer_id)",
                "CREATE INDEX idx_receipts_loan ON receipts(loan_id)",
                "CREATE INDEX idx_attachments_owner ON attachments(owner_id)",
            ),
            // 1.1.0 added the payment mode OTHER. No table changes, but an older app
            // could not read it, and this number makes it refuse such a backup.
            2 to emptyList(),
            3 to listOf("ALTER TABLE customers ADD COLUMN father TEXT NOT NULL DEFAULT ''"),
            4 to listOf("ALTER TABLE loans ADD COLUMN from_start INTEGER NOT NULL DEFAULT 0", DAILY_FROM_START),
        )
    }

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)
    override fun onCreate(db: SQLiteDatabase) = onUpgrade(db, 0, VERSION)
    override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) {
        for (v in from + 1..to) MIGRATIONS.getValue(v).forEach(db::execSQL)
    }
}
