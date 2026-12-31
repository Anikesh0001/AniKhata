package com.anikesh.anikhata.core

/** Aadhaar numbers: 12 digits, never starting 0 or 1, last digit a Verhoeff checksum. */
object Aadhaar {
    private val d = arrayOf(
        "0123456789", "1234067895", "2340178956", "3401289567", "4012395678",
        "5987604321", "6598710432", "7659821043", "8765932104", "9876543210",
    )
    private val p = arrayOf(
        "0123456789", "1576283094", "5803796142", "8916043527",
        "9453126870", "4286573901", "2793806415", "7046913258",
    )

    fun digits(text: String) = text.filter { it in '0'..'9' }

    fun isValid(text: String): Boolean {
        val n = digits(text)
        if (n.length != 12 || n[0] < '2') return false
        var c = 0
        n.reversed().forEachIndexed { i, ch -> c = d[c][p[i % 8][ch - '0'] - '0'] - '0' }
        return c == 0
    }

    fun format(text: String) = digits(text).chunked(4).joinToString(" ")
    fun masked(last4: String) = if (last4.isEmpty()) "" else "XXXX XXXX $last4"
}

object Phone {
    /** The ten digits of an Indian mobile, or null. Accepts +91, 91 and 0 prefixes. */
    fun normalize(text: String): String? {
        var n = Aadhaar.digits(text)
        if (n.length == 12 && n.startsWith("91")) n = n.drop(2)
        if (n.length == 11 && n.startsWith("0")) n = n.drop(1)
        return n.takeIf { it.length == 10 && it[0] in '6'..'9' }
    }
}

object Csv {
    const val BOM = "\uFEFF"

    fun row(vararg cells: Any?): String = cells.joinToString(",") { cell(it) } + "\r\n"

    private fun cell(v: Any?): String {
        var s = v?.toString() ?: ""
        // Free text starting with one of these would run as a formula in Excel.
        if (v is String && s.isNotEmpty() && s[0] in "=+-@\t\r" && s.toDoubleOrNull() == null) s = "'$s"
        return if (s.any { it in ",\"\r\n" }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }
}

object Version {
    /** Is [candidate] ("1.10.0") newer than [current] ("1.9")? */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String): List<Int>? = v.trim().removePrefix("v").split('.').map { it.toIntOrNull() ?: return null }
        val a = parts(candidate) ?: return false
        val b = parts(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
