package com.tgspamshield.domain.messaging

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumberUtilsTest {

    @Test
    fun standardUsAndFormattedPhoneNumbersAreDialable() {
        assertTrue(isDialablePhoneNumber("+1 (555) 123-4567"))
        assertTrue(isDialablePhoneNumber("555-123-4567"))
        assertTrue(isDialablePhoneNumber("555.123.4567"))
        assertTrue(isDialablePhoneNumber("(800) 555-0199"))
        assertTrue(isDialablePhoneNumber("15551234567"))
    }

    @Test
    fun internationalNumbersAndShortcodesAreDialable() {
        assertTrue(isDialablePhoneNumber("+44 20 7946 0958"))
        assertTrue(isDialablePhoneNumber("+380501234567"))
        assertTrue(isDialablePhoneNumber("911"))
        assertTrue(isDialablePhoneNumber("611"))
        assertTrue(isDialablePhoneNumber("12345"))
        assertTrue(isDialablePhoneNumber("  +15550100  "))
    }

    @Test
    fun alphanumericSendersShortStringsAndInvalidCharactersAreNotDialable() {
        assertFalse(isDialablePhoneNumber("AMEX"))
        assertFalse(isDialablePhoneNumber("Google"))
        assertFalse(isDialablePhoneNumber("InfoMsg"))
        assertFalse(isDialablePhoneNumber("Verify123"))
        assertFalse(isDialablePhoneNumber(""))
        assertFalse(isDialablePhoneNumber("   "))
        assertFalse(isDialablePhoneNumber("12"))
        assertFalse(isDialablePhoneNumber("1"))
        assertFalse(isDialablePhoneNumber("+"))
        assertFalse(isDialablePhoneNumber("---"))
        assertFalse(isDialablePhoneNumber("( ) - ."))
        assertFalse(isDialablePhoneNumber("123@456"))
        assertFalse(isDialablePhoneNumber("tel:5551234"))
        assertFalse(isDialablePhoneNumber("555*1234"))
    }
}
