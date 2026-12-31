package com.anikesh.anikhata.core

import java.time.LocalDate

enum class LoanType { DAILY, WEEKLY, MONTHLY, INTEREST_ONLY }
enum class ReceiptKind { INSTALMENT, INTEREST, PRINCIPAL, PENALTY }
enum class PayMode { CASH, UPI, BANK, OTHER }

data class Customer(
    val id: String,
    val code: String,
    val name: String,
    val phone: String = "",
    val area: String = "",
    val address: String = "",
    val notes: String = "",
    /** Encrypted; see data/Crypto. Only the last four digits are kept readable. */
    val aadhaarEnc: String = "",
    val aadhaarLast4: String = "",
    val photoId: String = "",
    val createdAt: Long = 0,
    val father: String = "",
)

data class Loan(
    val id: String,
    val code: String,
    val customerId: String,
    val type: LoanType,
    val principal: Long,
    val start: LocalDate,
    /** Instalment loans only. */
    val count: Int = 0,
    val instalment: Long = 0,
    val total: Long = 0,
    /** Interest-only loans: percent per month, 0 for an interest-free loan. */
    val rate: Double = 0.0,
    /** Interest-only loans: the day the principal is promised back, if any. */
    val dueDate: LocalDate? = null,
    val fee: Long = 0,
    val skipSundays: Boolean = false,
    val penalty: Long = 0,
    val notes: String = "",
    val closedOn: LocalDate? = null,
    val discount: Long = 0,
    /** Interest for the unfinished month, charged when closing. */
    val closingInterest: Long = 0,
    val remindedAt: Long = 0,
    val createdAt: Long = 0,
    /** The first instalment is due on [start] itself, not a day, week or month later. */
    val fromStart: Boolean = false,
) {
    val closed get() = closedOn != null
    val hasInstalments get() = type != LoanType.INTEREST_ONLY
}

data class Receipt(
    val id: String,
    val code: String,
    val loanId: String,
    val customerId: String,
    val amount: Long,
    val kind: ReceiptKind,
    val mode: PayMode,
    val date: LocalDate,
    val collector: String = "",
    val note: String = "",
    val voided: Boolean = false,
    val createdAt: Long = 0,
)

data class Attachment(
    val id: String,
    val ownerId: String,
    val name: String,
    val mime: String,
    val size: Long,
    val createdAt: Long,
) {
    val isImage get() = mime.startsWith("image/")
}
