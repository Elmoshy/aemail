package com.aemail.app.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtpDetectorTest {

    @Test
    fun findsAnEnglishCode() {
        assertEquals("483920", OtpDetector.find("Your verification code is 483920. It expires in 10 minutes."))
    }

    @Test
    fun findsAnArabicCode() {
        assertEquals("5521", OtpDetector.find("رمز التحقق الخاص بك هو 5521"))
    }

    @Test
    fun findsArabicIndicDigits() {
        assertEquals("778812", OtpDetector.find("كود الدخول: ٧٧٨٨١٢"))
    }

    @Test
    fun joinsDigitsSplitBySpaces() {
        assertEquals("442118", OtpDetector.find("Your code is 442 118"))
    }

    @Test
    fun joinsDigitsSplitByDashes() {
        assertEquals("442118", OtpDetector.find("Your verification code is 442-118"))
    }

    @Test
    fun joinsArabicIndicDigitsSplitBySpaces() {
        assertEquals("774220", OtpDetector.find("رمز التحقق: ٧٧٤ ٢٢٠"))
    }

    @Test
    fun keepsAShortCode() {
        assertEquals("4417", OtpDetector.find("رمز الدخول 4417"))
    }

    @Test
    fun doesNotTurnADateIntoACode() {
        assertNull(OtpDetector.find("Your code policy changed on 12-05-2026"))
    }

    @Test
    fun ignoresYears() {
        assertNull(OtpDetector.find("Your code policy changed for 2026"))
    }

    @Test
    fun ignoresTextWithoutAKeyword() {
        assertNull(OtpDetector.find("Your order 123456 shipped on 12/03"))
    }

    @Test
    fun ignoresPhoneNumbers() {
        assertNull(OtpDetector.find("Call 01234567890 for support"))
    }

    @Test
    fun ignoresCodesThatAreTooFarFromTheKeyword() {
        val filler = "lorem ipsum ".repeat(20)
        assertNull(OtpDetector.find("code $filler 123456"))
    }

    @Test
    fun prefersTheCodeNearestTheKeyword() {
        val text = "Order 998877 was shipped. Your verification code is 445566"
        assertEquals("445566", OtpDetector.find(text))
    }

    @Test
    fun handlesEmptyText() {
        assertNull(OtpDetector.find(""))
    }

    @Test
    fun acceptsSixDigitPin() {
        assertEquals("102938", OtpDetector.find("Your PIN is 102938"))
    }
}
