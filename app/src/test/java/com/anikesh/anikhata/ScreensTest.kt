package com.anikesh.anikhata

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.anikesh.anikhata.core.*
import com.anikesh.anikhata.data.Crypto
import com.anikesh.anikhata.ui.Lock
import com.anikesh.anikhata.ui.MainActivity
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** Drives the real activity: taps, typing, saving, and a picture of each screen in app/screenshots. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h851dp-420dpi")
abstract class ScreenHarness {
    protected val rule = createAndroidComposeRule<MainActivity>()
    private val before = object : ExternalResource() {
        override fun before() { Fixture.key(1); Lock.locked = false }
    }
    @get:Rule val chain: RuleChain = RuleChain.outerRule(before).around(rule)
    protected val repo get() = App.repo

    protected fun shot(name: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(Canvas(b)) }
        File("screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    protected fun see(text: String) = rule.waitUntilAtLeastOneExists(hasText(text, substring = true), 15_000)
    protected fun tap(text: String) { see(text); rule.onAllNodes(hasText(text) and hasClickAction()).onFirst().apply { runCatching { performScrollTo() } }.performClick(); rule.waitForIdle() }
    protected fun icon(desc: String) { rule.waitUntilAtLeastOneExists(hasContentDescription(desc), 15_000); rule.onAllNodesWithContentDescription(desc).onFirst().performClick(); rule.waitForIdle() }
    protected fun type(label: String, text: String) { see(label); rule.onAllNodes(hasText(label) and hasSetTextAction()).onFirst().apply { runCatching { performScrollTo() } }.performTextReplacement(text); rule.waitForIdle() }
    protected fun start(fill: Boolean = true) {
        if (fill) Fixture.fill(repo)
        rule.runOnUiThread { App.prefs.business = "Anikesh Finance"; App.prefs.upi = "anikesh@upi"; App.prefs.phone = "9000000001"; App.prefs.ownerName = "Anikesh" }
        see("Still to receive")
    }
    protected fun sent(): Intent = shadowOf(rule.activity.application).nextStartedActivity ?: shadowOf(rule.activity).nextStartedActivity
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h851dp-420dpi")
class ScreensTest : ScreenHarness() {
    @Test fun firstRunToFirstPayment() {
        see("Start my book"); shot("01-welcome")
        type("Your name", "Anikesh"); tap("Start my book"); see("Enter a 10 digit mobile number"); assertEquals("", App.prefs.ownerName)
        type("Your mobile", "90000 00001"); tap("Start my book")
        tap("New customer"); type("Name", "Meena"); tap("Save customer"); see("Enter a 10 digit mobile number"); assertEquals(0, repo.customers().size)
        type("Mobile", "12345"); type("Aadhaar number (optional)", "999941057059")
        tap("Save customer"); see("not a valid Aadhaar"); shot("02-customer-errors")
        assertEquals(0, repo.customers().size)
        type("Mobile", "+91 98765 43210"); type("Aadhaar number (optional)", ""); tap("Save customer")
        see("Balance to pay"); assertEquals("", repo.customers().single().aadhaarLast4)
        icon("Edit"); type("Aadhaar number (optional)", Fixture.AADHAAR); tap("Save customer"); see("XXXX XXXX 7058")
        assertEquals("9876543210", repo.customers().single().phone)
        tap("Give loan"); tap("Save loan"); see("Enter the amount given")
        type("Amount given", "10000"); type("How many days", "100"); type("Total to pay", "12000")
        see("100 × ₹120"); shot("03-loan-form"); tap("Save loan")
        tap("Receive payment"); see("Save ₹120")
        type("Amount received", "99999"); see("Only ₹12,000 is left"); type("Amount received", "500"); tap("Save ₹500")
        see("Balance after this"); shot("04-receipt")
        val r = repo.receipts().single()
        assertEquals(50000L, r.amount); assertEquals(LocalDate.now(), r.date)
        tap("WhatsApp"); sent().let { assertEquals("wa.me", it.data!!.host); assertTrue(it.data!!.getQueryParameter("text")!!.contains("Rs 500 (Instalment, Cash)")) }
        tap("SMS"); sent().let { assertEquals("smsto:+919876543210", it.dataString); assertTrue(it.getStringExtra("sms_body")!!.contains("Rs 11,500")) }
        icon("Edit"); type("Amount received", "600"); tap("Save ₹600"); see("₹600")
        assertEquals(60000L, repo.receipts().single().amount)
        tap("Cancel this receipt"); tap("Cancel receipt"); see("Cancelled receipt"); assertTrue(repo.receipts().single().voided)
    }

    @Test fun dayBookAndPastDates() {
        start(); see("Collect today"); shot("05-daybook")
        repeat(4) { icon("Day before") }
        val day = LocalDate.now().minusDays(4)
        see("Sunita Devi"); shot("06-daybook-past")
        rule.onAllNodes(hasText("Sunita Devi") and hasClickAction()).onFirst().performClick()
        icon("Edit"); see("Paid earlier?"); shot("07-edit-old-payment")
        rule.onNodeWithContentDescription("Date received").performScrollTo().performClick()
        see("Set date"); tap("Cancel")
        type("Amount received", "100"); tap("Save ₹100"); see("Balance after this")
        assertEquals(10000L, repo.receipts().single { it.date == day }.amount)
    }

    @Test fun loansCloseAndReports() {
        start(); tap("Customers"); see("Lakshmi"); shot("08-customers")
        type("Search name, mobile or area", "ramesh"); tap("Ramesh Kumar"); see("Payments"); shot("09-customer")
        rule.onAllNodes(hasText("Flexible", substring = true) and hasClickAction()).onFirst().performClick()
        see("Interest due"); shot("10-loan")
        icon("More"); tap("Close loan"); see("Total due"); type("Amount received now", "50000"); see("discount"); shot("11-close")
        tap("Receive ₹50,000 and close"); see("Closed on")
        assertNotNull(repo.loans().single { it.type == LoanType.INTEREST_ONLY }.closedOn)
        icon("Back"); icon("Back"); tap("Reports"); see("Earned"); shot("12-reports")
        tap("All time"); see("As of today"); shot("13-reports-all")
    }

    @Test fun remindersAndExport() {
        start(); tap("Reminders (2)"); see("You press send"); shot("14-reminders")
        tap("SMS"); val i = sent(); assertTrue(i.getStringExtra("sms_body")!!.contains("anikesh@upi")); see("Reminded today")
        icon("Back"); tap("Settings"); see("Backup and restore"); shot("15-settings")
        tap("Export"); see("Every customer in one file"); shot("16-export")
        tap("Excel (CSV)"); tap("Share")
        rule.waitUntil(15_000) { File(rule.activity.cacheDir, "exports").listFiles().orEmpty().any { it.name.endsWith(".csv") && it.length() > 100 } }
    }

    @Test fun pinLockAndSettings() {
        start(); tap("Settings"); tap("Security"); tap("Lock with a PIN")
        fun pin(s: String) = s.forEach { d -> rule.onNode(hasText("$d") and hasClickAction()).performClick() }
        see("Choose a 4 digit PIN"); pin("4821"); see("once more"); pin("4821"); see("Lock now")
        assertTrue(Crypto.checkPin("4821", App.prefs.pinHash))
        tap("Lock now"); see("Enter your PIN"); shot("17-lock"); pin("1111"); see("Wrong PIN")
        repeat(4) { n -> rule.waitUntil(10_000) { App.prefs.pinFails == n + 1L }; rule.waitForIdle(); pin("1111") }
        see("Too many wrong tries")
        rule.runOnUiThread { App.prefs.pinWaitUntil = 0 }
        rule.waitUntil(10_000) { runCatching { rule.onNode(hasText("4") and hasClickAction()).assertIsEnabled() }.isSuccess }
        pin("4821"); see("Lock now")
        icon("Back"); tap("Backup and restore"); see("Choose backup file"); shot("18-backup"); icon("Back")
        tap("Collectors"); see("Vijay"); icon("Back"); tap("Profile"); type("UPI ID", "bad"); see("name@bank"); icon("Back")
    }

    @Test fun hindiAndDark() {
        start(); rule.runOnUiThread { App.prefs.hindi = true; App.prefs.theme = "dark" }
        see("लेना बाकी"); shot("19-daybook-hindi-dark")
        tap("ग्राहक"); tap("Sunita Devi"); see("आधार"); shot("20-customer-hindi-dark")
    }

    @Test fun photosAndDocuments() {
        start()
        val c = repo.customers().first { it.name == "Sunita Devi" }
        val f = File(rule.activity.cacheDir, "p.jpg")
        Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF7A9E87.toInt()) }.let { b -> f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
        repo.addAttachment(c.id, "Aadhaar card.jpg", "image/jpeg", f.inputStream()); repo.addAttachment(c.id, "Agreement.pdf", "application/pdf", "x".byteInputStream())
        tap("Customers"); tap("Sunita Devi"); tap("Aadhaar card.jpg"); tap("Use as customer photo")
        assertNotEquals("", repo.customer(c.id)!!.photoId)
        // The green test photo replaces the initial in the round picture at the top.
        rule.onNodeWithText("Balance to pay").performScrollTo()
        rule.waitUntil(15_000) {
            val v = rule.activity.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { v.draw(Canvas(b)) }
            val p = b.getPixel(126, 230)
            android.graphics.Color.green(p) > android.graphics.Color.red(p) + 20
        }
        rule.onNodeWithText("Agreement.pdf").performScrollTo(); shot("21-files")
        tap("Agreement.pdf"); tap("Delete"); tap("Delete")
        assertEquals(1, repo.attachments(c.id).size); assertEquals(1, repo.attachmentDir.listFiles()!!.size)
    }
}
