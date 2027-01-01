package com.aemail.app.mail

import com.aemail.app.auth.AuthException
import com.aemail.app.auth.GoogleAuthManager
import com.aemail.app.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

class MailRepository(
    private val auth: GoogleAuthManager,
    private val settings: Settings
) {

    @Volatile
    private var cachedToken: String? = null

    @Volatile
    private var cachedAt: Long = 0L

    private suspend fun token(): String {
        val now = System.currentTimeMillis()
        val current = cachedToken
        if (current != null && now - cachedAt < 40 * 60_000L) return current
        val fresh = auth.gmailToken()
        cachedToken = fresh
        cachedAt = now
        return fresh
    }

    private suspend fun <T> withToken(block: suspend (String) -> T): T {
        val first = token()
        return try {
            block(first)
        } catch (e: HttpException) {
            if (e.code == 401) {
                auth.invalidate(first)
                cachedToken = null
                block(token())
            } else {
                throw e
            }
        }
    }

    suspend fun inbox(pageToken: String? = null): Page = withToken { token -> load("INBOX", pageToken, token) }

    suspend fun sent(pageToken: String? = null): Page = withToken { token -> load("SENT", pageToken, token) }

    private suspend fun load(label: String, pageToken: String?, token: String): Page {
        val (ids, next) = GmailApi.listIds(token, label, pageToken, null)
        val items = coroutineScope {
            ids.chunked(8).flatMap { chunk ->
                chunk.map { id ->
                    async(Dispatchers.IO) {
                        runCatching { GmailMapper.toItem(GmailApi.getMessage(token, id)) }.getOrNull()
                    }
                }.awaitAll()
            }
        }.filterNotNull()
        return Page(items, next)
    }

    suspend fun message(id: String): MailDetail = withToken { token ->
        GmailMapper.toDetail(GmailApi.getMessage(token, id))
    }

    suspend fun markRead(id: String, read: Boolean): Result<Unit> = runCatching {
        withToken { token ->
            if (read) {
                GmailApi.modify(token, id, emptyList(), listOf("UNREAD"))
            } else {
                GmailApi.modify(token, id, listOf("UNREAD"), emptyList())
            }
        }
    }

    suspend fun archive(id: String): Result<Unit> = runCatching {
        withToken { token -> GmailApi.modify(token, id, emptyList(), listOf("INBOX")) }
    }

    suspend fun trash(id: String): Result<Unit> = runCatching {
        withToken { token -> GmailApi.trash(token, id) }
    }

    suspend fun send(
        to: String,
        subject: String,
        body: String,
        inReplyTo: String?,
        references: String?,
        threadId: String?
    ): Result<String> = runCatching {
        val from = auth.email() ?: throw AuthException("not signed in")
        val mime = Mime.build(
            OutgoingMail(
                fromAddress = from,
                fromName = "",
                to = to,
                subject = subject,
                body = body,
                inReplyTo = inReplyTo,
                references = references
            )
        )
        withToken { token -> GmailApi.send(token, Mime.toRawParameter(mime), threadId) }
    }

    fun accountEmail(): String? = auth.email() ?: settings.accountEmail
}
