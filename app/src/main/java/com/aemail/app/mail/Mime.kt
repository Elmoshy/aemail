package com.aemail.app.mail

import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class OutgoingMail(
    val fromAddress: String,
    val fromName: String,
    val to: String,
    val subject: String,
    val body: String,
    val inReplyTo: String? = null,
    val references: String? = null
)

/**
 * Builds a correct RFC 5322 message. Pure Kotlin so it is unit-testable on the JVM.
 */
object Mime {

    const val CRLF = "\r\n"
    private const val MAX_ENCODED_WORD_BYTES = 45

    fun build(mail: OutgoingMail, now: Long = System.currentTimeMillis()): String {
        val from = sanitize(mail.fromAddress)
        val domain = from.substringAfter('@', "aemail.app").ifBlank { "aemail.app" }
        val replyTo = mail.inReplyTo?.let { sanitize(it) }?.takeIf { it.isNotBlank() }
        val refs = references(mail.references, replyTo)

        val out = StringBuilder()
        out.append("Date: ").append(formatDate(now)).append(CRLF)
        out.append("From: ").append(formatAddress(mail.fromName, from)).append(CRLF)
        out.append("To: ").append(addressList(mail.to)).append(CRLF)
        out.append("Subject: ").append(encodeWord(sanitize(mail.subject))).append(CRLF)
        out.append("Message-ID: ").append(newMessageId(domain)).append(CRLF)
        if (replyTo != null) {
            out.append("In-Reply-To: ").append(replyTo).append(CRLF)
        }
        if (refs != null) {
            out.append("References: ").append(refs).append(CRLF)
        }
        out.append("MIME-Version: 1.0").append(CRLF)
        out.append("Content-Type: text/plain; charset=UTF-8").append(CRLF)
        out.append("Content-Transfer-Encoding: base64").append(CRLF)
        out.append(CRLF)
        out.append(wrapBase64(mail.body.toByteArray(Charsets.UTF_8))).append(CRLF)
        return out.toString()
    }

    /** Gmail wants URL-safe base64 without padding. */
    fun toRawParameter(mime: String): String =
        Base64Codec.encodeUrl(mime.toByteArray(Charsets.UTF_8))

    fun formatDate(epochMs: Long): String {
        val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US)
        fmt.timeZone = TimeZone.getDefault()
        return fmt.format(Date(epochMs))
    }

    fun newMessageId(domain: String): String {
        val unique = UUID.randomUUID().toString().replace("-", "")
        return "<$unique@$domain>"
    }

    fun sanitize(value: String): String = value.replace("\r", "").replace("\n", " ")

    fun addressList(value: String): String =
        sanitize(value).split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(", ")

    fun formatAddress(name: String, address: String): String {
        val clean = sanitize(name).trim()
        if (clean.isEmpty()) return address
        val encoded = if (clean.all { it.code in 32..126 }) {
            if (clean.any { it in SPECIALS }) "\"" + clean.replace("\"", "") + "\"" else clean
        } else {
            encodedWord(clean)
        }
        return "$encoded <$address>"
    }

    /** RFC 2047 encoded word, folded into several words when long. */
    fun encodeWord(value: String): String {
        if (value.isEmpty()) return ""
        if (value.all { it.code in 32..126 }) return value

        val words = ArrayList<String>()
        var buffer = ByteArrayOutputStream()
        var offset = 0
        while (offset < value.length) {
            val size = Character.charCount(value.codePointAt(offset))
            val bytes = value.substring(offset, offset + size).toByteArray(Charsets.UTF_8)
            offset += size
            if (buffer.size() + bytes.size > MAX_ENCODED_WORD_BYTES) {
                words.add(encodedWord(String(buffer.toByteArray(), Charsets.UTF_8)))
                buffer = ByteArrayOutputStream()
            }
            buffer.write(bytes)
        }
        if (buffer.size() > 0) {
            words.add(encodedWord(String(buffer.toByteArray(), Charsets.UTF_8)))
        }
        return words.joinToString("$CRLF ")
    }

    private fun encodedWord(value: String): String =
        "=?UTF-8?B?" + Base64Codec.encode(value.toByteArray(Charsets.UTF_8)) + "?="

    fun wrapBase64(bytes: ByteArray): String {
        val encoded = Base64Codec.encode(bytes)
        if (encoded.length <= 76) return encoded
        val sb = StringBuilder()
        var index = 0
        while (index < encoded.length) {
            val end = minOf(index + 76, encoded.length)
            sb.append(encoded, index, end)
            if (end < encoded.length) sb.append(CRLF)
            index = end
        }
        return sb.toString()
    }

    fun references(references: String?, inReplyTo: String?): String? {
        val ids = ArrayList<String>()
        if (!references.isNullOrBlank()) {
            Regex("<[^>]+>").findAll(references).forEach { ids.add(it.value) }
        }
        if (!inReplyTo.isNullOrBlank() && ids.none { it == inReplyTo }) {
            ids.add(inReplyTo)
        }
        return if (ids.isEmpty()) null else ids.joinToString(" ")
    }

    private val SPECIALS = "()<>@,;:.[]\"\\"
}
