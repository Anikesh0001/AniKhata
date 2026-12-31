package com.anikesh.anikhata.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One amount that falls due on one day: an instalment, or a month's interest. */
data class Due(val date: LocalDate, val amount: Long)

/** One instalment and the payments that filled it. */
data class DayPaid(val date: LocalDate, val amount: Long, val parts: List<Pair<Receipt, Long>>) {
    val paid get() = parts.sumOf { it.second }
    val full get() = paid >= amount
    /** The day the last of it came in. */
    val paidOn get() = parts.lastOrNull()?.first?.date
}

data class LoanState(
    /** Still owed on the loan itself, penalties aside. */
    val balance: Long,
    val principalLeft: Long,
    /** Received towards instalments, or towards principal on an interest-only loan. */
    val paid: Long,
    val interestPaid: Long,
    val interestDue: Long,
    val overdue: Long,
    val dueToday: Long,
    val penaltyDue: Long,
    val penaltyPaid: Long,
    val missed: Int,
    val daysLate: Int,
    val nextDue: LocalDate?,
    /** Interest building up in the current month, not due yet. */
    val runningInterest: Long,
    val instalmentsPaid: Int,
) {
    val toClose get() = balance + penaltyDue
    val dueNow get() = overdue + dueToday
}

data class Terms(val count: Int, val instalment: Long, val total: Long)

/**
 * Works everything out from the loan's terms and its receipts, each time. Nothing
 * derived is stored, which is what makes it safe to change an old date or amount:
 * every balance, penalty and report simply comes out right for the new facts.
 */
object LoanEngine {

    /** Fills in whichever of instalment / total was left empty. */
    fun resolveTerms(count: Int, instalment: Long?, total: Long?): Terms? {
        if (count !in 1..3650) return null
        if (total != null && total > 0) {
            // Round the instalment up to a whole rupee; the last one is smaller.
            val each = instalment?.takeIf { it > 0 } ?: ((total + count * 100L - 1) / (count * 100L) * 100L)
            if (each * (count - 1) >= total || each * count < total) return null
            return Terms(count, each, total)
        }
        if (instalment != null && instalment > 0) return Terms(count, instalment, instalment * count)
        return null
    }

    fun schedule(loan: Loan): List<Due> {
        if (!loan.hasInstalments) return emptyList()
        val out = ArrayList<Due>(loan.count)
        val shift = if (loan.fromStart) 1L else 0L
        var day = loan.start.minusDays(shift)
        for (k in 1..loan.count) {
            var date = when (loan.type) {
                LoanType.DAILY -> day.plusDays(1)
                LoanType.WEEKLY -> loan.start.plusWeeks(k - shift)
                else -> loan.start.plusMonths(k - shift)
            }
            if (loan.skipSundays && date.dayOfWeek == DayOfWeek.SUNDAY) date = date.plusDays(1)
            day = date
            val amount = if (k < loan.count) loan.instalment else loan.total - loan.instalment * (loan.count - 1)
            out += Due(date, amount)
        }
        return out
    }

    /**
     * Shares the payments out over the instalments, oldest unpaid first: 300 after three
     * missed days of 100 is 100 for each. The receipts keep their real date and amount.
     */
    fun days(loan: Loan, receipts: List<Receipt>): List<DayPaid> {
        val pays = receipts.filter { it.loanId == loan.id && !it.voided && it.kind == ReceiptKind.INSTALMENT }.sortedWith(compareBy({ it.date }, { it.createdAt }))
        var i = 0
        var left = pays.firstOrNull()?.amount ?: 0
        return schedule(loan).map { due ->
            var need = due.amount
            val parts = ArrayList<Pair<Receipt, Long>>()
            while (need > 0 && i < pays.size) {
                val n = minOf(need, left)
                if (n > 0) parts += pays[i] to n
                need -= n
                left -= n
                if (left == 0L) { i++; left = pays.getOrNull(i)?.amount ?: 0 }
            }
            DayPaid(due.date, due.amount, parts)
        }
    }

    /** The dates one receipt paid for, and how much went to each. */
    fun covers(loan: Loan, receipts: List<Receipt>, receiptId: String): List<Due> =
        days(loan, receipts).mapNotNull { d -> d.parts.filter { it.first.id == receiptId }.sumOf { it.second }.takeIf { it > 0 }?.let { Due(d.date, it) } }

    /** Interest that has fallen due on an interest-only loan, up to and including [asOf]. */
    fun interestCharges(loan: Loan, receipts: List<Receipt>, asOf: LocalDate): List<Due> {
        if (loan.hasInstalments) return emptyList()
        val end = minOf(asOf, loan.closedOn ?: asOf)
        val out = ArrayList<Due>()
        if (loan.rate > 0) {
            var k = 1L
            while (true) {
                val date = loan.start.plusMonths(k)
                if (date > end) break
                val amount = Money.percentOf(principalOn(loan, receipts, loan.start.plusMonths(k - 1)), loan.rate)
                if (amount > 0) out += Due(date, amount)
                k++
            }
        }
        val closed = loan.closedOn
        if (closed != null && closed <= asOf && loan.closingInterest > 0) out += Due(closed, loan.closingInterest)
        return out
    }

    private fun principalOn(loan: Loan, receipts: List<Receipt>, day: LocalDate): Long =
        (loan.principal - receipts.sumOf {
            if (it.loanId == loan.id && !it.voided && it.kind == ReceiptKind.PRINCIPAL && it.date <= day) it.amount else 0
        }).coerceAtLeast(0)

    /** Everything that falls due on a schedule, whichever type of loan it is. */
    fun dues(loan: Loan, receipts: List<Receipt>, asOf: LocalDate): List<Due> =
        if (loan.hasInstalments) schedule(loan) else interestCharges(loan, receipts, asOf)

    /** Dates on which a due was not fully paid in time. Each one costs the penalty. */
    fun missedDates(loan: Loan, receipts: List<Receipt>, asOf: LocalDate): List<LocalDate> {
        if (loan.penalty <= 0) return emptyList()
        val end = minOf(asOf, loan.closedOn ?: asOf)
        val kind = if (loan.hasInstalments) ReceiptKind.INSTALMENT else ReceiptKind.INTEREST
        val pays = receipts.filter { it.loanId == loan.id && !it.voided && it.kind == kind }.sortedBy { it.date }
        var i = 0
        var paid = 0L
        var owed = 0L
        val out = ArrayList<LocalDate>()
        for (due in dues(loan, receipts, end)) {
            if (due.date >= end) break
            owed += due.amount
            while (i < pays.size && pays[i].date <= due.date) paid += pays[i++].amount
            if (paid < owed) out += due.date
        }
        return out
    }

    fun state(loan: Loan, allReceipts: List<Receipt>, asOf: LocalDate): LoanState {
        val receipts = allReceipts.filter { it.loanId == loan.id && !it.voided && it.date <= asOf }
        fun sum(kind: ReceiptKind) = receipts.sumOf { if (it.kind == kind) it.amount else 0 }
        val isClosed = loan.closedOn != null && loan.closedOn <= asOf
        val interestPaid = sum(ReceiptKind.INTEREST)
        val penaltyPaid = sum(ReceiptKind.PENALTY)
        val paid = sum(if (loan.hasInstalments) ReceiptKind.INSTALMENT else ReceiptKind.PRINCIPAL)
        val dues = dues(loan, receipts, asOf)
        val missed = missedDates(loan, receipts, asOf).size

        if (isClosed) {
            return LoanState(0, 0, paid, interestPaid, 0, 0, 0, 0, penaltyPaid, missed, 0, null, 0, loan.count)
        }

        val penaltyDue = (missed * loan.penalty - penaltyPaid).coerceAtLeast(0)
        val towards = if (loan.hasInstalments) paid else interestPaid
        var before = 0L
        var upTo = 0L
        var cum = 0L
        var firstUnpaid: LocalDate? = null
        var covered = 0
        for (d in dues) {
            cum += d.amount
            if (d.date < asOf) before = cum
            if (d.date <= asOf) upTo = cum
            if (cum <= towards) covered++ else if (firstUnpaid == null) firstUnpaid = d.date
        }
        var overdue = (before - towards).coerceAtLeast(0)
        var dueToday = (upTo - towards).coerceAtLeast(0) - overdue
        var late = firstUnpaid?.takeIf { it < asOf }

        if (loan.hasInstalments) {
            val balance = (loan.total - paid).coerceAtLeast(0)
            return LoanState(
                balance = balance,
                principalLeft = Money.ratio(balance, loan.principal, loan.total),
                paid = paid, interestPaid = 0, interestDue = 0,
                overdue = overdue, dueToday = dueToday,
                penaltyDue = penaltyDue, penaltyPaid = penaltyPaid, missed = missed,
                daysLate = late?.let { ChronoUnit.DAYS.between(it, asOf).toInt() } ?: 0,
                nextDue = firstUnpaid, runningInterest = 0, instalmentsPaid = covered,
            )
        }

        val principalLeft = (loan.principal - paid).coerceAtLeast(0)
        val interestDue = (upTo - interestPaid).coerceAtLeast(0)
        val promised = loan.dueDate
        if (promised != null && principalLeft > 0) {
            if (promised < asOf) {
                overdue += principalLeft
                late = listOfNotNull(late, promised).min()
            } else if (promised == asOf) dueToday += principalLeft
        }
        var running = 0L
        var next: LocalDate? = firstUnpaid
        if (loan.rate > 0 && asOf >= loan.start) {
            var k = 1L
            while (loan.start.plusMonths(k) <= asOf) k++
            val from = loan.start.plusMonths(k - 1)
            val to = loan.start.plusMonths(k)
            val month = Money.percentOf(principalOn(loan, receipts, from), loan.rate)
            running = Money.ratio(month, ChronoUnit.DAYS.between(from, asOf), ChronoUnit.DAYS.between(from, to))
            if (next == null && principalLeft > 0) next = to
        }
        if (promised != null && principalLeft > 0) next = listOfNotNull(next, promised).min()
        return LoanState(
            balance = principalLeft + interestDue,
            principalLeft = principalLeft,
            paid = paid, interestPaid = interestPaid, interestDue = interestDue,
            overdue = overdue, dueToday = dueToday,
            penaltyDue = penaltyDue, penaltyPaid = penaltyPaid, missed = missed,
            daysLate = late?.let { ChronoUnit.DAYS.between(it, asOf).toInt() } ?: 0,
            nextDue = next, runningInterest = running, instalmentsPaid = 0,
        )
    }

    /** What was owed right after this receipt, wherever in the past it sits. */
    fun balanceAfter(loan: Loan, receipts: List<Receipt>, r: Receipt): Long {
        if (loan.closedOn == r.date) return 0
        val upTo = receipts.filter { it.id == r.id || it.date < r.date || (it.date == r.date && it.createdAt <= r.createdAt) }
        return state(loan.copy(closedOn = null), upTo, r.date).toClose
    }

    /** The part of a receipt that is earnings rather than your own money coming back. */
    fun earned(loan: Loan, r: Receipt): Long = when {
        r.voided -> 0
        r.kind == ReceiptKind.INTEREST || r.kind == ReceiptKind.PENALTY -> r.amount
        r.kind == ReceiptKind.INSTALMENT -> Money.ratio(r.amount, loan.total - loan.principal, loan.total)
        else -> 0
    }

    fun profit(loan: Loan, receipts: List<Receipt>): Long =
        loan.fee - loan.discount + receipts.filter { it.loanId == loan.id }.sumOf { earned(loan, it) }

    /** What was to be collected on [day], and how much of that came in the same day. */
    fun dayTarget(loans: List<Loan>, receipts: Map<String, List<Receipt>>, day: LocalDate): Pair<Long, Long> {
        var target = 0L
        var got = 0L
        for (l in loans) {
            if (l.start > day || (l.closedOn != null && l.closedOn < day)) continue
            val mine = receipts[l.id].orEmpty()
            val open = l.copy(closedOn = null, discount = 0, closingInterest = 0)
            val due = state(open, mine.filter { it.date < day }, day).dueNow
            target += due
            got += due - state(open, mine, day).dueNow
        }
        return target to got
    }

    /**
     * Of everything that has fallen due so far, the percentage that was paid.
     * On a closed loan, what was let off as a discount counts as not paid.
     */
    fun recoveryPercent(loans: List<Loan>, receipts: Map<String, List<Receipt>>, today: LocalDate): Int? {
        var due = 0L
        var paid = 0L
        for (l in loans) {
            val s = state(l, receipts[l.id].orEmpty(), today)
            if (l.closed) {
                val got = s.paid + s.interestPaid + s.penaltyPaid
                due += got + l.discount
                paid += got
            } else {
                var fell = dues(l, receipts[l.id].orEmpty(), today).filter { it.date <= today }.sumOf { it.amount }
                if (l.dueDate != null && l.dueDate <= today) fell += l.principal
                due += fell
                paid += (fell - s.dueNow).coerceAtLeast(0)
            }
        }
        return if (due == 0L) null else Money.ratio(paid, 100, due).toInt()
    }

    /** Interest as a flat percent of the amount given, for each month of the term. */
    fun flatMonthlyPercent(type: LoanType, principal: Long, total: Long, count: Int): Double {
        val months = when (type) { LoanType.DAILY -> count / 30.0; LoanType.WEEKLY -> count * 7 / 30.0; else -> count.toDouble() }
        return if (principal <= 0 || months <= 0) 0.0 else (total - principal) * 100.0 / principal / months
    }

    /** How a closing payment is divided: penalty first, then interest, then the loan itself. */
    fun splitClosing(loan: Loan, state: LoanState, extraInterest: Long, collected: Long): List<Pair<ReceiptKind, Long>> {
        var left = collected
        fun take(kind: ReceiptKind, max: Long): Pair<ReceiptKind, Long>? {
            val n = minOf(left, max)
            left -= n
            return if (n > 0) kind to n else null
        }
        return listOfNotNull(
            take(ReceiptKind.PENALTY, state.penaltyDue),
            if (loan.hasInstalments) null else take(ReceiptKind.INTEREST, state.interestDue + extraInterest),
            take(if (loan.hasInstalments) ReceiptKind.INSTALMENT else ReceiptKind.PRINCIPAL,
                if (loan.hasInstalments) state.balance else state.principalLeft),
        )
    }
}
