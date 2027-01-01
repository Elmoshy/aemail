package com.aemail.app.mail

import com.aemail.app.imap.ImapProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.regex.Pattern

/**
 * Every pattern the app uses has to compile. A bad one used to be built in a static
 * initializer and took the whole process down the first time the push service touched it.
 */
class PatternTest {

    private val patterns = listOf(
        "^\\*\\s+(\\d+)\\s+EXISTS$",
        "^\\*\\s+(\\d+)\\s+EXISTS",
        "UIDNEXT\\s+(\\d+)",
        "X-GM-MSGID\\s+(\\d+)",
        "\\bUID\\s+(\\d+)",
        "(?<![0-9])([0-9]{4,8})(?![0-9])",
        "=\\?([^?]+)\\?([BbQq])\\?([^?]*)\\?=",
        "(?i)rateLimitExceeded|userRateLimitExceeded|quotaExceeded|Quota exceeded|Too many requests",
        "<[^>]+>",
        "\\s+"
    )

    @Test
    fun everyPatternCompiles() {
        for (source in patterns) {
            assertNotNull("pattern did not compile: $source", Pattern.compile(source))
        }
    }

    @Test
    fun noPatternNeedsEscapedBraces() {
        for (source in patterns) {
            assertTrue("escaped brace is not portable: $source", !source.contains("\\{"))
            assertTrue("escaped brace is not portable: $source", !source.contains("\\}"))
        }
    }

    @Test
    fun existsLineIsRead() {
        assertEquals(7, ImapProtocol.existsCount("* 7 EXISTS") as Int?)
        assertNull(ImapProtocol.existsCount("a1 OK done"))
    }

    @Test
    fun xoauth2UsesTheRightShape() {
        val encoded = ImapProtocol.xoauth2("a@b.c", "tok")
        val decoded = String(Base64Codec.decode(encoded), Charsets.UTF_8)
        assertEquals("user=a@b.c\u0001auth=Bearer tok\u0001\u0001", decoded)
    }

    @Test
    fun base64RoundTrips() {
        val text = "رسالة جديدة hello"
        val encoded = Base64Codec.encode(text.toByteArray(Charsets.UTF_8))
        assertEquals(text, String(Base64Codec.decode(encoded), Charsets.UTF_8))
        assertEquals(
            java.util.Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8)),
            encoded
        )
        val url = Base64Codec.encodeUrl(byteArrayOf(0xFB.toByte(), 0xFF.toByte(), 0xBF.toByte()))
        assertEquals("-_-_", url)
        assertEquals(3L, Base64Codec.decode(url).size.toLong())
    }
}
