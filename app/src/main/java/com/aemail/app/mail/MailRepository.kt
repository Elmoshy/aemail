package com.aemail.app.mail

import com.aemail.app.auth.AuthException
import com.aemail.app.auth.GoogleAuthManager
import com.aemail.app.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/** Token could not be refreshed: the user has to sign in again. */
class AuthExpiredException(message: String) : Exception(message)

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

    fun invalidateToken() {
        cachedToken = null
        cachedAt = 0L
    }

    private suspend fun <T> withToken(block: suspend (String) -> T): T {
        val first = token()
        return try {
            block(first)
        } catch (e: HttpException) {
            if (e.code != 401) throw e
            Logs.add("auth", "401 from Gmail API, refreshing the token")
            auth.invalidate(first)
            cachedToken = null
            try {
                block(token())
            } catch (second: HttpException) {
                if (second.code == 401) throw AuthExpiredException("HTTP 401: " + second.body.take(300))
                throw second
            }
        }
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    /** Gmail rate limits pass: wait a little and ask again instead of failing the screen. */
    private suspend fun <T> retrying(block: suspend () -> T): T {
        var wait = 3000L
        var failure: HttpException? = null
        for (attempt in 0 until 3) {
            try {
                return block()
            } catch (e: HttpException) {
                if (!e.rateLimited) throw e
                failure = e
                Logs.add("gmail", "rate limited, retrying in " + wait + "ms")
                if (attempt < 2) delay(wait)
                wait *= 2
            }
        }
        throw failure ?: IllegalStateException("rate limited")
    }

    suspend fun inbox(pageToken: String? = null): Page = io {
        retrying { withToken { token -> load("INBOX", pageToken, token) } }
    }

    suspend fun trashList(pageToken: String? = null): Page = io {
        retrying { withToken { token -> load("TRASH", pageToken, token) } }
    }

    suspend fun sent(pageToken: String? = null): Page = io {
        retrying { withToken { token -> load("SENT", pageToken, token) } }
    }

    suspend fun archiveList(pageToken: String? = null): Page = io {
        retrying { withToken { token -> loadQuery(ARCHIVE_QUERY, pageToken, token) } }
    }

    suspend fun spamList(pageToken: String? = null): Page = io {
        retrying { withToken { token -> load("SPAM", pageToken, token) } }
    }

    private suspend fun loadQuery(query: String, pageToken: String?, token: String): Page {
        val (ids, next) = GmailApi.listByQuery(token, query, pageToken)
        return Page(fetchAll(ids, token), next)
    }

    private suspend fun fetchAll(ids: List<String>, token: String): List<MailItem> = coroutineScope {
        ids.chunked(8).flatMap { chunk ->
            chunk.map { id ->
                async(Dispatchers.IO) {
                    runCatching { GmailMapper.toItem(GmailApi.getMessage(token, id, "metadata")) }
                        .onFailure { Logs.add("gmail", "message $id: " + Logs.describe(it)) }
                        .getOrNull()
                }
            }.awaitAll()
        }
    }.filterNotNull()

    private suspend fun load(label: String, pageToken: String?, token: String): Page {
        val (ids, next) = GmailApi.listIds(token, label, pageToken, null)
        val items = coroutineScope {
            ids.chunked(8).flatMap { chunk ->
                chunk.map { id ->
                    async(Dispatchers.IO) {
                        runCatching { GmailMapper.toItem(GmailApi.getMessage(token, id, "metadata")) }
                            .onFailure { Logs.add("gmail", "message $id: " + Logs.describe(it)) }
                            .getOrNull()
                    }
                }.awaitAll()
            }
        }.filterNotNull()
        return Page(items, next)
    }

    suspend fun message(id: String): MailDetail = io {
        withToken { token -> GmailMapper.toDetail(GmailApi.getMessage(token, id)) }
    }

    suspend fun markRead(id: String, read: Boolean): Result<Unit> = runCatching {
        io {
            withToken { token ->
                if (read) {
                    GmailApi.modify(token, id, emptyList(), listOf("UNREAD"))
                } else {
                    GmailApi.modify(token, id, listOf("UNREAD"), emptyList())
                }
            }
        }
    }

    suspend fun archive(id: String): Result<Unit> = runCatching {
        io { withToken { token -> GmailApi.modify(token, id, emptyList(), listOf("INBOX")) } }
    }

    suspend fun spam(id: String): Result<Unit> = runCatching {
        io { withToken { token -> GmailApi.modify(token, id, listOf("SPAM"), listOf("INBOX")) } }
    }

    suspend fun trash(id: String): Result<Unit> = runCatching {
        io { withToken { token -> GmailApi.trash(token, id) } }
    }

    suspend fun restore(id: String): Result<Unit> = runCatching {
        io { withToken { token -> GmailApi.modify(token, id, listOf("INBOX"), listOf("TRASH")) } }
    }

    suspend fun deleteForever(id: String): Result<Unit> = runCatching {
        io { withToken { token -> GmailApi.deleteForever(token, id) } }
    }

    suspend fun send(
        to: String,
        subject: String,
        body: String,
        inReplyTo: String?,
        references: String?,
        threadId: String?
    ): Result<String> = runCatching {
        io {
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
    }

    fun accountEmail(): String? = auth.email() ?: settings.accountEmail

    companion object {
        /** Everything that left the inbox and is not trashed or marked spam. */
        const val ARCHIVE_QUERY = "-in:inbox -in:trash -in:spam -in:sent"
    }
}
