package com.aemail.app.imap

import com.aemail.app.mail.Base64Codec
import com.aemail.app.mail.Rfc2047

data class NewMail(
    val gmailId: String?,
    val from: String,
    val subject: String,
    val uid: Long? = null,
    val sequence: Int? = null
)

/** Pure IMAP response parsing, unit-testable on the JVM. */
object ImapProtocol {

    fun xoauth2(user: String, token: String): String {
        val raw = "user=" + user + "\u0001auth=Bearer " + token + "\u0001\u0001"
        return Base64Codec.encode(raw.toByteArray(Charsets.UTF_8))
    }

    fun existsCount(line: String): Int? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("*")) return null
        val match = Regex("^\\*\\s+(\\d+)\\s+EXISTS$").find(trimmed) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    fun isExpunge(line: String): Boolean {
        val parts = line.trim().split(' ')
        return parts.size == 3 && parts[0] == "*" && parts[1].toIntOrNull() != null && parts[2] == "EXPUNGE"
    }

    fun isNewer(id: String, last: String): Boolean {
        val a = id.toBigIntegerOrNull(16) ?: return false
        val b = last.toBigIntegerOrNull(16) ?: return true
        return a > b
    }

    fun isTagged(line: String, tag: String, code: String): Boolean {
        val trimmed = line.trim()
        if (!trimmed.startsWith("$tag ")) return false
        return trimmed.substring(tag.length + 1).trim().startsWith(code, ignoreCase = true)
    }

    fun headerValue(block: String, name: String): String? = headers(block)[name.lowercase()]

    fun headers(block: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        var current: String? = null
        for (line in block.split("\r\n")) {
            if (line.isEmpty()) {
                current = null
                continue
            }
            if ((line.startsWith(" ") || line.startsWith("\t")) && current != null) {
                result[current] = (result[current] ?: "") + " " + line.trim()
                continue
            }
            val index = line.indexOf(':')
            if (index <= 0) {
                current = null
                continue
            }
            val key = line.substring(0, index).trim().lowercase()
            val value = line.substring(index + 1).trim()
            result[key] = if (result.containsKey(key)) (result[key] ?: "") + " " + value else value
            current = key
        }
        return result
    }

    /** One FETCH can answer with several messages; each starts with its own untagged line. */
    fun splitFetchBlock(block: String): List<String> {
        val chunks = ArrayList<String>()
        val builder = StringBuilder()
        for (line in block.split("\r\n")) {
            if (line.startsWith("* ") && line.contains(" FETCH")) {
                if (builder.isNotEmpty()) chunks.add(builder.toString())
                builder.setLength(0)
            }
            builder.append(line).append("\r\n")
        }
        if (builder.isNotEmpty()) chunks.add(builder.toString())
        return chunks
    }

    fun sequenceOf(chunk: String): Int? {
        val line = chunk.lineSequence().firstOrNull { it.startsWith("* ") } ?: return null
        val parts = line.trim().split(' ')
        if (parts.size < 3 || parts[2] != "FETCH") return null
        return parts[1].toIntOrNull()
    }

    fun parseNewMail(block: String): NewMail? {
        val fields = headers(block)
        val from = fields["from"]?.let { Rfc2047.decode(it) }
        val subject = fields["subject"]?.let { Rfc2047.decode(it) }
        if (from == null && subject == null) return null
        val gmailId = Regex("X-GM-MSGID\\s+(\\d+)").find(block)?.groupValues?.get(1)
            ?.let { decimal -> runCatching { java.math.BigInteger(decimal).toString(16) }.getOrDefault(decimal) }
        val uid = Regex("\\bUID\\s+(\\d+)").find(block)?.groupValues?.get(1)?.toLongOrNull()
        val sequence = Regex("^\\*\\s+(\\d+)\\s+FETCH").find(block)?.groupValues?.get(1)?.toIntOrNull()
        return NewMail(
            gmailId = gmailId,
            from = displayName(from.orEmpty()),
            subject = subject.orEmpty(),
            uid = uid,
            sequence = sequence
        )
    }

    fun displayName(from: String): String {
        val open = from.indexOf('<')
        val name = if (open > 0) from.substring(0, open).trim().trim('"') else from.trim()
        return name.ifBlank { from.trim() }
    }
}
