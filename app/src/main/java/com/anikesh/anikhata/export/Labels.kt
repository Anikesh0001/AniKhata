package com.anikesh.anikhata.export

import com.anikesh.anikhata.App
import com.anikesh.anikhata.core.*
import com.anikesh.anikhata.t
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val EN = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val HI = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("hi-IN-u-nu-latn"))
fun LocalDate.show(): String = format(if (App.prefs.hindi) HI else EN)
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

object Messages {
    fun receipt(c: Customer, loan: Loan, r: Receipt, balance: Long): String = buildString {
        append(App.prefs.displayName.ifBlank { "AniKhata" }).append("\n")
        append(t("Receipt", "रसीद")).append(" ${r.code}")
        if (r.voided) append(" (${t("CANCELLED", "रद्द")})")
        append("\n\n${c.name}\n")
        append(t("Received", "जमा")).append(": ${r.amount.rs()} (${r.kind.label}, ${r.mode.label})\n")
        append(t("Date", "तारीख")).append(": ${r.date.show()}\n")
        append(t("Loan", "लोन")).append(": ${loan.code}\n")
        append(t("Balance after this", "इसके बाद बाकी")).append(": ${balance.rs()}")
        if (App.prefs.footer.isNotBlank()) append("\n\n${App.prefs.footer}")
    }

    fun reminder(c: Customer, due: Long, since: LocalDate?): String = buildString {
        val from = App.prefs.displayName
        append(t("Namaste ${c.name},", "नमस्ते ${c.name},")).append("\n")
        append(
            if (since != null && since < LocalDate.now()) t("${due.rs()} is pending since ${since.show()}.", "${since.show()} से ${due.rs()} बाकी है।")
            else t("${due.rs()} is due today.", "आज ${due.rs()} देना है।"),
        )
        append("\n").append(t("Please pay when you can.", "कृपया समय पर जमा करें।"))
        if (App.prefs.upi.isNotBlank()) append("\nUPI: ${App.prefs.upi}")
        if (from.isNotBlank()) append("\n- $from")
        if (App.prefs.phone.isNotBlank()) append(" (${App.prefs.phone})")
    }
}
