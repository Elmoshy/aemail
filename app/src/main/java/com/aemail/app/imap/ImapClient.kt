package com.aemail.app.imap

import java.io.BufferedInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class ImapException(message: String) : IOException(message)

data class MailboxInfo(val exists: Int, val uidNext: Long)

/**
 * Minimal IMAP client: SSL, XOAUTH2, SELECT INBOX, IDLE and a header fetch.
 * Only what a push notification needs, so the app stays small.
 */
class ImapClient(
    private val user: String,
    private val token: String,
    private val host: String = "imap.gmail.com",
    private val port: Int = 993
) : AutoCloseable {

    private var socket: SSLSocket? = null
    private var input: BufferedInputStream? = null
    private var output: OutputStream? = null
    private var tagCounter = 0

    fun connect() {
        val plain = SSLSocketFactory.getDefault().createSocket()
        val ssl = plain as? SSLSocket ?: throw ImapException("TLS socket unavailable")
        ssl.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
        ssl.soTimeout = CONNECT_TIMEOUT_MS
        ssl.startHandshake()
        runCatching { ssl.keepAlive = true }
        socket = ssl
        input = BufferedInputStream(ssl.inputStream)
        output = ssl.outputStream
        val greeting = readLine()
        if (!greeting.startsWith("* OK") && !greeting.startsWith("* PREAUTH")) {
            throw ImapException(greeting)
        }
    }

    fun login() {
        val tag = nextTag()
        send("$tag AUTHENTICATE XOAUTH2 ${ImapProtocol.xoauth2(user, token)}")
        readBlock(tag)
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
     * Sends IDLE and blocks until the mailbox holds more than [baseline] messages,
     * the idle timeout passes, or the connection fails. Returns the new count.
     */
    fun idleForNewMail(baseline: Int, timeoutMs: Int): Int? {
        val tag = nextTag()
        send("$tag IDLE")
        var result: Int? = null
        try {
            var waiting = true
            while (waiting) {
                val line = readLine()
                if (line.startsWith("+")) {
                    waiting = false
                } else if (ImapProtocol.isTagged(line, tag, "NO") || ImapProtocol.isTagged(line, tag, "BAD")) {
                    throw ImapException(line)
                }
            }
            socket?.let { it.soTimeout = timeoutMs }
            while (result == null) {
                val line = readLine()
                if (line.startsWith("* BYE")) throw ImapException(line)
                val count = ImapProtocol.existsCount(line)
                if (count != null && count > baseline) result = count
            }
        } catch (e: SocketTimeoutException) {
            result = null
        } finally {
            socket?.let { it.soTimeout = READ_TIMEOUT_MS }
        }
        send("DONE")
        readBlock(tag)
        return result
    }

    fun fetchNewest(sequence: Int): NewMail? {
        val tag = nextTag()
        send("$tag FETCH $sequence (UID X-GM-MSGID BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE)])")
        val block = readBlock(tag)
        return ImapProtocol.parseNewMail(block)
    }

    private fun nextTag(): String = "a" + (++tagCounter)

    private fun send(line: String) {
        val stream = output ?: throw ImapException("not connected")
        stream.write((line + "\r\n").toByteArray(Charsets.UTF_8))
        stream.flush()
    }

    private fun readLine(): String {
        val stream = input ?: throw ImapException("not connected")
        val builder = StringBuilder()
        while (true) {
            val byte = stream.read()
            if (byte == -1) throw ImapException("connection closed")
            if (byte == '\n'.code) break
            if (byte != '\r'.code) builder.append(byte.toChar())
        }
        return builder.toString()
    }

    private fun readBlock(tag: String): String {
        val stream = input ?: throw ImapException("not connected")
        val builder = StringBuilder()
        while (true) {
            val line = readLine()
            builder.append(line).append("\r\n")
            if (ImapProtocol.isTagged(line, tag, "OK")) return builder.toString()
            if (ImapProtocol.isTagged(line, tag, "NO") || ImapProtocol.isTagged(line, tag, "BAD")) {
                throw ImapException(line)
            }
            if (line.startsWith("+")) {
                // AUTHENTICATE error challenge: answer with an empty line to get the tagged NO.
                send("")
                continue
            }
            val literal = Regex("\\{(\\d+)\\}$").find(line)
            if (literal != null) {
                val size = literal.groupValues[1].toIntOrNull() ?: 0
                if (size > 0) {
                    val buffer = ByteArray(size)
                    var read = 0
                    while (read < size) {
                        val count = stream.read(buffer, read, size - read)
                        if (count == -1) throw ImapException("connection closed")
                        read += count
                    }
                    builder.append(String(buffer, Charsets.UTF_8))
                }
            }
        }
    }

    override fun close() {
        runCatching { send("${nextTag()} LOGOUT") }
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 20000
        private const val READ_TIMEOUT_MS = 20000
    }
}
