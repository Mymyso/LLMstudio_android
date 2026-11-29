package com.example

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.prefs.RuntimePreferences
import com.example.data.repo.ChatRepository
import com.example.data.repo.ModelRepository
import com.example.runtime.UnifiedRuntimeManager

class AppContainer private constructor(context: Context) {
  private val appContext = context.applicationContext
  private val database = AppDatabase.getInstance(appContext)

  val preferences = RuntimePreferences(appContext)
  val modelRepository = ModelRepository(appContext, database.modelDao())
  val chatRepository = ChatRepository(database.chatDao())
  val runtimeManager = UnifiedRuntimeManager(appContext)

  companion object {
    @Volatile private var instance: AppContainer? = null

    fun getInstance(context: Context): AppContainer {
      return instance
        ?: synchronized(this) {
          instance ?: AppContainer(context.applicationContext).also { instance = it }
        }
    }
  }
}
