package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.example.domain.model.BackendType
import com.example.domain.model.ChatTemplateId
import com.example.domain.model.ModelVerificationStatus

class EdgeLlmConverters {
  @TypeConverter fun fromBackend(value: BackendType): String = value.name

  @TypeConverter fun toBackend(raw: String): BackendType = BackendType.valueOf(raw)

  @TypeConverter fun fromTemplate(value: ChatTemplateId): String = value.name

  @TypeConverter fun toTemplate(raw: String): ChatTemplateId = ChatTemplateId.valueOf(raw)

  @TypeConverter fun fromVerification(value: ModelVerificationStatus): String = value.name

  @TypeConverter
  fun toVerification(raw: String): ModelVerificationStatus = ModelVerificationStatus.valueOf(raw)
}

@Database(
  entities = [LocalModelEntity::class, ChatSessionEntity::class, ChatMessageEntity::class],
  version = 1,
  exportSchema = false,
)
@TypeConverters(EdgeLlmConverters::class)
abstract class AppDatabase : RoomDatabase() {
  abstract fun modelDao(): ModelDao

  abstract fun chatDao(): ChatDao

  companion object {
    @Volatile private var instance: AppDatabase? = null

    fun getInstance(context: Context): AppDatabase {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "edgellm_terminal.db",
              )
              .build()
              .also { instance = it }
        }
    }
  }
}
