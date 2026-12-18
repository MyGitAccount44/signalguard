package com.tgspamshield.domain.sms

object SmsAddressNormalizer {
    fun normalize(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""

        if (trimmed.any { it.isLetter() }) {
            return trimmed.lowercase()
        }

        // Clean spaces, dashes, parens, dots
        val cleanedBuilder = StringBuilder()
        var hasPlus = false
        for ((index, char) in trimmed.withIndex()) {
            if (index == 0 && char == '+') {
                hasPlus = true
            } else if (char.isDigit()) {
                cleanedBuilder.append(char)
            }
        }
        val digits = cleanedBuilder.toString()
        if (digits.isEmpty()) {
            return if (hasPlus) "+" else ""
        }

        // If 11 digits starting with '1', strip leading '1'
        val normalizedDigits = if (digits.length == 11 && digits.startsWith('1')) {
            digits.substring(1)
        } else {
            digits
        }

        return if (hasPlus && digits.length != 11) {
            // If it had a plus and wasn't stripped from +1, should we keep plus?
            // The prompt says: "Strip leading +1 or 1 when the digits-only portion is 11 digits starting with 1... For other numbers, return the cleaned string (keeping leading '+' if originally present and digits)."
            // Wait, if it had +, let's see. +15551234567 -> digits=11 starting with 1 -> normalizedDigits = 5551234567 (no +).
            // What about +442071234567? digits=442071234567 (12 digits), hasPlus=true -> "+442071234567".
            // What about +5551234 (7 digits), hasPlus=true -> "+5551234".
            // So if hasPlus is true and it didn't match the +1 11-digit case, prepend '+'.
            "+$normalizedDigits"
        } else {
            normalizedDigits
        }
    }
}
