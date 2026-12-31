package com.anikesh.anikhata

import com.anikesh.anikhata.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.random.Random

class CoreTest {
    private val jan1: LocalDate = LocalDate.of(2026, 1, 1) // a Thursday
    private fun rs(n: Long) = n * 100
    private fun receipt(loan: Loan, amount: Long, date: LocalDate, kind: ReceiptKind = ReceiptKind.INSTALMENT, id: String = "$date$amount$kind") =
        Receipt(id, "R", loan.id, loan.customerId, amount, kind, PayMode.CASH, date)

    private val daily = Loan("l", "L1", "c", LoanType.DAILY, rs(10000), jan1, count = 100, instalment = rs(120), total = rs(12000), penalty = rs(10))
    private val interest = Loan("i", "L2", "c", LoanType.INTEREST_ONLY, rs(50000), jan1, rate = 2.0)

    @Test fun money() {
        assertEquals("₹12,34,567", Money.format(123456700))
        assertEquals("₹999", Money.format(99900))
        assertEquals("-₹1,000.05", Money.format(-100005))
        assertEquals(125050L, Money.parse("1,250.50"))
        assertEquals(500000L, Money.parse("5e3"))
        assertNull(Money.parse("1.234")); assertNull(Money.parse("-5")); assertNull(Money.parse("abc"))
        assertEquals("1000", Money.plain(100000)); assertEquals("0.05", Money.plain(5))
    }

    @Test fun terms() {
        assertEquals(Terms(100, rs(120), rs(12000)), LoanEngine.resolveTerms(100, rs(120), null))
        assertEquals(Terms(3, rs(334), rs(1000)), LoanEngine.resolveTerms(3, null, rs(1000)))
        assertNull(LoanEngine.resolveTerms(0, rs(1), null))
        assertNull("instalments that do not reach the total", LoanEngine.resolveTerms(10, rs(50), rs(1000)))
    }

    @Test fun scheduleAddsUpAndSkipsSundays() {
        val loan = daily.copy(count = 30, instalment = rs(34), total = rs(1000), principal = rs(900), skipSundays = true)
        val s = LoanEngine.schedule(loan)
        assertEquals(30, s.size)
        assertEquals(rs(1000), s.sumOf { it.amount })
        assertTrue(s.none { it.date.dayOfWeek == DayOfWeek.SUNDAY })
        assertEquals(30, s.map { it.date }.toSet().size)
        // End of month does not slide: 31 Jan -> 28 Feb -> 31 Mar
        val m = LoanEngine.schedule(daily.copy(type = LoanType.MONTHLY, start = LocalDate.of(2026, 1, 31), count = 2, total = rs(240)))
        assertEquals(listOf(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31)), m.map { it.date })
    }

    @Test fun overdueDueTodayAndPenalty() {
        val s = LoanEngine.state(daily, listOf(receipt(daily, rs(240), jan1.plusDays(2))), jan1.plusDays(5))
        assertEquals(rs(240), s.overdue)      // days 3 and 4
        assertEquals(rs(120), s.dueToday)     // day 5
        assertEquals(2, s.daysLate)
        assertEquals(jan1.plusDays(3), s.nextDue)
        assertEquals(2, s.instalmentsPaid)
        assertEquals(3, s.missed)             // day 1 was paid a day late; days 3, 4 not at all
        assertEquals(rs(30), s.penaltyDue)
        assertEquals(rs(11760), s.balance)
    }

    @Test fun oneLumpFillsTheSkippedDays() {
        val loan = daily.copy(instalment = rs(100), total = rs(10000), principal = rs(9000), penalty = 0)
        val first = receipt(loan, rs(100), jan1.plusDays(1))
        val lump = receipt(loan, rs(300), jan1.plusDays(4), id = "lump") // days 2, 3 and 4 together
        assertEquals((2L..4L).map { Due(jan1.plusDays(it), rs(100)) }, LoanEngine.covers(loan, listOf(lump, first), "lump"))
        val s = LoanEngine.state(loan, listOf(first, lump), jan1.plusDays(4))
        assertEquals(0, s.dueNow); assertEquals(0, s.daysLate); assertEquals(4, s.instalmentsPaid)
        // Not a round number: the last day stays part paid, and the next payment finishes it first.
        val odd = lump.copy(amount = rs(250)); val next = receipt(loan, rs(100), jan1.plusDays(5), id = "next")
        val d = LoanEngine.days(loan, listOf(first, odd, next))
        assertEquals(listOf(rs(50), rs(50)), d[3].parts.map { it.second }); assertEquals(rs(50), d[4].paid); assertFalse(d[4].full)
        // A cancelled payment lets go of its days.
        assertTrue(LoanEngine.covers(loan, listOf(first, lump.copy(voided = true)), "lump").isEmpty())
    }

    @Test fun instalmentsStartOnTheLoanDate() {
        val loan = daily.copy(instalment = rs(200), total = rs(20000), principal = rs(18000), penalty = 0, fromStart = true)
        assertEquals(jan1, LoanEngine.schedule(loan).first().date); assertEquals(jan1.plusDays(99), LoanEngine.schedule(loan).last().date)
        assertEquals(rs(200), LoanEngine.state(loan, emptyList(), jan1).dueToday)
        // 400 on the loan date is today's and tomorrow's, so nothing is due until the day after.
        val two = receipt(loan, rs(400), jan1, id = "two")
        assertEquals(listOf(jan1, jan1.plusDays(1)), LoanEngine.covers(loan, listOf(two), "two").map { it.date })
        assertEquals(0, LoanEngine.state(loan, listOf(two), jan1.plusDays(1)).dueNow); assertEquals(rs(200), LoanEngine.state(loan, listOf(two), jan1.plusDays(2)).dueToday)
        // The same on any later day when nothing is behind.
        val each = (0L..4L).map { receipt(loan, rs(200), jan1.plusDays(it)) }
        assertEquals(listOf(5L, 6L).map { jan1.plusDays(it) }, LoanEngine.covers(loan, each + two.copy(date = jan1.plusDays(5)), "two").map { it.date })
        assertEquals(jan1, LoanEngine.schedule(loan.copy(type = LoanType.WEEKLY)).first().date)
        assertEquals(jan1.plusMonths(1), LoanEngine.schedule(loan.copy(type = LoanType.MONTHLY))[1].date)
        val sunday = LocalDate.of(2026, 1, 4)
        assertEquals(sunday.plusDays(1), LoanEngine.schedule(loan.copy(start = sunday, skipSundays = true)).first().date)
    }

    @Test fun payingAheadIsNotOverdue() {
        val s = LoanEngine.state(daily, listOf(receipt(daily, rs(1200), jan1)), jan1.plusDays(5))
        assertEquals(0, s.dueNow); assertEquals(0, s.missed); assertEquals(jan1.plusDays(11), s.nextDue)
    }

    @Test fun movingAnOldReceiptDateRecalculatesEverything() {
        val late = receipt(daily, rs(120), jan1.plusDays(4))
        val onTime = late.copy(date = jan1.plusDays(1))
        assertEquals(3, LoanEngine.state(daily, listOf(late), jan1.plusDays(4)).missed)
        assertEquals(2, LoanEngine.state(daily, listOf(onTime), jan1.plusDays(4)).missed)
    }

    @Test fun interestOnly() {
        val r = listOf(
            receipt(interest, rs(1000), LocalDate.of(2026, 2, 1), ReceiptKind.INTEREST),
            receipt(interest, rs(20000), LocalDate.of(2026, 2, 15), ReceiptKind.PRINCIPAL),
        )
        val s = LoanEngine.state(interest, r, LocalDate.of(2026, 4, 1))
        // Feb's interest is on 50,000 (paid down mid-month); March's on 30,000.
        assertEquals(rs(1600), s.interestDue)
        assertEquals(rs(1000), s.overdue); assertEquals(rs(600), s.dueToday)
        assertEquals(rs(30000), s.principalLeft); assertEquals(rs(31600), s.balance)
        assertEquals(rs(300), LoanEngine.state(interest, r, LocalDate.of(2026, 4, 16)).runningInterest)
    }

    @Test fun interestFreeLoanWithPromisedDate() {
        val loan = interest.copy(rate = 0.0, dueDate = jan1.plusDays(30))
        assertEquals(0, LoanEngine.state(loan, emptyList(), jan1.plusDays(29)).dueNow)
        assertEquals(rs(50000), LoanEngine.state(loan, emptyList(), jan1.plusDays(30)).dueToday)
        val s = LoanEngine.state(loan, emptyList(), jan1.plusDays(33))
        assertEquals(rs(50000), s.overdue); assertEquals(3, s.daysLate); assertEquals(rs(50000), s.balance)
    }

    /** The statement and the loan screen are computed separately, so they must always agree. */
    @Test fun ledgerAlwaysMatchesState() {
        val rnd = Random(7)
        repeat(400) { n ->
            val type = LoanType.entries[n % 4]
            val loan = if (type == LoanType.INTEREST_ONLY) interest.copy(rate = rnd.nextInt(0, 6) / 2.0, penalty = rs(rnd.nextLong(0, 50)))
            else daily.copy(type = type, count = 20, instalment = rs(600), total = rs(11900), skipSundays = rnd.nextBoolean(), fromStart = rnd.nextBoolean(), penalty = rs(rnd.nextLong(0, 50)))
            val today = jan1.plusDays(rnd.nextLong(1, 400))
            val receipts = ArrayList<Receipt>()
            repeat(rnd.nextInt(0, 12)) { i ->
                val date = jan1.plusDays(rnd.nextLong(0, 400)).coerceAtMost(today)
                val s = LoanEngine.state(loan, receipts, today)
                val kind = if (type == LoanType.INTEREST_ONLY) (if (rnd.nextBoolean()) ReceiptKind.INTEREST else ReceiptKind.PRINCIPAL) else ReceiptKind.INSTALMENT
                val max = when (kind) { ReceiptKind.INTEREST -> s.interestDue; ReceiptKind.PRINCIPAL -> s.principalLeft / 3; else -> s.balance }
                if (max > 0) {
                    val next = receipts + receipt(loan, rnd.nextLong(1, max + 1), date, kind, "$n-$i")
                    val after = LoanEngine.state(loan, next, today)
                    // A back-dated principal payment can lower interest already collected; that is an advance.
                    val charged = LoanEngine.interestCharges(loan, next, today).sumOf { it.amount }
                    if (after.interestPaid <= charged || type != LoanType.INTEREST_ONLY) { receipts.clear(); receipts += next }
                }
            }
            val s = LoanEngine.state(loan, receipts, today)
            if (loan.hasInstalments) {
                val days = LoanEngine.days(loan, receipts)
                assertEquals("days $n", s.paid, days.sumOf { it.paid }); assertEquals("days $n", s.instalmentsPaid, days.count { it.full })
                receipts.forEach { r -> assertEquals("days $n", r.amount, LoanEngine.covers(loan, receipts, r.id).sumOf { it.amount }) }
            }
            val full = Ledger.statement(listOf(loan), receipts, null, today)
            assertEquals("case $n", s.toClose, full.closing)
            val mid = jan1.plusDays(rnd.nextLong(0, 200)).coerceAtMost(today)
            assertEquals("range case $n", full.closing, Ledger.statement(listOf(loan), receipts, mid, today).closing)

            // Close it part paid: the discount covers the rest and the ledger ends at zero.
            val extra = s.runningInterest
            val collected = (s.toClose + extra) / 2
            val split = LoanEngine.splitClosing(loan, s, extra, collected)
            assertEquals(collected, split.sumOf { it.second })
            val closed = loan.copy(closedOn = today, closingInterest = extra, discount = s.toClose + extra - collected)
            val all = receipts + split.map { receipt(loan, it.second, today, it.first, "close$n${it.first}") }
            assertEquals("closed case $n", 0, Ledger.statement(listOf(closed), all, null, today.plusDays(90)).closing)
            assertEquals(0, LoanEngine.state(closed, all, today.plusDays(90)).toClose)
        }
    }

    @Test fun profitOfAFullyPaidLoan() {
        val all = LoanEngine.schedule(daily).map { receipt(daily, it.amount, it.date) }
        assertEquals(rs(2000), LoanEngine.profit(daily, all))
        assertEquals(rs(2100), LoanEngine.profit(daily.copy(fee = rs(100)), all))
    }

    @Test fun dayTargetAndRecovery() {
        val r = listOf(receipt(daily, rs(240), jan1.plusDays(2)), receipt(daily, rs(200), jan1.plusDays(5)))
        // By day 5, 600 fell due and 240 had come in: 360 to collect, 200 of it collected that day.
        assertEquals(rs(360) to rs(200), LoanEngine.dayTarget(listOf(daily), mapOf("l" to r), jan1.plusDays(5)))
        assertEquals(73, LoanEngine.recoveryPercent(listOf(daily), mapOf("l" to r), jan1.plusDays(5))) // 440 of 600
        // Paying far ahead does not push the day's target or the rate past the full amount.
        val ahead = listOf(receipt(daily, rs(5000), jan1.plusDays(5)))
        assertEquals(rs(600) to rs(600), LoanEngine.dayTarget(listOf(daily), mapOf("l" to ahead), jan1.plusDays(5)))
        assertEquals(100, LoanEngine.recoveryPercent(listOf(daily), mapOf("l" to ahead), jan1.plusDays(5)))
        val closed = daily.copy(closedOn = jan1.plusDays(5), discount = rs(1000))
        assertEquals(75, LoanEngine.recoveryPercent(listOf(closed), mapOf("l" to listOf(receipt(daily, rs(3000), jan1.plusDays(5)))), jan1.plusDays(9)))
        assertNull(LoanEngine.recoveryPercent(emptyList(), emptyMap(), jan1))
        assertEquals(6.0, LoanEngine.flatMonthlyPercent(LoanType.DAILY, rs(10000), rs(12000), 100), 0.001)
        assertEquals(2.0, LoanEngine.flatMonthlyPercent(LoanType.MONTHLY, rs(10000), rs(12000), 10), 0.001)
    }

    @Test fun aadhaarChecksum() {
        // Verhoeff reference vector 2363, extended to a valid 12-digit number by search.
        val base = "99994105705"
        val valid = (0..9).map { base + it }.filter { Aadhaar.isValid(it) }
        assertEquals(listOf("999941057058"), valid) // UIDAI's published test number
        assertFalse(Aadhaar.isValid("999941057085"))
        assertFalse(Aadhaar.isValid("099941057058")); assertFalse(Aadhaar.isValid("1234"))
        assertEquals("9999 4105 7058", Aadhaar.format("999941057058"))
    }

    @Test fun phones() {
        assertEquals("9876543210", Phone.normalize("+91 98765-43210"))
        assertEquals("9876543210", Phone.normalize("09876543210"))
        assertNull(Phone.normalize("12345")); assertNull(Phone.normalize("1234567890"))
    }

    @Test fun csvQuotingAndFormulaSafety() {
        assertEquals("\"a,b\",\"say \"\"hi\"\"\",'=1+1,-5,5\r\n", Csv.row("a,b", "say \"hi\"", "=1+1", "-5", 5))
    }

    @Test fun versions() {
        assertTrue(Version.isNewer("v1.10.0", "1.9.9")); assertFalse(Version.isNewer("1.0", "1.0.0"))
        assertFalse(Version.isNewer("1.0.0", "1.0.1")); assertFalse(Version.isNewer("junk", "1.0.0"))
    }
}
