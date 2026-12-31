package com.anikesh.anikhata.core

import java.math.BigDecimal
import java.math.RoundingMode

/** Money is always a whole number of paise, so sums never drift. */
object Money {
    /** Indian grouping: 12,34,567. Paise are shown only when there are any. */
    fun format(paise: Long): String {
        val abs = Math.abs(paise)
        val rupees = group(abs / 100)
        val p = (abs % 100).toInt()
        return (if (paise < 0) "-₹" else "₹") + rupees + if (p == 0) "" else "." + p.toString().padStart(2, '0')
    }

    private fun group(n: Long): String {
        val s = n.toString()
        if (s.length <= 3) return s
        return s.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + s.takeLast(3)
    }

    /** "1,250.50" -> 125050. Null when it is not a sensible amount. */
    fun parse(text: String): Long? {
        val v = text.replace(",", "").replace("₹", "").trim().toBigDecimalOrNull() ?: return null
        if (v.signum() < 0 || v > BigDecimal("999999999999") || v.stripTrailingZeros().scale() > 2) return null
        return v.movePointRight(2).toLong()
    }

    /** For text fields and CSV: plain digits, no symbol. */
    fun plain(paise: Long): String =
        BigDecimal(paise).movePointLeft(2).let { if (paise % 100 == 0L) it.setScale(0) else it }.toPlainString()

    fun percentOf(paise: Long, percent: Double): Long =
        BigDecimal(paise).multiply(BigDecimal.valueOf(percent)).divide(BigDecimal(100), 0, RoundingMode.HALF_UP).toLong()

    /** a * b / c, rounded to the nearest paisa. */
    fun ratio(a: Long, b: Long, c: Long): Long =
        if (c == 0L) 0 else BigDecimal(a).multiply(BigDecimal(b)).divide(BigDecimal(c), 0, RoundingMode.HALF_UP).toLong()
}
