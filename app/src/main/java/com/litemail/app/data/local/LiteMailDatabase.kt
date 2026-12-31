package com.litemail.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.litemail.app.data.model.EmailMessage

@Database(entities = [EmailMessage::class], version = 1, exportSchema = false)
abstract class LiteMailDatabase : RoomDatabase() {
    abstract fun emailDao(): EmailDao

    companion object {
        @Volatile
        private var INSTANCE: LiteMailDatabase? = null

        fun getInstance(context: Context): LiteMailDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LiteMailDatabase::class.java,
                    "litemail.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
