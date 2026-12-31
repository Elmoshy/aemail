package com.litemail.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.litemail.app.data.model.EmailMessage
import kotlinx.coroutines.flow.Flow

@Dao
interface EmailDao {
    @Query("SELECT * FROM emails WHERE labelIdsCsv LIKE '%INBOX%' ORDER BY timestampMs DESC")
    fun observeInbox(): Flow<List<EmailMessage>>

    @Query("SELECT * FROM emails WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): EmailMessage?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(messages: List<EmailMessage>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: EmailMessage)

    @Query("DELETE FROM emails WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM emails")
    suspend fun clearAll()

    @Query("UPDATE emails SET isUnread = :isUnread WHERE id = :id")
    suspend fun setUnread(id: String, isUnread: Boolean)
}
