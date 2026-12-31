package com.litemail.app.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "emails")
data class EmailMessage(
    @PrimaryKey val id: String,
    val threadId: String,
    val senderName: String,
    val senderEmail: String,
    val subject: String,
    val snippet: String,
    val bodyHtml: String,
    val bodyText: String,
    val timestampMs: Long,
    val isUnread: Boolean,
    val isStarred: Boolean,
    val labelIdsCsv: String
) {
    val labelIds: Set<String>
        get() = labelIdsCsv.split(',').filter { it.isNotBlank() }.toSet()
}
