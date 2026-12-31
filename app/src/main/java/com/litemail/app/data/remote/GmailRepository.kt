package com.litemail.app.data.remote

import android.util.Base64
import com.litemail.app.data.auth.GoogleAuthManager
import com.litemail.app.data.local.EmailDao
import com.litemail.app.data.model.EmailMessage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import java.nio.charset.StandardCharsets

class GmailRepository(
    private val authManager: GoogleAuthManager,
    private val api: GmailApiService,
    private val dao: EmailDao
) {
    fun observeInbox(): Flow<List<EmailMessage>> = dao.observeInbox()

    suspend fun getMessageById(id: String): EmailMessage? = dao.getById(id)

    suspend fun refreshInbox(maxResults: Int = 25, query: String? = null): Result<List<EmailMessage>> =
        runCatching {
            val token = authManager.getAccessToken()
                ?: error("Not signed in to Google account")
            val authHeader = "Bearer $token"
            val list = api.listMessages(
                authHeader = authHeader,
                labelId = "INBOX",
                maxResults = maxResults,
                query = query?.takeIf { it.isNotBlank() }
            )
            val refs = list.messages.orEmpty()
            if (refs.isEmpty()) {
                return@runCatching emptyList()
            }

            // Fetch full messages concurrently for snappy Checker-Plus-like speed
            val messages = coroutineScope {
                refs.map { ref ->
                    async {
                        runCatching { api.getMessage(authHeader, ref.id) }
                            .getOrNull()
                            ?.toDomain()
                    }
                }.awaitAll().filterNotNull()
            }

            dao.upsertAll(messages)
            messages
        }

    suspend fun fetchLatestUnread(maxResults: Int = 3): Result<List<EmailMessage>> = runCatching {
        val token = authManager.getAccessToken() ?: error("Not signed in")
        val authHeader = "Bearer $token"
        val list = api.listMessages(
            authHeader = authHeader,
            labelId = "INBOX",
            maxResults = maxResults,
            query = "is:unread"
        )
        val refs = list.messages.orEmpty()
        val fetched = coroutineScope {
            refs.map { ref ->
                async {
                    runCatching { api.getMessage(authHeader, ref.id) }
                        .getOrNull()
                        ?.toDomain()
                }
            }.awaitAll().filterNotNull()
        }
        if (fetched.isNotEmpty()) {
            dao.upsertAll(fetched)
        }
        fetched
    }

    suspend fun markRead(id: String, read: Boolean): Result<Unit> = runCatching {
        val token = authManager.getAccessToken() ?: error("Not signed in")
        dao.setUnread(id, !read)
        api.modifyMessage(
            authHeader = "Bearer $token",
            id = id,
            body = if (read) {
                ModifyMessageRequest(removeLabelIds = listOf("UNREAD"))
            } else {
                ModifyMessageRequest(addLabelIds = listOf("UNREAD"))
            }
        )
    }

    suspend fun archive(id: String): Result<Unit> = runCatching {
        val token = authManager.getAccessToken() ?: error("Not signed in")
        dao.deleteById(id)
        api.modifyMessage(
            authHeader = "Bearer $token",
            id = id,
            body = ModifyMessageRequest(removeLabelIds = listOf("INBOX"))
        )
    }

    suspend fun trash(id: String): Result<Unit> = runCatching {
        val token = authManager.getAccessToken() ?: error("Not signed in")
        dao.deleteById(id)
        api.trashMessage(authHeader = "Bearer $token", id = id)
    }

    suspend fun sendEmail(
        to: String,
        subject: String,
        body: String,
        threadId: String? = null
    ): Result<Unit> = runCatching {
        val token = authManager.getAccessToken() ?: error("Not signed in")
        val fromEmail = authManager.getSignedInAccount()?.email.orEmpty()
        val rawMime = buildString {
            append("From: $fromEmail\r\n")
            append("To: $to\r\n")
            append("Subject: $subject\r\n")
            append("MIME-Version: 1.0\r\n")
            append("Content-Type: text/plain; charset=\"UTF-8\"\r\n\r\n")
            append(body)
        }
        val encoded = Base64.encodeToString(
            rawMime.toByteArray(StandardCharsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        api.sendMessage(
            authHeader = "Bearer $token",
            body = SendMessageRequest(raw = encoded, threadId = threadId)
        )
    }

    suspend fun clearLocalCache() = dao.clearAll()

    private fun GmailMessageDto.toDomain(): EmailMessage {
        val headers = payload?.headers.orEmpty()
        val fromRaw = headers.firstOrNull { it.name.equals("From", ignoreCase = true) }?.value.orEmpty()
        val (senderName, senderEmail) = parseFrom(fromRaw)
        val subject = headers.firstOrNull { it.name.equals("Subject", ignoreCase = true) }?.value
            ?.takeIf { it.isNotBlank() } ?: "(No subject)"
        val labels = labelIds.orEmpty()
        val html = extractBody(payload, "text/html").orEmpty()
        val text = extractBody(payload, "text/plain").orEmpty()
        val ts = internalDate?.toLongOrNull() ?: System.currentTimeMillis()

        return EmailMessage(
            id = id,
            threadId = threadId ?: id,
            senderName = senderName,
            senderEmail = senderEmail,
            subject = subject,
            snippet = snippet.orEmpty(),
            bodyHtml = html,
            bodyText = text.ifBlank { snippet.orEmpty() },
            timestampMs = ts,
            isUnread = labels.contains("UNREAD"),
            isStarred = labels.contains("STARRED"),
            labelIdsCsv = labels.joinToString(",")
        )
    }

    private fun parseFrom(raw: String): Pair<String, String> {
        val match = Regex("^\"?([^\"<]+?)\"?\\s*<([^>]+)>$").find(raw.trim())
        return if (match != null) {
            val name = match.groupValues[1].trim()
            val email = match.groupValues[2].trim()
            name.ifBlank { email } to email
        } else {
            val clean = raw.trim().ifBlank { "Unknown" }
            clean to clean
        }
    }

    private fun extractBody(part: MessagePayloadDto?, mimeType: String): String? {
        if (part == null) return null
        if (part.mimeType.equals(mimeType, ignoreCase = true) && !part.body?.data.isNullOrBlank()) {
            return decodeBase64Url(part.body!!.data!!)
        }
        part.parts.orEmpty().forEach { child ->
            val found = extractBody(child, mimeType)
            if (!found.isNullOrBlank()) return found
        }
        return null
    }

    private fun decodeBase64Url(encoded: String): String {
        val bytes = Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return String(bytes, StandardCharsets.UTF_8)
    }
}
