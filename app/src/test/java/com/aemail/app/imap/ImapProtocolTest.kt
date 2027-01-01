package com.aemail.app.imap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class ImapProtocolTest {

    @Test
    fun xoauth2PayloadHasTheExpectedShape() {
        val encoded = ImapProtocol.xoauth2("a@b.com", "token123")
        val decoded = String(Base64.getDecoder().decode(encoded), Charsets.UTF_8)
        assertEquals("user=a@b.com\u0001auth=Bearer token123\u0001\u0001", decoded)
    }

    @Test
    fun existsLinesAreParsed() {
        assertEquals(12, ImapProtocol.existsCount("* 12 EXISTS"))
        assertEquals(3, ImapProtocol.existsCount("* 3 EXISTS"))
        assertNull(ImapProtocol.existsCount("* OK [READ-WRITE] INBOX selected"))
    }

    @Test
    fun newMailBlockIsParsedWithArabicSubject() {
        val subject = Base64.getEncoder().encodeToString("رسالة جديدة".toByteArray(Charsets.UTF_8))
        val block = "* 12 FETCH (UID 44 X-GM-MSGID 1827364655 BODY[HEADER.FIELDS (FROM SUBJECT DATE)] {92}\r\n" +
            "From: Ahmed <ahmed@example.com>\r\n" +
            "Subject: =?UTF-8?B?$subject?=\r\n" +
            "Date: Thu, 01 Jan 2027 18:00:00 +0200\r\n" +
            "\r\n" +
            ")\r\n"
        val mail = ImapProtocol.parseNewMail(block)
        assertNotNull(mail)
        // the IMAP id is decimal, the Gmail API id is the same number in hex
        assertEquals("6ceb5f2f", mail?.gmailId)
        assertEquals("Ahmed", mail?.from)
        assertEquals("رسالة جديدة", mail?.subject)
    }

    @Test
    fun foldedSubjectIsJoined() {
        val block = "From: X <x@y.com>\r\n" +
            "Subject: =?UTF-8?B?SGVsbG8=?=\r\n" +
            " =?UTF-8?B?V29ybGQ=?=\r\n\r\n"
        assertEquals("HelloWorld", ImapProtocol.parseNewMail(block)?.subject)
    }

    @Test
    fun plainSubjectIsUntouched() {
        val block = "From: X <x@y.com>\r\nSubject: Plain subject\r\n\r\n"
        assertEquals("Plain subject", ImapProtocol.parseNewMail(block)?.subject)
    }

    @Test
    fun senderNameIsExtracted() {
        assertEquals("Ahmed", ImapProtocol.displayName("Ahmed <ahmed@example.com>"))
        assertEquals("ahmed@example.com", ImapProtocol.displayName("ahmed@example.com"))
    }
}
