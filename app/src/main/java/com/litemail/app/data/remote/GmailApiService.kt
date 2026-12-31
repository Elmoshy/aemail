package com.litemail.app.data.remote

import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface GmailApiService {

    @GET("gmail/v1/users/me/messages")
    suspend fun listMessages(
        @Header("Authorization") authHeader: String,
        @Query("labelIds") labelId: String = "INBOX",
        @Query("maxResults") maxResults: Int = 30,
        @Query("q") query: String? = null
    ): MessageListResponse

    @GET("gmail/v1/users/me/messages/{id}")
    suspend fun getMessage(
        @Header("Authorization") authHeader: String,
        @Path("id") id: String,
        @Query("format") format: String = "full"
    ): GmailMessageDto

    @POST("gmail/v1/users/me/messages/{id}/modify")
    suspend fun modifyMessage(
        @Header("Authorization") authHeader: String,
        @Path("id") id: String,
        @Body body: ModifyMessageRequest
    ): GmailMessageDto

    @POST("gmail/v1/users/me/messages/{id}/trash")
    suspend fun trashMessage(
        @Header("Authorization") authHeader: String,
        @Path("id") id: String
    ): GmailMessageDto

    @POST("gmail/v1/users/me/messages/send")
    suspend fun sendMessage(
        @Header("Authorization") authHeader: String,
        @Body body: SendMessageRequest
    ): GmailMessageRef

    companion object {
        private const val BASE_URL = "https://gmail.googleapis.com/"

        fun create(): GmailApiService {
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()

            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(GmailApiService::class.java)
        }
    }
}

data class MessageListResponse(
    val messages: List<GmailMessageRef>? = null,
    val nextPageToken: String? = null
)

data class GmailMessageRef(
    val id: String,
    val threadId: String? = null
)

data class GmailMessageDto(
    val id: String,
    val threadId: String? = null,
    val labelIds: List<String>? = null,
    val snippet: String? = null,
    val internalDate: String? = null,
    val payload: MessagePayloadDto? = null
)

data class MessagePayloadDto(
    val mimeType: String? = null,
    val headers: List<MessageHeaderDto>? = null,
    val body: MessageBodyDto? = null,
    val parts: List<MessagePayloadDto>? = null
)

data class MessageHeaderDto(
    val name: String,
    val value: String
)

data class MessageBodyDto(
    val data: String? = null,
    val size: Int? = null
)

data class ModifyMessageRequest(
    @SerializedName("addLabelIds") val addLabelIds: List<String> = emptyList(),
    @SerializedName("removeLabelIds") val removeLabelIds: List<String> = emptyList()
)

data class SendMessageRequest(
    val raw: String,
    val threadId: String? = null
)
