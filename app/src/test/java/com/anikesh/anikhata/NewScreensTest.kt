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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h851dp-420dpi")
class NewScreensTest : ScreenHarness() {
    @Test fun searchAndRemindersOnTheDayBook() {
        start(); see("Reminders (2)"); see("Search customer"); shot("30-daybook")
        type("Search customer", "imran"); see("Imran Sheikh"); shot("31-daybook-search")
        rule.onAllNodesWithText("Sunita Devi").assertCountEquals(0)
        type("Search customer", "zzz"); see("Nobody matches"); icon("Clear search"); see("Collect today")
        type("Search customer", "sunita"); rule.onAllNodes(hasText("Sunita Devi") and hasClickAction()).onFirst().performClick()
        see("Balance to pay"); see("Send reminder"); shot("32-customer-reminder")
        icon("Back"); icon("Clear search"); tap("Reminders (2)"); see("Message language"); shot("33-reminders")
        tap("WhatsApp"); sent().data!!.getQueryParameter("text")!!.let { assertTrue(it, it.startsWith("Namaste Sunita Devi,\n\nThis is a reminder from Anikesh.")); assertTrue(it, it.endsWith("Anikesh\n9000000001")) }
        tap("हिन्दी"); tap("SMS"); sent().getStringExtra("sms_body")!!.let { assertTrue(it, it.startsWith("नमस्ते Sunita Devi जी")); assertFalse(it, it.contains("reminder")) }
        see("Reminders") // the app itself stays in English
        icon("Back"); tap("Customers"); tap("Sunita Devi")
        rule.onAllNodes(hasText("R-0016") and hasClickAction()).onFirst().performScrollTo().performClick()
        see("Balance after this"); shot("34-receipt-language")
        tap("SMS"); sent().getStringExtra("sms_body")!!.let { assertTrue(it, it.contains("आपका भुगतान मिल गया है")); assertTrue(it, it.contains("किस्त")) }
        tap("English"); tap("SMS"); sent().getStringExtra("sms_body")!!.let { assertTrue(it, it.contains("We have received your payment")) }
    }

    @Test fun anOldBookIsAskedForTheOwnersMobileOnce() {
        Fixture.fill(repo); rule.runOnUiThread { App.prefs.ownerName = "Anikesh" }
        see("Add your mobile number"); shot("39-add-mobile"); tap("Save"); see("Enter a 10 digit mobile number")
        type("Your mobile", "9000000001"); tap("Save"); see("Still to receive")
        assertEquals("9000000001", App.prefs.phone); assertEquals(4, repo.customers().size)
    }

    @Test fun fatherAndPhotoOnTheForm() {
        start(); tap("Customers"); tap("Sunita Devi"); icon("Edit"); see("Customer photo"); see("Father's or husband's name")
        type("Father's or husband's name", "Mohan Lal"); tap("Gallery")
        val f = File(rule.activity.cacheDir, "pick.jpg")
        Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF7A9E87.toInt()) }.let { b -> f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
        val asked = shadowOf(rule.activity).nextStartedActivityForResult
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(asked.intent, android.app.Activity.RESULT_OK, Intent().setData(android.net.Uri.fromFile(f))) }
        see("Remove photo")
        // The picked photo itself shows in the form, before anything is saved.
        rule.waitUntil(15_000) {
            val v = rule.activity.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { v.draw(Canvas(b)) }
            val p = b.getPixel(147, 300)
            android.graphics.Color.green(p) > android.graphics.Color.red(p) + 20
        }
        shot("35-customer-form"); tap("Save customer"); see("Mohan Lal"); shot("36-customer")
        val c = repo.customers().first { it.name == "Sunita Devi" }
        assertEquals("Mohan Lal", c.father); assertEquals("7058", c.aadhaarLast4)
        val pic = android.graphics.BitmapFactory.decodeFile(repo.file(c.photoId).path)
        assertTrue("${pic.width}", pic.width in 500..1600)
        icon("Edit"); tap("Remove photo"); tap("Save customer"); see("Mohan Lal")
        assertEquals("", repo.customer(c.id)!!.photoId)
    }

    @Test fun aLumpPaymentGoesToEachSkippedDay() {
        start(); see("Collect today")
        rule.onAllNodes(hasText("Sunita Devi") and hasClickAction()).onFirst().performScrollTo().performClick()
        val today = LocalDate.now()
        type("Amount received", "360"); see("Goes to these dates"); shot("40-lump-preview")
        tap("Save ₹360"); see("Balance after this"); see("Goes to these dates"); shot("41-lump-receipt")
        val r = repo.receipts().first { it.amount == 36000L }
        assertEquals("the cash stays on the day it came", today, r.date)
        assertEquals(listOf(3L, 2L, 1L).map { today.minusDays(it) }, LoanEngine.covers(repo.loan(r.loanId)!!, repo.receiptsOfLoan(r.loanId), r.id).map { it.date })
        tap("SMS"); sent().getStringExtra("sms_body")!!.let { assertTrue(it, it.contains("Paid for: ") && it.contains("(3 instalments)")) }
        tap("Open loan L-0001"); see("Day by day"); see("Paid late, on"); see("Due today")
        rule.onNodeWithText("Day by day").performScrollTo(); shot("42-day-by-day")
        rule.onAllNodesWithText("Not paid").assertCountEquals(0)
    }

    @Test fun payingDoubleOnTheLoanDateIsTodayAndTomorrow() {
        start(); tap("Customers"); tap("Imran Sheikh"); tap("Give loan")
        type("Amount given", "18000"); type("How many days", "100"); type("Each instalment", "200")
        see("Same day as the loan"); rule.onAllNodesWithText("Skip Sundays").assertCountEquals(0); rule.onNode(hasText("First instalment")).performScrollTo(); shot("43-first-instalment"); tap("Save loan")
        tap("Receive payment"); see("Save ₹200"); type("Amount received", "400"); see("Goes to these dates"); tap("Save ₹400"); see("Balance after this")
        val r = repo.receipts().first { it.amount == 40000L }
        assertEquals(listOf(LocalDate.now(), LocalDate.now().plusDays(1)), LoanEngine.covers(repo.loan(r.loanId)!!, repo.receiptsOfLoan(r.loanId), r.id).map { it.date })
        icon("Back"); icon("Edit"); see("First instalment"); tap("Next day"); tap("Save loan"); see("Day by day")
        assertFalse(repo.loan(r.loanId)!!.fromStart)
        // An older loan with Sundays off keeps its dates until the switch is turned off.
        repo.saveLoan(repo.loan(r.loanId)!!.copy(skipSundays = true)); icon("Edit"); tap("Skip Sundays"); tap("Save loan"); see("Day by day")
        assertFalse(repo.loan(r.loanId)!!.skipSundays)
    }

    @Test fun backupSaysWhatIsMissingAndTakesAFolder() {
        start(); tap("Settings"); tap("Backup and restore"); tap("Save backup"); see("at least 8 characters")
        type("Backup password", "correct horse"); tap("Save backup"); see("in both boxes")
        type("Same password again", "correct horse"); see("Choose a folder first"); shot("37-backup")
        tap("Where backups are saved on this phone or SD card")
        val asked = shadowOf(rule.activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, asked.intent.action)
        val tree = android.provider.DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:Backups/AniKhata")
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(asked.intent, android.app.Activity.RESULT_OK, Intent().setData(tree)) }
        see("Backups/AniKhata"); shot("38-backup-folder")
        assertEquals(tree.toString(), App.prefs.backupFolder)
        // No such folder in this test phone, so saving has to say so and not claim a backup.
        tap("Save backup")
        rule.waitUntil(15_000) { org.robolectric.shadows.ShadowToast.getTextOfLatestToast()?.contains("Choose the folder again") == true }
        assertEquals(0L, App.prefs.lastBackup)
    }
}
