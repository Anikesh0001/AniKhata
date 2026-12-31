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
class ReportScreensTest : ScreenHarness() {
    @Test fun numbersOnDayBookAndReports() {
        start(); see("Collected ₹1,000 of ₹2,480 due today"); shot("22-daybook-progress")
        tap("Reports"); tap("All time"); see("(3 loans)"); see("Average payment"); see("Lowest:"); see("By customer")
        rule.onNode(hasText("By customer", substring = true)).performScrollTo(); shot("23-by-customer")
        see("Interest ₹2,000 · left ₹51,000"); see("4 payments"); see("Paid, of all that fell due")
        rule.onNode(hasText("Over time")).performScrollTo(); tap("Interest"); see("Highest:"); shot("24-interest-trend")
        tap("All payments"); see("R-0018"); type("Search name, receipt or amount", "ramesh"); shot("25-all-payments")
        rule.onAllNodesWithText("Sunita Devi").assertCountEquals(0)
        type("Search name, receipt or amount", "zzz"); see("No payment matches")
    }

    @Test fun loanPreviewOtherModeAndChangePin() {
        start(); tap("Customers"); tap("Imran Sheikh"); tap("Give loan")
        type("Amount given", "10000"); type("How many days", "100"); type("Total to pay", "12000")
        tap("Add fee, penalty or notes"); type("Processing fee", "200"); see("about 6% per month"); see("₹9,800"); shot("26-loan-preview")
        icon("Back"); rule.onAllNodes(hasText("Weekly", substring = true) and hasClickAction()).onFirst().performClick()
        tap("Receive payment"); tap("Other"); tap("Save ₹550"); see("Balance after this")
        assertEquals(PayMode.OTHER, repo.receipts().first().mode)
        icon("Back"); icon("Back"); icon("Back")
        rule.runOnUiThread { App.prefs.pinHash = Crypto.hashPin("1234") }
        tap("Settings"); tap("Security"); tap("Change PIN")
        fun pin(s: String) = s.forEach { d -> rule.onNode(hasText("$d") and hasClickAction()).performClick() }
        see("Enter your current PIN"); pin("9999"); see("Wrong PIN"); pin("1234"); see("Choose a 4 digit PIN"); pin("5678"); see("once more"); pin("5678"); see("Change PIN")
        rule.waitUntil(10_000) { Crypto.checkPin("5678", App.prefs.pinHash) }
    }
}
