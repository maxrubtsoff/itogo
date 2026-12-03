package ru.maxrubtsoff.bankagg.domain.model

import java.math.BigDecimal
import java.math.RoundingMode

object RateText {
    /** "12,5" / "12.5%" → 1250 basis points; null for junk, zero or above 100%. */
    fun parseBp(text: String): Int? {
        val d = text.trim().replace(',', '.').replace("%", "").trim().toBigDecimalOrNull() ?: return null
        if (d.signum() <= 0 || d > BigDecimal(100)) return null
        return d.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).toInt()
    }
}
