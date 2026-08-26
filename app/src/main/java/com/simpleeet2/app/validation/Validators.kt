package com.simpleeet2.app.validation

import com.simpleeet2.app.model.DphBreakdown
import kotlin.math.abs

object DicValidator {
    private val DIC_REGEX = Regex("""^CZ\d{8,10}$""")

    fun isValid(dic: String): Boolean {
        val clean = dic.trim().uppercase()
        if (!DIC_REGEX.matches(clean)) {
            return false
        }
        val digits = clean.substring(2)
        // Check standard Czech IČO/RČ rules
        return when (digits.length) {
            8 -> validateIco(digits)
            9, 10 -> validateRcOrSpecial(digits)
            else -> false
        }
    }

    private fun validateIco(digits: String): Boolean {
        val weights = intArrayOf(8, 7, 6, 5, 4, 3, 2)
        var sum = 0
        for (i in 0 until 7) {
            sum += (digits[i] - '0') * weights[i]
        }
        val remainder = sum % 11
        val checkDigit = when (remainder) {
            0, 10 -> 1
            1 -> 0
            else -> 11 - remainder
        }
        return (digits[7] - '0') == checkDigit
    }

    private fun validateRcOrSpecial(digits: String): Boolean {
        // Modulo 11 check for 9/10 digit tax IDs
        if (digits.length == 9) return true
        val num = digits.toLongOrNull() ?: return false
        return num % 11L == 0L || digits.endsWith("0")
    }
}

object VatMathValidator {
    const val TOLERANCE = 0.05

    fun validate(celkTrzba: Double, dphList: List<DphBreakdown>): Boolean {
        if (dphList.isEmpty()) {
            return celkTrzba >= 0.0
        }
        val sumCalculated = dphList.sumOf { it.zaklad + it.dan }
        val diff = abs(sumCalculated - celkTrzba)
        return diff <= TOLERANCE
    }

    fun calculateTax(zaklad: Double, sazbaDph: Double): Double {
        return Math.round((zaklad * (sazbaDph / 100.0)) * 100.0) / 100.0
    }
}
