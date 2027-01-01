package com.aemail.app.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class MimeTest {

    private fun message(
        subject: String = "Hello",
        body: String = "Hi there",
        inReplyTo: String? = null,
        references: String? = null
    ): String = Mime.build(
        OutgoingMail(
            fromAddress = "aamoshy0@gmail.com",
            fromName = "",
            to = "friend@example.com",
            subject = subject,
            body = body,
            inReplyTo = inReplyTo,
            references = references
        ),
        now = 1767225600000L
    )

    @Test
    fun asciiSubjectStaysReadable() {
        assertTrue(message("Hello there").contains("Subject: Hello there\r\n"))
    }

    @Test
    fun arabicSubjectIsRfc2047Encoded() {
        val mime = message("مرحبا بك")
        val line = mime.lines().first { it.startsWith("Subject:") }
        assertTrue(line.contains("=?UTF-8?B?"))
        val encoded = line.removePrefix("Subject: ").trim()
        val bytes = Base64.getDecoder().decode(encoded.removePrefix("=?UTF-8?B?").removeSuffix("?="))
        assertEquals("مرحبا بك", String(bytes, Charsets.UTF_8))
    }

    @Test
    fun requiredHeadersExist() {
        val mime = message()
        assertTrue(mime.startsWith("Date: "))
        assertTrue(mime.contains("Message-ID: <"))
        assertTrue(mime.contains("MIME-Version: 1.0"))
        assertTrue(mime.contains("Content-Type: text/plain; charset=UTF-8"))
    }

    @Test
    fun replyCarriesThreadingHeaders() {
        val mime = message(
            inReplyTo = "<abc@mail.gmail.com>",
            references = "<root@mail.gmail.com>"
        )
        assertTrue(mime.contains("In-Reply-To: <abc@mail.gmail.com>"))
        assertTrue(mime.contains("References: <root@mail.gmail.com> <abc@mail.gmail.com>"))
    }

    @Test
    fun referencesKeepTheirOrder() {
        assertEquals(
            "<root@mail.gmail.com> <abc@mail.gmail.com>",
            Mime.references("<root@mail.gmail.com>", "<abc@mail.gmail.com>")
        )
    }

    @Test
    fun bodyRoundTripsThroughBase64() {
        val body = "سطر عربي\nsecond line"
        val mime = message(body = body)
        val encoded = mime.substringAfter("\r\n\r\n").replace("\r\n", "").trim()
        assertEquals(body, String(Base64.getDecoder().decode(encoded), Charsets.UTF_8))
    }

    @Test
    fun headerInjectionIsStripped() {
        val mime = message(subject = "Hi\r\nBcc: evil@example.com")
        // the newline is folded into the subject value, so no header line is injected
        assertFalse(mime.lines().any { it.startsWith("Bcc:") })
        assertTrue(mime.lines().any { it.startsWith("Subject: Hi Bcc: evil@example.com") })
    }

    @Test
    fun gmailRawParameterIsUrlSafe() {
        val raw = Mime.toRawParameter(message())
        assertFalse(raw.contains("+"))
        assertFalse(raw.contains("/"))
        assertFalse(raw.contains("="))
    }

    @Test
    fun messageIdUsesSenderDomain() {
        assertTrue(Mime.newMessageId("gmail.com").endsWith("@gmail.com>"))
    }

    @Test
    fun arabicDisplayNameIsEncoded() {
        val formatted = Mime.formatAddress("عبدالله", "a@b.com")
        assertTrue(formatted.startsWith("=?UTF-8?B?"))
        assertTrue(formatted.endsWith("<a@b.com>"))
    }
}
