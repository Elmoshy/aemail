package com.aemail.app.mail

import org.json.JSONObject
import java.util.Base64

object GmailMapper {

    fun toItem(json: JSONObject): MailItem {
        val headers = headerMap(json)
        val from = headers["from"].orEmpty()
        val name = displayName(from)
        val address = addressOf(from)
        val labels = labels(json)
        val date = json.optString("internalDate").toLongOrNull() ?: System.currentTimeMillis()
        return MailItem(
            id = json.optString("id"),
            threadId = json.optString("threadId").ifBlank { json.optString("id") },
            fromName = name.ifBlank { address },
            fromAddress = address,
            subject = headers["subject"].orEmpty().trim(),
            snippet = json.optString("snippet"),
            dateMs = date,
            unread = labels.contains("UNREAD"),
            starred = labels.contains("STARRED")
        )
    }

    fun toDetail(json: JSONObject): MailDetail {
        val item = toItem(json)
        val headers = headerMap(json)
        val payload = json.optJSONObject("payload")
        return MailDetail(
            item = item,
            to = headers["to"].orEmpty(),
            cc = headers["cc"].orEmpty(),
            html = findPart(payload, "text/html"),
            text = findPart(payload, "text/plain"),
            messageId = headers["message-id"]?.trim()?.takeIf { it.isNotBlank() },
            references = headers["references"]?.trim()?.takeIf { it.isNotBlank() },
            attachments = attachments(payload)
        )
    }

    fun headerMap(json: JSONObject): Map<String, String> {
        val result = HashMap<String, String>()
        val headers = json.optJSONObject("payload")?.optJSONArray("headers") ?: return result
        for (index in 0 until headers.length()) {
            val header = headers.optJSONObject(index) ?: continue
            val name = header.optString("name").lowercase()
            if (name.isEmpty()) continue
            result[name] = Rfc2047.decode(header.optString("value"))
        }
        return result
    }

    private fun labels(json: JSONObject): Set<String> {
        val result = HashSet<String>()
        val array = json.optJSONArray("labelIds") ?: return result
        for (index in 0 until array.length()) {
            result.add(array.optString(index))
        }
        return result
    }

    private fun findPart(part: JSONObject?, mimeType: String): String? {
        if (part == null) return null
        val current = part.optString("mimeType")
        val data = part.optJSONObject("body")?.optString("data").orEmpty()
        if (current.equals(mimeType, ignoreCase = true) && data.isNotBlank()) {
            return decode(data)
        }
        val children = part.optJSONArray("parts") ?: return null
        for (index in 0 until children.length()) {
            val found = findPart(children.optJSONObject(index), mimeType)
            if (!found.isNullOrBlank()) return found
        }
        return null
    }

    private fun attachments(part: JSONObject?): List<MailAttachment> {
        if (part == null) return emptyList()
        val result = ArrayList<MailAttachment>()
        val filename = part.optString("filename")
        if (filename.isNotBlank()) {
            val body = part.optJSONObject("body")
            result.add(
                MailAttachment(
                    filename = filename,
                    mimeType = part.optString("mimeType"),
                    size = body?.optInt("size") ?: 0
                )
            )
        }
        val children = part.optJSONArray("parts")
        if (children != null) {
            for (index in 0 until children.length()) {
                result.addAll(attachments(children.optJSONObject(index)))
            }
        }
        return result
    }

    private fun decode(data: String): String = runCatching {
        String(Base64.getUrlDecoder().decode(data), Charsets.UTF_8)
    }.getOrDefault("")

    fun displayName(from: String): String {
        val angle = from.indexOf('<')
        if (angle <= 0) return ""
        return from.substring(0, angle).trim().trim('"')
    }

    fun addressOf(from: String): String {
        val open = from.indexOf('<')
        val close = from.indexOf('>')
        if (open >= 0 && close > open) return from.substring(open + 1, close).trim()
        return from.trim()
    }
}
