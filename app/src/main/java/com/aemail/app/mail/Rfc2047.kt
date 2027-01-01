package com.aemail.app.mail


/** Decodes RFC 2047 encoded words ("=?UTF-8?B?...?=") found in headers. */
object Rfc2047 {

    private val PATTERN: Regex? by lazy {
        runCatching { Regex("=\\?([^?]+)\\?([BbQq])\\?([^?]*)\\?=") }.getOrNull()
    }

    fun decode(value: String): String {
        if (!value.contains("=?")) return value

        val parts = ArrayList<Pair<Boolean, String>>()
        var last = 0
        for (match in (PATTERN ?: return value).findAll(value)) {
            if (match.range.first > last) {
                parts.add(false to value.substring(last, match.range.first))
            }
            parts.add(true to match.value)
            last = match.range.last + 1
        }
        if (last < value.length) parts.add(false to value.substring(last))

        val out = StringBuilder()
        for (index in parts.indices) {
            val (encoded, text) = parts[index]
            if (encoded) {
                out.append(decodeWord(text))
            } else {
                val betweenWords = index > 0 && parts[index - 1].first &&
                    index < parts.size - 1 && parts[index + 1].first
                if (!(betweenWords && text.isBlank())) out.append(text)
            }
        }
        return out.toString()
    }

    private fun decodeWord(word: String): String {
        val match = (PATTERN ?: return word).matchEntire(word) ?: return word
        val charset = match.groupValues[1]
        val encoding = match.groupValues[2].uppercase()
        val data = match.groupValues[3]
        return runCatching {
            val bytes = if (encoding == "B") {
                Base64Codec.decode(data)
            } else {
                decodeQuotedPrintable(data)
            }
            String(bytes, charsetOf(charset))
        }.getOrElse { word }
    }

    private fun decodeQuotedPrintable(data: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var index = 0
        while (index < data.length) {
            val ch = data[index]
            if (ch == '_') {
                out.write(' '.code)
                index++
            } else if (ch == '=' && index + 2 < data.length) {
                val hex = data.substring(index + 1, index + 3)
                val value = hex.toIntOrNull(16)
                if (value != null) {
                    out.write(value)
                    index += 3
                } else {
                    out.write(ch.code)
                    index++
                }
            } else {
                out.write(ch.code)
                index++
            }
        }
        return out.toByteArray()
    }

    private fun charsetOf(name: String): java.nio.charset.Charset =
        runCatching { java.nio.charset.Charset.forName(name.trim()) }.getOrDefault(Charsets.UTF_8)
}
