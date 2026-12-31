package com.anikesh.anikhata.export

import com.anikesh.anikhata.App
import com.anikesh.anikhata.core.*
import com.anikesh.anikhata.inHindi
import com.anikesh.anikhata.inLanguage
import com.anikesh.anikhata.t
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val EN = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val HI = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("hi-IN-u-nu-latn"))
fun LocalDate.show(): String = format(if (inHindi) HI else EN)
fun Long.rs(): String = Money.format(this)

val LoanType.label get() = when (this) {
    LoanType.DAILY -> t("Daily", "रोज़ाना")
    LoanType.WEEKLY -> t("Weekly", "साप्ताहिक")
    LoanType.MONTHLY -> t("Monthly", "मासिक")
    LoanType.INTEREST_ONLY -> t("Flexible", "खुला लोन")
}
val ReceiptKind.label get() = when (this) {
    ReceiptKind.INSTALMENT -> t("Instalment", "किस्त")
    ReceiptKind.INTEREST -> t("Interest", "ब्याज")
    ReceiptKind.PRINCIPAL -> t("Principal", "मूल रकम")
    ReceiptKind.PENALTY -> t("Penalty", "जुर्माना")
}
val PayMode.label get() = when (this) {
    PayMode.CASH -> t("Cash", "नकद")
    PayMode.UPI -> "UPI"
    PayMode.BANK -> t("Bank", "बैंक")
    PayMode.OTHER -> t("Other", "अन्य")
}
val Entry.label get() = when (type) {
    EntryType.GIVEN -> t("Loan given", "लोन दिया")
    EntryType.INTEREST -> t("Interest", "ब्याज")
    EntryType.PENALTY -> t("Penalty", "जुर्माना")
    EntryType.DISCOUNT -> t("Discount", "छूट")
    EntryType.RECEIVED -> receipt?.let { t("Received", "जमा") + " · ${it.kind.label} · ${it.mode.label}" + if (it.note.isBlank()) "" else " · ${it.note}" }
        ?: t("Received", "जमा")
}

/** "28 Dec 2026 to 30 Dec 2026 (3 instalments)" */
fun List<Due>.span(): String = when (size) {
    0 -> ""
    1 -> first().date.show()
    else -> t("${first().date.show()} to ${last().date.show()} ($size instalments)", "${first().date.show()} से ${last().date.show()} ($size किस्तें)")
}

/** Texts to customers, in the language chosen for messages. */
object Messages {
    /** English texts say Rs: the rupee sign alone would make an SMS cost more than twice as much. */
    private fun Long.text() = if (inHindi) rs() else rs().replace("₹", "Rs ")

    private fun signature(): String {
        val p = App.prefs
        val name = p.ownerName + if (p.role.isBlank()) "" else " (${p.role})"
        return listOf(p.business.takeIf { it != p.ownerName }.orEmpty(), name, p.phone).filter { it.isNotBlank() }.joinToString("\n")
    }

    fun receipt(c: Customer, loan: Loan, r: Receipt, balance: Long, covers: List<Due> = emptyList(), hindi: Boolean = App.prefs.messageHindi): String = inLanguage(hindi) {
        buildString {
            append(t("Namaste ${c.name},", "नमस्ते ${c.name} जी,")).append("\n\n")
            append(if (r.voided) t("This receipt has been cancelled.", "यह रसीद रद्द कर दी गई है।") else t("We have received your payment.", "आपका भुगतान मिल गया है।")).append("\n\n")
            append(t("Receipt", "रसीद")).append(": ${r.code}\n")
            append(t("Loan", "लोन")).append(": ${loan.code}\n")
            append(t("Amount", "रकम")).append(": ${r.amount.text()} (${r.kind.label}, ${r.mode.label})\n")
            append(t("Date", "तारीख")).append(": ${r.date.show()}\n")
            if (covers.isNotEmpty()) append(t("Paid for", "किस तारीख का")).append(": ${covers.span()}\n")
            if (!r.voided) append(t("Balance after this", "इसके बाद बाकी")).append(": ${balance.text()}\n")
            append("\n").append(App.prefs.footer.ifBlank { t("Thank you.", "धन्यवाद।") })
            append("\n\n").append(signature())
        }
    }

    /** [instalment] is false when the customer only has flexible loans, which have no instalments. */
    fun reminder(c: Customer, due: Long, daysLate: Int, instalment: Boolean = true, hindi: Boolean = App.prefs.messageHindi): String = inLanguage(hindi) {
        val from = App.prefs.ownerName
        val en = if (instalment) "instalment" else "payment"
        val hi = if (instalment) "किस्त" else "रकम"
        buildString {
            append(t("Namaste ${c.name},", "नमस्ते ${c.name} जी,")).append("\n\n")
            append(t("This is a reminder from $from. ", "यह $from की ओर से एक सूचना है। "))
            append(
                if (daysLate > 0) t("Your $en of ${due.text()} is pending. It has been pending for $daysLate ${if (daysLate == 1) "day" else "days"}.", "आपकी ${due.text()} की $hi बाकी है। यह $daysLate दिन से बाकी है।")
                else t("Your $en of ${due.text()} is due today.", "आपकी ${due.text()} की $hi आज देनी है।"),
            )
            append("\n\n").append(t("Please pay when you can. Thank you.", "कृपया जल्द भुगतान करें। धन्यवाद।"))
            if (App.prefs.upi.isNotBlank()) append("\n\nUPI: ${App.prefs.upi}")
            append("\n\n").append(signature())
        }
    }
}
