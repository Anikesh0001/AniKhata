package com.anikesh.anikhata

import android.graphics.Bitmap
import android.graphics.Canvas
import com.anikesh.anikhata.core.*
import com.anikesh.anikhata.data.*
import com.anikesh.anikhata.export.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.LocalDate
import javax.crypto.spec.SecretKeySpec

object Fixture {
    fun key(n: Int) { Crypto.fieldKey = { SecretKeySpec(ByteArray(32) { n.toByte() }, "AES") } }
    const val AADHAAR = "999941057058" // UIDAI's published test number
    fun rs(n: Long) = n * 100

    /** A small book with one of everything. */
    fun fill(repo: Repo, today: LocalDate = LocalDate.now()) {
        val sunita = repo.saveCustomer(Customer("", "", "Sunita Devi", "9876543210", "Gandhi Nagar", "12, Station Road", "Tailoring shop"), AADHAAR)
        val ramesh = repo.saveCustomer(Customer("", "", "Ramesh Kumar", "9812345678", "Main Bazaar"), null)
        val imran = repo.saveCustomer(Customer("", "", "Imran Sheikh", "9900112233", "Station Area"), null)
        repo.saveCustomer(Customer("", "", "Lakshmi", area = "Gandhi Nagar"), null)
        repo.saveCollector(Collector("", "Vijay", "", true))
        val a = repo.saveLoan(Loan("", "", sunita.id, LoanType.DAILY, rs(10000), today.minusDays(20), count = 100, instalment = rs(120), total = rs(12000), penalty = rs(10), fee = rs(200)))
        for (i in 1..16) repo.saveReceipt(Receipt("", "", a.id, sunita.id, rs(120), ReceiptKind.INSTALMENT, if (i % 3 == 0) PayMode.UPI else PayMode.CASH, today.minusDays(20L - i), if (i % 4 == 0) "Vijay" else "Anikesh"))
        val b = repo.saveLoan(Loan("", "", ramesh.id, LoanType.INTEREST_ONLY, rs(50000), today.minusMonths(3), rate = 2.0))
        repo.saveReceipt(Receipt("", "", b.id, ramesh.id, rs(1000), ReceiptKind.INTEREST, PayMode.BANK, today.minusMonths(2), "Anikesh"))
        repo.saveReceipt(Receipt("", "", b.id, ramesh.id, rs(1000), ReceiptKind.INTEREST, PayMode.UPI, today, "Anikesh"))
        repo.saveLoan(Loan("", "", imran.id, LoanType.WEEKLY, rs(6000), today, count = 12, instalment = rs(550), total = rs(6600)))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DataTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val repo get() = App.repo

    @Before fun setUp() { Fixture.key(1); App.prefs.ownerName = "Anikesh"; App.prefs.business = "Anikesh Finance"; App.prefs.phone = "9000000001"; App.prefs.footer = "Thank you" }

    @Test fun aadhaarIsEncryptedInTheDatabaseFile() {
        Fixture.fill(repo)
        val c = repo.customers().first { it.name == "Sunita Devi" }
        assertEquals("7058", c.aadhaarLast4)
        assertEquals(Fixture.AADHAAR, Crypto.decrypt(c.aadhaarEnc))
        repo.close()
        context.getDatabasePath("anikhata.db").parentFile!!.listFiles()!!.forEach {
            assertFalse(it.name, String(it.readBytes(), Charsets.ISO_8859_1).contains(Fixture.AADHAAR))
        }
        // Editing something else keeps the number; empty removes it.
        assertEquals(c.aadhaarEnc, repo.saveCustomer(c.copy(area = "X"), null).aadhaarEnc)
        assertEquals("", repo.saveCustomer(c, "").aadhaarLast4)
    }

    @Test fun editingAnOldPaymentMovesTheBalance() {
        Fixture.fill(repo)
        val loan = repo.loans().first { it.type == LoanType.DAILY }
        val r = repo.receiptsOfLoan(loan.id).last()
        val before = repo.book().state(loan)
        repo.saveReceipt(r.copy(amount = r.amount - 5000, date = r.date.plusDays(1)))
        val after = repo.book().state(loan)
        assertEquals(before.balance + 5000, after.balance)
        assertEquals(before.missed + 16, after.missed) // short from then on, so every later day counts
        repo.voidReceipt(r.id)
        assertEquals(before.balance + r.amount, repo.book().state(loan).balance)
    }

    @Test fun closeAndReopen() {
        Fixture.fill(repo)
        val today = LocalDate.now()
        val loan = repo.loans().first { it.type == LoanType.INTEREST_ONLY }
        assertThrows(IllegalStateException::class.java) { repo.closeLoan(loan, today.minusDays(5), false, 0, PayMode.CASH, "") }
        val due = repo.book().state(loan).toClose
        repo.closeLoan(loan, today, true, due - 10000, PayMode.CASH, "Anikesh")
        val closed = repo.loan(loan.id)!!
        assertEquals(10000 + closed.closingInterest, closed.discount)
        assertEquals(0, repo.book().state(closed).toClose)
        repo.reopenLoan(loan.id)
        // The extra days' interest stays collected, so that much more principal is open again.
        assertEquals(10000 + closed.closingInterest, repo.book().state(repo.loan(loan.id)!!).toClose)
    }

    @Test fun deletingACustomerErasesIdentityAndFiles() {
        val c = repo.saveCustomer(Customer("", "", "Temp"), Fixture.AADHAAR)
        val f = repo.addAttachment(c.id, "id.jpg", "image/jpeg", ByteArrayInputStream(ByteArray(10)))
        assertTrue(repo.file(f.id).exists())
        repo.deleteCustomer(c.id)
        assertFalse(repo.file(f.id).exists()); assertTrue(repo.customers().isEmpty()); assertEquals("", repo.customer(c.id)!!.aadhaarEnc)
        Fixture.fill(repo)
        assertThrows(IllegalStateException::class.java) { repo.deleteCustomer(repo.customers().first { it.name == "Imran Sheikh" }.id) }
    }

    @Test fun backupMovesTheBookToAnotherPhone() {
        Fixture.fill(repo)
        val c = repo.customers().first { it.name == "Sunita Devi" }
        val photo = ByteArray(700_000) { (it * 31).toByte() } // spans several encrypted chunks
        val a = repo.addAttachment(c.id, "shop.jpg", "image/jpeg", ByteArrayInputStream(photo))
        val before = repo.book()
        val out = ByteArrayOutputStream()
        Backup(context, repo, App.prefs).write(out, "correct horse")
        val file = out.toByteArray()
        assertFalse(String(file, Charsets.ISO_8859_1).contains("Sunita"))

        // The other phone: another key, other data already in it.
        Fixture.key(2)
        val other = Repo(context, "other.db")
        other.attachmentDir.listFiles()!!.forEach { it.delete() }
        other.saveCustomer(Customer("", "", "Existing"), null)
        App.prefs.business = "Changed"
        val b = Backup(context, other, App.prefs)

        assertThrows(Crypto.WrongPassword::class.java) { b.restore(ByteArrayInputStream(file), "wrong") }
        assertThrows(IOException::class.java) { b.restore(ByteArrayInputStream(file.copyOf(file.size - 20)), "correct horse") }
        assertThrows(IOException::class.java) { b.restore(ByteArrayInputStream(file.clone().also { it[file.size / 2] = (it[file.size / 2] + 1).toByte() }), "correct horse") }
        assertThrows(Crypto.NotABackup::class.java) { b.restore(ByteArrayInputStream("hello, not a backup".toByteArray()), "x") }
        assertEquals("failed restores change nothing", listOf("Existing"), other.customers().map { it.name })

        b.restore(ByteArrayInputStream(file), "correct horse")
        val after = other.book()
        assertEquals(before.loans, after.loans); assertEquals(before.receipts, after.receipts); assertEquals(before.states, after.states)
        assertEquals(before.customers.map { it.copy(aadhaarEnc = "") }, after.customers.map { it.copy(aadhaarEnc = "") })
        assertEquals(Fixture.AADHAAR, Crypto.decrypt(other.customer(c.id)!!.aadhaarEnc))
        assertArrayEquals(photo, other.file(a.id).readBytes())
        assertEquals("Anikesh Finance", App.prefs.business)
        assertEquals("codes carry on", "C-0005", other.saveCustomer(Customer("", "", "Next"), null).code)
    }

    @Test fun updatingFromVersion1KeepsEveryRecord() {
        // A database exactly as 1.0.x made it.
        val file = context.getDatabasePath("old.db").apply { parentFile!!.mkdirs() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            Db.MIGRATIONS.getValue(1).forEach(db::execSQL); db.version = 1
            db.execSQL("INSERT INTO customers(id, code, name, created_at) VALUES ('c', 'C-0001', 'Old', 1)")
            db.execSQL("INSERT INTO loans(id, code, customer_id, type, principal, start, created_at) VALUES ('l', 'L-0001', 'c', 'INTEREST_ONLY', 5000, '2026-01-01', 1)")
        }
        val r = Repo(context, "old.db")
        assertEquals("Old", r.customers().single().name); assertEquals(5000, r.loans().single().principal); assertEquals(Db.VERSION, r.db.version)
        r.saveReceipt(Receipt("", "", "l", "c", 100, ReceiptKind.PRINCIPAL, PayMode.OTHER, LocalDate.now()))
        assertEquals(PayMode.OTHER, r.receipts().single().mode)
        assertEquals("", r.customers().single().father)
        assertEquals("Hari", r.saveCustomer(r.customers().single().copy(father = "Hari"), null).let { r.customer("c")!!.father })
    }

    @Test fun updatingFromVersion2KeepsEveryRecord() {
        // A database exactly as 1.1.0 made it.
        val file = context.getDatabasePath("two.db").apply { parentFile!!.mkdirs() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            (1..2).forEach { Db.MIGRATIONS.getValue(it).forEach(db::execSQL) }; db.version = 2
            db.execSQL("INSERT INTO customers(id, code, name, phone, created_at) VALUES ('c', 'C-0001', 'Old', '9876543210', 1)")
        }
        val c = Repo(context, "two.db").customers().single()
        assertEquals("Old", c.name); assertEquals("9876543210", c.phone); assertEquals("", c.father)
    }

    @Test fun runningDailyLoansMoveToTheLoanDate() {
        // A database exactly as 1.3.0 made it.
        val file = context.getDatabasePath("three.db").apply { parentFile!!.mkdirs() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            (1..3).forEach { Db.MIGRATIONS.getValue(it).forEach(db::execSQL) }; db.version = 3
            db.execSQL("INSERT INTO customers(id, code, name, created_at) VALUES ('c', 'C-0001', 'Old', 1)")
            fun loan(id: String, type: String = "DAILY", closed: String = "NULL") = db.execSQL("INSERT INTO loans(id, code, customer_id, type, principal, start, count, instalment, total, closed_on, created_at) VALUES ('$id', '$id', 'c', '$type', 100, '2026-01-01', 10, 20, 200, $closed, 1)")
            fun pay(loan: String, day: String, voided: Int = 0) = db.execSQL("INSERT INTO receipts(id, code, loan_id, customer_id, amount, kind, mode, date, voided, created_at) VALUES ('$loan$day', 'R', '$loan', 'c', 20, 'INSTALMENT', 'CASH', '$day', $voided, 1)")
            loan("unpaid"); loan("sameday"); pay("sameday", "2026-01-01"); pay("sameday", "2026-01-02")
            loan("nextday"); pay("nextday", "2026-01-02"); pay("nextday", "2026-01-01", voided = 1)
            loan("weekly", "WEEKLY"); loan("closed", closed = "'2026-01-20'")
        }
        val r = Repo(context, "three.db")
        assertEquals(setOf("unpaid", "sameday"), r.loans().filter { it.fromStart }.map { it.id }.toSet()); assertEquals(5, r.loans().size)
        // A backup from before the change gets the same treatment when it is restored.
        r.db.execSQL("UPDATE loans SET from_start = 0"); r.db.execSQL(Db.DAILY_FROM_START); r.changed()
        assertEquals(2, r.loans().count { it.fromStart })
    }

    @Test fun reminderText() {
        val c = Customer("", "", "Sunita Devi")
        App.prefs.upi = ""
        assertEquals("""Namaste Sunita Devi,

This is a reminder from Anikesh. Your instalment of Rs 13,400 is pending. It has been pending for 11 days.

Please pay when you can. Thank you.

Anikesh Finance
Anikesh
9000000001""", Messages.reminder(c, Fixture.rs(13400), 11, hindi = false))
        assertTrue(Messages.reminder(c, 100, 1, hindi = false).contains("pending for 1 day."))
        assertTrue(Messages.reminder(c, 100, 0, instalment = false, hindi = false).contains("Your payment of Rs 1 is due today."))
        val hi = Messages.reminder(c, Fixture.rs(13400), 11, hindi = true)
        assertTrue(hi, hi.contains("आपकी ₹13,400 की किस्त बाकी है। यह 11 दिन से बाकी है।"))
        // The message language is separate from the app's, and does not leak into it.
        assertEquals("English", t("English", "Hindi"))
        App.prefs.business = ""
        assertTrue(Messages.reminder(c, 100, 1, hindi = false).endsWith("Thank you.\n\nAnikesh\n9000000001"))
    }

    @Test fun backupGoesIntoTheChosenFolder() {
        Fixture.fill(repo)
        val dir = File(context.cacheDir, "folder").apply { mkdirs() }
        FolderProvider.dir = dir
        val info = android.content.pm.ProviderInfo().apply {
            authority = "test.folders"; exported = true; grantUriPermissions = true
            readPermission = "android.permission.MANAGE_DOCUMENTS"; writePermission = "android.permission.MANAGE_DOCUMENTS"
        }
        org.robolectric.Robolectric.buildContentProvider(FolderProvider::class.java).create(info)
        val tree = android.provider.DocumentsContract.buildTreeDocumentUri("test.folders", "root")
        val b = Backup(context, repo, App.prefs)
        assertEquals("Backups/AniKhata", b.folderName(android.provider.DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:Backups/AniKhata")))
        b.writeToFolder(tree, "AniKhata-test.akb", "correct horse")
        val made = File(dir, "AniKhata-test.akb")
        val other = Repo(context, "folder-copy.db")
        Backup(context, other, App.prefs).restore(made.inputStream(), "correct horse")
        assertEquals(repo.customers().size, other.customers().size)
        // The folder was deleted since: a clear error, and the last backup date does not move.
        val last = App.prefs.lastBackup
        dir.deleteRecursively()
        assertThrows(Backup.FolderGone::class.java) { b.writeToFolder(tree, "x.akb", "correct horse") }
        assertEquals(last, App.prefs.lastBackup)
    }

    @Test fun pin() {
        val h = Crypto.hashPin("4821")
        assertTrue(Crypto.checkPin("4821", h)); assertFalse(Crypto.checkPin("4822", h)); assertFalse(h.contains("4821"))
    }

    @Test fun updateFeed() {
        val json = """{"tag_name":"v1.2.0","body":"New","assets":[{"name":"notes.txt","browser_download_url":"https://x/notes.txt"},{"name":"AniKhata-1.2.0.apk","browser_download_url":"https://x/a.apk"}]}"""
        assertEquals(Update("1.2.0", "https://x/a.apk", "New"), Updater.parse(json, "1.0.0"))
        assertNull(Updater.parse(json, "1.2.0"))
    }

    @Test fun documents() {
        Fixture.fill(repo)
        val book = repo.book()
        val c = book.customers.first { it.name == "Sunita Devi" }
        val loans = book.loansByCustomer.getValue(c.id)
        val out = File("screenshots").apply { mkdirs() }
        class Shots(val name: String) : Pages {
            var n = 0; lateinit var bmp: Bitmap
            override fun begin(number: Int): Canvas { n = number; bmp = Bitmap.createBitmap(Sheet.W * 2, Sheet.H * 2, Bitmap.Config.ARGB_8888); return Canvas(bmp).apply { scale(2f, 2f) } }
            override fun end() { File(out, "$name-$n.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
        val receipts = loans.flatMap(book::receiptsOf)
        Documents.customer(Shots("pdf-statement"), c, loans, receipts, null, book.today, true)
        val all = Shots("pdf-everyone").also { Documents.everyone(it, book, null, book.today, true) }
        assertTrue(all.n >= 2)
        Documents.receipt(Shots("pdf-receipt"), c, loans[0], receipts[0], LoanEngine.balanceAfter(loans[0], receipts, receipts[0]))
        App.prefs.hindi = true
        Documents.customer(Shots("pdf-statement-hindi"), c, loans, receipts, book.today.minusDays(7), book.today, false)
        App.prefs.hindi = false

        val csv = CsvFiles.customer(c, loans, receipts, null, book.today)
        val last = csv.trim().lines().last().split(",").last()
        assertEquals("the last balance is what the app shows", Money.plain(book.owes(c.id)), last)
        val everything = listOf(CsvFiles.customers(book), CsvFiles.loans(book), CsvFiles.receipts(book), CsvFiles.everyone(book, null, book.today))
        everything.forEach { assertFalse("full Aadhaar is never exported", it.contains(Fixture.AADHAAR)) }
        assertEquals(book.receipts.size + 1, everything[2].trim().lines().size)
        assertTrue(Messages.receipt(c, loans[0], receipts[0], 0).contains("Anikesh Finance"))
    }
}

/** Stands in for the phone's storage app: one folder, real files. */
class FolderProvider : android.provider.DocumentsProvider() {
    companion object { lateinit var dir: File }
    private fun file(id: String) = if (id == "root") dir else File(dir, id)
    override fun onCreate() = true
    override fun queryRoots(p: Array<out String>?) = android.database.MatrixCursor(arrayOf("root_id"))
    override fun queryDocument(id: String, p: Array<out String>?) = android.database.MatrixCursor(arrayOf("_display_name")).apply { addRow(arrayOf(if (id == "root") "My backups" else id)) }
    override fun queryChildDocuments(id: String, p: Array<out String>?, s: String?) = android.database.MatrixCursor(arrayOf("_display_name"))
    override fun isChildDocument(parent: String, id: String) = true
    override fun createDocument(parent: String, mime: String, name: String): String {
        if (!file(parent).isDirectory) throw java.io.FileNotFoundException(parent)
        File(dir, name).createNewFile(); return name
    }
    override fun deleteDocument(id: String) { file(id).delete() }
    override fun openDocument(id: String, mode: String, s: android.os.CancellationSignal?): android.os.ParcelFileDescriptor =
        android.os.ParcelFileDescriptor.open(file(id), android.os.ParcelFileDescriptor.parseMode(mode))
}
