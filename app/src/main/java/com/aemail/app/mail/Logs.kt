package com.aemail.app.mail

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small on-device log so a failure can be read from Settings instead of guessed. */
object Logs {

    private const val MAX_LINES = 300
    private const val MAX_FILE_BYTES = 128 * 1024

    private val lines = ArrayDeque<String>()
    private var file: File? = null

    fun init(context: Context) {
        if (file == null) file = File(context.filesDir, "aemail.log")
    }

    private var lastMessage: String? = null
    private var lastAt: Long = 0L

    @Synchronized
    fun add(tag: String, message: String) {
        val now = System.currentTimeMillis()
        if (message == lastMessage && now - lastAt < 2000L) return
        lastMessage = message
        lastAt = now
        val stamp = SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(Date())
        val line = "$stamp [$tag] $message"
        lines.addLast(line)
        while (lines.size > MAX_LINES) lines.removeFirst()
        runCatching {
            val target = file ?: return
            if (target.exists() && target.length() > MAX_FILE_BYTES) target.delete()
            target.appendText(line + "\n")
        }
    }

    fun add(tag: String, error: Throwable) {
        add(tag, describe(error))
    }

    fun stack(error: Throwable): String =
        runCatching { error.stackTraceToString().take(3000) }.getOrDefault(describe(error))

    fun describe(error: Throwable): String {
        val builder = StringBuilder()
        builder.append(error.javaClass.simpleName)
        error.message?.takeIf { it.isNotBlank() }?.let { builder.append(": ").append(it) }
        if (error is HttpException) {
            builder.append(" | HTTP ").append(error.code)
            if (error.body.isNotBlank()) builder.append(" ").append(error.body.take(400))
        }
        var cause = error.cause
        var depth = 0
        while (cause != null && depth < 3) {
            builder.append(" <- ").append(cause.javaClass.simpleName)
            cause.message?.takeIf { it.isNotBlank() }?.let { builder.append(": ").append(it) }
            cause = cause.cause
            depth++
        }
        return builder.toString()
    }

    @Synchronized
    fun read(): String {
        val fromFile = runCatching { file?.takeIf { it.exists() }?.readText().orEmpty() }.getOrDefault("")
        return if (fromFile.isNotBlank()) fromFile.trim() else lines.joinToString("\n")
    }

    @Synchronized
    fun clear() {
        lines.clear()
        runCatching { file?.delete() }
    }
}
