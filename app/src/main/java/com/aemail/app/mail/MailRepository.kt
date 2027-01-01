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

    /** Message rows already fetched, so a refresh only pays for what is new. */
    private val items = object : LinkedHashMap<String, MailItem>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MailItem>?): Boolean =
            size > 300
    }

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
        synchronized(items) { items.clear() }
    }

    private suspend fun item(id: String, token: String): MailItem? {
        synchronized(items) { items[id] }?.let { return it }
        val fetched = try {
            GmailMapper.toItem(GmailApi.getMessage(token, id, "metadata"))
        } catch (e: HttpException) {
            if (e.code == 401 || e.rateLimited) throw e
            return null
        } catch (e: java.io.IOException) {
            return null
        }
        if (fetched.id.isBlank()) return null
        synchronized(items) { items[id] = fetched }
        return fetched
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
        // the label alone can leave a trashed copy behind: say it in the query too
        retrying { withToken { token -> load("INBOX", pageToken, token, INBOX_QUERY) } }
    }

    suspend fun trashList(pageToken: String? = null): Page = io {
        retrying { withToken { token -> load("TRASH", pageToken, token) } }
    }

    suspend fun sent(pageToken: String? = null): Page = io {
        retrying { withToken { token -> load("SENT", pageToken, token, SENT_QUERY) } }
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
                async(Dispatchers.IO) { item(id, token) }
            }.awaitAll()
        }
    }.filterNotNull()

    private suspend fun load(
        label: String,
        pageToken: String?,
        token: String,
        query: String? = null
    ): Page {
        val (ids, next) = GmailApi.listIds(token, label, pageToken, query)
        val items = coroutineScope {
            ids.chunked(8).flatMap { chunk ->
                chunk.map { id ->
                    async(Dispatchers.IO) { item(id, token) }
                }.awaitAll()
            }
        }.filterNotNull()
        return Page(items, next)
    }

    suspend fun message(id: String): MailDetail = io {
        withToken { token -> GmailMapper.toDetail(GmailApi.getMessage(token, id)) }
    }

    /** Every change says in the log what the server answered, and drops the cached row. */
    private suspend fun logged(label: String, id: String, block: suspend () -> Unit): Result<Unit> {
        val result = runCatching { block() }
        result.onSuccess {
            forget(id)
            Logs.add("gmail", label + " " + id + " -> ok")
        }.onFailure {
            Logs.add("gmail", label + " " + id + " -> " + Logs.describe(it))
        }
        return result
    }

    suspend fun markRead(id: String, read: Boolean): Result<Unit> = runCatching {
        forget(id)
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

    fun clearCache() {
        synchronized(items) { items.clear() }
    }

    fun forget(id: String) {
        synchronized(items) { items.remove(id) }
    }

    suspend fun archive(id: String): Result<Unit> = logged("archive", id) {
        io { withToken { token -> GmailApi.modify(token, id, emptyList(), listOf("INBOX")) } }
    }

    suspend fun spam(id: String): Result<Unit> = logged("spam", id) {
        io { withToken { token -> GmailApi.modify(token, id, listOf("SPAM"), listOf("INBOX")) } }
    }

    suspend fun trash(id: String): Result<Unit> = logged("trash", id) {
        io { withToken { token -> GmailApi.trash(token, id) } }
    }

    suspend fun restore(id: String): Result<Unit> = logged("restore", id) {
        io { withToken { token -> GmailApi.modify(token, id, listOf("INBOX"), listOf("TRASH")) } }
    }

    suspend fun deleteForever(id: String): Result<Unit> = logged("delete", id) {
        io {
            // messages.delete is the one Gmail call that needs the full-mail scope.
            // gmail.modify gets HTTP 403 insufficientPermissions, so never use token() here.
            Logs.add("gmail", "DELETE messages/" + id + " scope=mail.full")
            try {
                GmailApi.deleteForever(auth.imapToken(), id)
            } catch (e: HttpException) {
                if (e.code != 401 && e.code != 403) throw e
                Logs.add("gmail", "delete " + id + " -> HTTP " + e.code + ", refreshing token and retrying once")
                invalidateToken()
                GmailApi.deleteForever(auth.imapToken(), id)
            }
        }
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

        /** An inbox message is one that is in the inbox and nowhere else. */
        const val INBOX_QUERY = "-in:trash -in:spam"
        const val SENT_QUERY = "-in:trash -in:spam"
    }
}
