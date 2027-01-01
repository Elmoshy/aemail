package com.aemail.app.imap

import com.aemail.app.mail.Logs
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class ImapException(message: String) : IOException(message)

data class IdleResult(val count: Int, val added: Int)

data class MailboxInfo(val exists: Int, val uidNext: Long)

/**
 * Minimal IMAP client: SSL, XOAUTH2, SELECT INBOX, IDLE and a header fetch.
 *
 * One background reader thread owns the socket, so no server line is ever lost
 * between commands and a blocking read can never kill an IDLE wait. Every line
 * that crosses the socket is kept in a short transcript the diagnostics screen
 * can show.
 */
class ImapClient(
    private val user: String,
    private val token: String,
    private val host: String = "imap.gmail.com",
    private val port: Int = 993
) : AutoCloseable {

    private class Entry(val text: String, val literal: String? = null)

    private val queue = LinkedBlockingQueue<Entry>()
    private val transcript = ArrayDeque<String>()

    private var socket: SSLSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null
    private var tagCounter = 0

    @Volatile
    private var closed = false

    @Volatile var idleStarts = 0; private set
    @Volatile var existsEvents = 0; private set
    @Volatile var lastExistsAt = 0L; private set
    @Volatile var lastIdleAt = 0L; private set
    @Volatile var serverLines = 0; private set

    fun connect() {
        val factory = SSLSocketFactory.getDefault()
        val ssl = factory.createSocket() as? SSLSocket ?: throw ImapException("TLS socket unavailable")
        ssl.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
        ssl.soTimeout = 0 // reads block; the reader thread owns them
        ssl.startHandshake()
        runCatching { ssl.keepAlive = true }
        socket = ssl
        input = BufferedInputStream(ssl.inputStream)
        output = ssl.outputStream
        startReader()
        val greeting = nextLine(CONNECT_TIMEOUT_MS.toLong())
        if (!greeting.startsWith("* OK") && !greeting.startsWith("* PREAUTH")) {
            Logs.add("imap", "greeting rejected: " + greeting.take(160))
            throw ImapException(greeting)
        }
    }

    fun login() {
        val tag = nextTag()
        send("$tag AUTHENTICATE XOAUTH2 ${ImapProtocol.xoauth2(user, token)}")
        try {
            readBlock(tag)
        } catch (e: ImapException) {
            Logs.add("imap", "AUTHENTICATE XOAUTH2 rejected: " + (e.message ?: ""))
            throw ImapException("AUTH rejected: " + (e.message ?: ""))
        }
    }

    fun selectInbox(): MailboxInfo {
        val tag = nextTag()
        send("$tag SELECT INBOX")
        val block = readBlock(tag)
        val exists = Regex("^\\*\\s+(\\d+)\\s+EXISTS", RegexOption.MULTILINE)
            .find(block)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val uidNext = Regex("UIDNEXT\\s+(\\d+)").find(block)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return MailboxInfo(exists, uidNext)
    }

    /**
     * Sends IDLE and waits until the mailbox count differs from [baseline], the
     * idle window closes, or the connection fails. Returns the new count.
     */
    fun idleForNewMail(baseline: Int, timeoutMs: Int): IdleResult? {
        idleStarts++
        lastIdleAt = System.currentTimeMillis()
        val tag = nextTag()
        send("$tag IDLE")
        var current = baseline
        try {
            // Gmail answers "+ idling" before it accepts the DONE command.
            val startDeadline = System.currentTimeMillis() + IDLE_START_TIMEOUT_MS
            while (true) {
                val entry = nextEntry(startDeadline)
                if (entry.text.startsWith("+")) break
                if (ImapProtocol.isTagged(entry.text, tag, "NO") || ImapProtocol.isTagged(entry.text, tag, "BAD")) {
                    throw ImapException(entry.text)
                }
            }
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                val entry = nextEntry(deadline)
                if (entry.text.startsWith("* BYE")) throw ImapException(entry.text)
                if (ImapProtocol.isExpunge(entry.text)) {
                    current = (current - 1).coerceAtLeast(0)
                    continue
                }
                val count = ImapProtocol.existsCount(entry.text)
                if (count != null) {
                    existsEvents++
                    lastExistsAt = System.currentTimeMillis()
                    if (count != current) {
                        send("DONE")
                        runCatching { readBlock(tag) }
                        return IdleResult(count, (count - current).coerceAtLeast(0))
                    }
                }
            }
        } catch (e: SocketTimeoutException) {
            // the idle window closed with no change: end the IDLE cleanly
            send("DONE")
            readBlock(tag)
            return if (current != baseline) IdleResult(current, 0) else null
        }
    }

    fun fetchNewest(sequence: Int): NewMail? {
        val tag = nextTag()
        send("$tag FETCH $sequence (UID X-GM-MSGID BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE)])")
        return ImapProtocol.parseNewMail(readBlock(tag))
    }

    /** All messages in a sequence range, in one round trip. */
    fun fetchRange(fromSequence: Int, toSequence: Int): List<NewMail> {
        if (toSequence < fromSequence) return emptyList()
        val tag = nextTag()
        send("$tag FETCH $fromSequence:$toSequence (UID X-GM-MSGID BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE)])")
        val block = readBlock(tag)
        return ImapProtocol.splitFetchBlock(block).mapNotNull { ImapProtocol.parseNewMail(it) }
    }

    /** The text of every message in a range, in one round trip. */
    fun fetchTexts(fromSequence: Int, toSequence: Int): Map<Int, String> {
        if (toSequence < fromSequence) return emptyMap()
        val tag = nextTag()
        send("$tag FETCH $fromSequence:$toSequence BODY.PEEK[TEXT]")
        val block = readBlock(tag)
        val result = LinkedHashMap<Int, String>()
        for (chunk in ImapProtocol.splitFetchBlock(block)) {
            val sequence = ImapProtocol.sequenceOf(chunk) ?: continue
            val literal = chunk.substringAfter("}\r\n", "")
            if (literal.isNotBlank()) result[sequence] = literal
        }
        return result
    }

    /** The message text straight from IMAP: no quota, no second id to get wrong. */
    fun fetchText(sequence: Int, maxChars: Int = 4000): String? {
        val tag = nextTag()
        send("$tag FETCH $sequence BODY.PEEK[TEXT]")
        val block = readBlock(tag)
        val literal = block.substringAfter("}\r\n", "")
        if (literal.isBlank()) return null
        return literal
            .replace(Regex("=\\r?\\n"), "")
            .replace(Regex("=[0-9A-Fa-f]{2}")) { match ->
                runCatching { match.value.drop(1).toInt(16).toChar().toString() }.getOrDefault(" ")
            }
            .take(maxChars)
    }

    fun transcriptTail(count: Int = 40): String =
        synchronized(transcript) { transcript.toList().takeLast(count).joinToString("\n") }

    /** Reads the "{123}" size at the end of a server line without building a pattern. */
    private fun literalSize(line: String): Int? {
        if (!line.endsWith("}")) return null
        val open = line.lastIndexOf('{')
        if (open < 0 || open == line.length - 2) return null
        return line.substring(open + 1, line.length - 1).toIntOrNull()
    }

    private fun nextTag(): String = "a" + (++tagCounter)

    private fun send(line: String) {
        val stream = output ?: throw ImapException("not connected")
        stream.write((line + "\r\n").toByteArray(Charsets.UTF_8))
        stream.flush()
        note("C: " + if (line.contains("AUTHENTICATE")) "AUTHENTICATE XOAUTH2 <hidden>" else line)
    }

    private fun note(line: String) {
        synchronized(transcript) {
            transcript.addLast(if (line.length > 220) line.take(220) + "…" else line)
            while (transcript.size > TRANSCRIPT_LINES) transcript.removeFirst()
        }
    }

    private fun startReader() {
        val thread = Thread({
            try {
                while (true) {
                    val line = readLineRaw() ?: break
                    var literal: String? = null
                    val size = literalSize(line)
                    if (size != null && size > 0) literal = readBytes(size)
                    serverLines++
                    note("S: " + line)
                    if (line.startsWith("* BYE") || line.contains(" EXISTS")) Logs.add("imap", line.take(160))
                    queue.offer(Entry(line, literal))
                }
            } catch (e: Throwable) {
                if (!closed) {
                    note("reader: " + Logs.describe(e))
                    Logs.add("imap", "reader stopped: " + Logs.describe(e))
                }
            }
            queue.offer(Entry(EOF))
        }, "imap-reader")
        thread.isDaemon = true
        thread.start()
    }

    private fun readLineRaw(): String? {
        val stream = input ?: return null
        val builder = StringBuilder()
        while (true) {
            val byte = stream.read()
            if (byte == -1) return null
            if (byte == '\n'.code) break
            if (byte != '\r'.code) builder.append(byte.toChar())
        }
        return builder.toString()
    }

    private fun readBytes(size: Int): String {
        val stream = input ?: throw ImapException("not connected")
        val buffer = ByteArray(size)
        var read = 0
        while (read < size) {
            val count = stream.read(buffer, read, size - read)
            if (count == -1) throw ImapException("connection closed")
            read += count
        }
        return String(buffer, Charsets.UTF_8)
    }

    private fun nextEntry(deadline: Long): Entry {
        val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(1L)
        val entry = queue.poll(remaining, TimeUnit.MILLISECONDS)
            ?: throw SocketTimeoutException("no server response in " + remaining + "ms")
        if (entry.text === EOF) throw ImapException("connection closed by server")
        return entry
    }

    private fun nextLine(timeoutMs: Long): String = nextEntry(System.currentTimeMillis() + timeoutMs).text

    private fun readBlock(tag: String, timeoutMs: Long = COMMAND_TIMEOUT_MS): String {
        val builder = StringBuilder()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            val entry = nextEntry(deadline)
            builder.append(entry.text).append("\r\n")
            entry.literal?.let { builder.append(it) }
            if (ImapProtocol.isTagged(entry.text, tag, "OK")) return builder.toString()
            if (ImapProtocol.isTagged(entry.text, tag, "NO") || ImapProtocol.isTagged(entry.text, tag, "BAD")) {
                throw ImapException(entry.text)
            }
            if (entry.text.startsWith("+")) {
                // AUTHENTICATE error challenge: answer with an empty line to get the tagged NO.
                send("")
            }
        }
    }

    override fun close() {
        closed = true
        runCatching { send(nextTag() + " LOGOUT") }
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 20000
        private const val COMMAND_TIMEOUT_MS = 30000L
        private const val IDLE_START_TIMEOUT_MS = 30000L
        private const val TRANSCRIPT_LINES = 80
        private const val EOF = "___eof___"
    }
}
