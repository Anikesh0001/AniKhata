package com.anikesh.anikhata.core

import java.time.LocalDate

enum class EntryType { GIVEN, INTEREST, PENALTY, RECEIVED, DISCOUNT }

/** One line of a statement. [debit] adds to what the customer owes, [credit] reduces it. */
data class Entry(
    val date: LocalDate,
    val type: EntryType,
    val loanCode: String,
    val debit: Long = 0,
    val credit: Long = 0,
    val receipt: Receipt? = null,
)

data class Statement(
    val from: LocalDate?,
    val to: LocalDate,
    val opening: Long,
    val entries: List<Entry>,
) {
    val debit get() = entries.sumOf { it.debit }
    val credit get() = entries.sumOf { it.credit }
    val closing get() = opening + debit - credit
}

object Ledger {
    fun entries(loan: Loan, receipts: List<Receipt>, asOf: LocalDate): List<Entry> {
        val out = ArrayList<Entry>()
        out += Entry(loan.start, EntryType.GIVEN, loan.code, debit = loan.principal)
        if (loan.hasInstalments) {
            if (loan.total > loan.principal) out += Entry(loan.start, EntryType.INTEREST, loan.code, debit = loan.total - loan.principal)
        } else {
            LoanEngine.interestCharges(loan, receipts, asOf).forEach { out += Entry(it.date, EntryType.INTEREST, loan.code, debit = it.amount) }
        }
        LoanEngine.missedDates(loan, receipts, asOf).forEach {
            out += Entry(it.plusDays(1), EntryType.PENALTY, loan.code, debit = loan.penalty)
        }
        receipts.filter { it.loanId == loan.id && !it.voided }.forEach {
            out += Entry(it.date, EntryType.RECEIVED, loan.code, credit = it.amount, receipt = it)
        }
        if (loan.closedOn != null && loan.discount > 0) {
            out += Entry(loan.closedOn, EntryType.DISCOUNT, loan.code, credit = loan.discount)
        }
        return out.filter { it.date <= asOf }
    }

    fun statement(loans: List<Loan>, receipts: List<Receipt>, from: LocalDate?, to: LocalDate): Statement {
        val all = loans.flatMap { entries(it, receipts, to) }
            .sortedWith(compareBy({ it.date }, { it.type.ordinal }, { it.receipt?.createdAt ?: 0 }))
        val (old, inRange) = all.partition { from != null && it.date < from }
        return Statement(from, to, old.sumOf { it.debit - it.credit }, inRange)
    }
}
