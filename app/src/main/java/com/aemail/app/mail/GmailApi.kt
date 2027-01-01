package com.aemail.app.mail

import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class HttpException(val code: Int, val body: String) : Exception("HTTP $code")

object GmailApi {

    private const val BASE = "https://gmail.googleapis.com/gmail/v1/users/me"

    fun listIds(token: String, label: String, pageToken: String?, query: String?): Pair<List<String>, String?> {
        val url = StringBuilder("$BASE/messages?maxResults=40")
        url.append("&labelIds=").append(URLEncoder.encode(label, "UTF-8"))
        if (!pageToken.isNullOrBlank()) {
            url.append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
        }
        if (!query.isNullOrBlank()) {
            url.append("&q=").append(URLEncoder.encode(query, "UTF-8"))
        }
        val json = JSONObject(request("GET", url.toString(), token, null))
        val array = json.optJSONArray("messages")
        val ids = ArrayList<String>()
        if (array != null) {
            for (index in 0 until array.length()) {
                val id = array.optJSONObject(index)?.optString("id").orEmpty()
                if (id.isNotEmpty()) ids.add(id)
            }
        }
        val next = json.optString("nextPageToken").takeIf { it.isNotBlank() }
        return ids to next
    }

    fun listByQuery(token: String, query: String, pageToken: String?): Pair<List<String>, String?> {
        val url = StringBuilder("$BASE/messages?maxResults=40")
        url.append("&q=").append(URLEncoder.encode(query, "UTF-8"))
        if (!pageToken.isNullOrBlank()) {
            url.append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
        }
        val json = JSONObject(request("GET", url.toString(), token, null))
        val array = json.optJSONArray("messages")
        val ids = ArrayList<String>()
        if (array != null) {
            for (index in 0 until array.length()) {
                val id = array.optJSONObject(index)?.optString("id").orEmpty()
                if (id.isNotEmpty()) ids.add(id)
            }
        }
        return ids to json.optString("nextPageToken").takeIf { it.isNotBlank() }
    }

    fun getMessage(token: String, id: String): JSONObject =
        JSONObject(request("GET", "$BASE/messages/$id?format=full", token, null))

    fun send(token: String, raw: String, threadId: String?): String {
        val body = JSONObject().put("raw", raw)
        if (!threadId.isNullOrBlank()) body.put("threadId", threadId)
        val response = JSONObject(request("POST", "$BASE/messages/send", token, body.toString()))
        return response.optString("id")
    }

    fun modify(token: String, id: String, add: List<String>, remove: List<String>) {
        val body = JSONObject()
        body.put("addLabelIds", org.json.JSONArray(add))
        body.put("removeLabelIds", org.json.JSONArray(remove))
        request("POST", "$BASE/messages/$id/modify", token, body.toString())
    }

    fun deleteForever(token: String, id: String) {
        request("DELETE", "$BASE/messages/$id", token, null)
    }

    fun trash(token: String, id: String) {
        request("POST", "$BASE/messages/$id/trash", token, "{}")
    }

    private fun request(method: String, url: String, token: String, body: String?): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream: InputStream? = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { it.bufferedReader(Charsets.UTF_8).readText() }.orEmpty()
            if (code !in 200..299) throw HttpException(code, text)
            return text
        } finally {
            connection.disconnect()
        }
    }
}
