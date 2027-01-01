package com.aemail.app.mail

/**
 * Finds a one-time code inside a message, entirely on the device.
 * No network, no model: keywords + digit runs + distance, and it stays quiet
 * unless it is reasonably sure.
 */
object OtpDetector {

    private val KEYWORDS = listOf(
        "verification code", "security code", "confirmation code", "one-time", "one time",
        "passcode", "password", "otp", "code", "pin",
        "sign in", "signing in", "log in", "login", "verify", "verification",
        "رمز التحقق", "رمز الدخول", "رمز التأكيد", "كود التحقق", "كود الدخول", "كود التأكيد",
        "رمز", "كود", "تحقق", "تأكيد"
    )

    /** Built lazily: a pattern that fails to compile must never take the app down. */
    private val DIGITS: Regex? by lazy {
        runCatching { Regex("(?<![0-9])([0-9]{4,8})(?![0-9])") }
            .recoverCatching { Regex("[0-9]{4,8}") }
            .getOrNull()
    }
    private const val MAX_DISTANCE = 120

    /** True when the text looks like it is about a code, so we only fetch bodies for those. */
    fun hasKeyword(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()
        return KEYWORDS.any { lower.contains(it) }
    }

    fun find(text: String): String? {
        if (text.isBlank()) return null
        val normalized = joinGroupedDigits(normalizeDigits(text))
        val lower = normalized.lowercase()

        val anchors = keywordPositions(lower)
        if (anchors.isEmpty()) return null

        val digits = DIGITS ?: return null
        val candidates = digits.findAll(normalized)
            .map { match -> match.groupValues[1] to match.range.first }
            .filter { (value, _) -> !looksLikeYear(value) }
            .toList()
        if (candidates.isEmpty()) return null

        var best: String? = null
        var bestScore = Int.MAX_VALUE
        for ((value, position) in candidates) {
            for ((keywordStart, keywordLength) in anchors) {
                val keywordEnd = keywordStart + keywordLength
                val gap = if (position >= keywordEnd) {
                    position - keywordEnd
                } else {
                    keywordStart - (position + value.length)
                }
                val distance = if (gap < 0) 0 else gap
                if (distance > MAX_DISTANCE) continue
                // closer wins; on a tie the longer code wins
                val score = distance * 10 - value.length
                if (score < bestScore) {
                    bestScore = score
                    best = value
                }
            }
        }
        return best
    }

    private fun keywordPositions(lower: String): List<Pair<Int, Int>> {
        val found = ArrayList<Pair<Int, Int>>()
        for (keyword in KEYWORDS) {
            if (keyword.all { it.code < 128 }) {
                val pattern = runCatching { Regex("\\b" + Regex.escape(keyword) + "\\b") }.getOrNull()
                    ?: continue
                for (match in pattern.findAll(lower)) {
                    found.add(match.range.first to keyword.length)
                }
            } else {
                var index = lower.indexOf(keyword)
                while (index >= 0) {
                    found.add(index to keyword.length)
                    index = lower.indexOf(keyword, index + 1)
                }
            }
        }
        return found
    }

    private fun looksLikeYear(value: String): Boolean {
        if (value.length != 4) return false
        val number = value.toIntOrNull() ?: return false
        return number in 1900..2100
    }

    /**
     * "442 118" and "442-118" are one code: a short run of digits split by spaces or
     * dashes is joined when the whole run is 4 to 8 digits.
     */
    private fun joinGroupedDigits(text: String): String {
        val out = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            if (!text[index].isDigit()) {
                out.append(text[index])
                index++
                continue
            }
            var cursor = index
            val digits = StringBuilder()
            var sawSeparator = false
            while (cursor < text.length) {
                val char = text[cursor]
                if (char.isDigit()) {
                    digits.append(char)
                    cursor++
                } else if ((char == ' ' || char == '-' || char == '\u00A0' || char == '\u2011') &&
                    digits.isNotEmpty() && cursor + 1 < text.length && text[cursor + 1].isDigit()
                ) {
                    sawSeparator = true
                    cursor++
                } else {
                    break
                }
            }
            while (cursor > index && !text[cursor - 1].isDigit()) cursor--
            val grouped = sawSeparator && isSplitCode(text.substring(index, cursor))
            if (grouped) {
                out.append(digits)
            } else {
                out.append(text, index, cursor)
            }
            index = cursor
        }
        return out.toString()
    }

    private fun isSplitCode(run: String): Boolean {
        val groups = run.split(' ', '-', '\u00A0', '\u2011')
        return groups.size == 2 &&
            groups.all { it.length in 3..4 } &&
            !groups.all { looksLikeYear(it) }
    }

    private fun normalizeDigits(text: String): String {
        val builder = StringBuilder(text.length)
        for (char in text) {
            val mapped = when (char) {
                in '\u0660'..'\u0669' -> '0' + (char - '\u0660')
                in '\u06F0'..'\u06F9' -> '0' + (char - '\u06F0')
                else -> char
            }
            builder.append(mapped)
        }
        return builder.toString()
    }
}
