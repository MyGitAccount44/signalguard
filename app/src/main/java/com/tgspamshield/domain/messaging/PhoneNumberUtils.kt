package com.tgspamshield.domain.messaging

fun isDialablePhoneNumber(address: String): Boolean {
    val trimmed = address.trim()
    if (trimmed.isEmpty()) return false
    var digitCount = 0
    for (ch in trimmed) {
        when {
            ch in '0'..'9' -> digitCount++
            ch == '+' || ch == ' ' || ch == '-' || ch == '(' || ch == ')' || ch == '.' -> Unit
            else -> return false
        }
    }
    return digitCount >= 3
}
