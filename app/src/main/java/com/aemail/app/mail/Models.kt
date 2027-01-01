package com.aemail.app.mail

data class MailItem(
    val id: String,
    val threadId: String,
    val fromName: String,
    val fromAddress: String,
    val subject: String,
    val snippet: String,
    val dateMs: Long,
    val unread: Boolean,
    val starred: Boolean
)

data class MailAttachment(
    val filename: String,
    val mimeType: String,
    val size: Int
)

data class MailDetail(
    val item: MailItem,
    val to: String,
    val cc: String,
    val html: String?,
    val text: String?,
    val messageId: String?,
    val references: String?,
    val attachments: List<MailAttachment>
)

data class Page(val items: List<MailItem>, val next: String?)
