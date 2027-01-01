package com.aemail.app.mail

/**
 * Base64 that works from Android 5 up. java.util.Base64 needs Android 8, and
 * android.util.Base64 does not exist off-device, so the app carries its own.
 */
object Base64Codec {

    private const val STD = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val URL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun encode(data: ByteArray, urlSafe: Boolean = false, padding: Boolean = true): String {
        val alphabet = if (urlSafe) URL else STD
        val out = StringBuilder((data.size + 2) / 3 * 4)
        var index = 0
        while (index < data.size) {
            val b0 = data[index].toInt() and 0xFF
            val b1 = if (index + 1 < data.size) data[index + 1].toInt() and 0xFF else -1
            val b2 = if (index + 2 < data.size) data[index + 2].toInt() and 0xFF else -1
            out.append(alphabet[b0 shr 2])
            out.append(alphabet[((b0 and 0x03) shl 4) or (if (b1 >= 0) b1 shr 4 else 0)])
            if (b1 >= 0) {
                out.append(alphabet[((b1 and 0x0F) shl 2) or (if (b2 >= 0) b2 shr 6 else 0)])
            } else if (padding) {
                out.append('=')
            }
            if (b2 >= 0) {
                out.append(alphabet[b2 and 0x3F])
            } else if (padding) {
                out.append('=')
            }
            index += 3
        }
        return out.toString()
    }

    fun encodeUrl(data: ByteArray, padding: Boolean = false): String = encode(data, urlSafe = true, padding = padding)

    fun decode(text: String): ByteArray {
        val clean = text.filter { it != '\n' && it != '\r' && it != ' ' && it != '\t' }
        val out = java.io.ByteArrayOutputStream(clean.length * 3 / 4 + 3)
        var buffer = 0
        var bits = 0
        for (char in clean) {
            if (char == '=') break
            val value = STD.indexOf(char).let { if (it >= 0) it else URL.indexOf(char) }
            if (value < 0) continue
            buffer = (buffer shl 6) or value
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }
}
