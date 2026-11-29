package com.example.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.ChatTemplateId
import com.example.domain.model.RuntimeConfig
import com.example.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "edgellm_runtime_prefs")

class RuntimePreferences(private val context: Context) {

  private object Keys {
    val N_CTX = intPreferencesKey("n_ctx")
    val N_THREADS = intPreferencesKey("n_threads")
    val TEMPERATURE = floatPreferencesKey("temperature")
    val TOP_P = floatPreferencesKey("top_p")
    val MAX_TOKENS = intPreferencesKey("max_tokens")
    val ACTIVE_MODEL_ID = stringPreferencesKey("active_model_id")
    val ACTIVE_TEMPLATE_ID = stringPreferencesKey("active_template_id")
    val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
    val CUSTOM_TEMPLATE = stringPreferencesKey("custom_template")
    val THEME_MODE = stringPreferencesKey("theme_mode")
  }

  val configFlow: Flow<RuntimeConfig> =
    context.dataStore.data.map { prefs ->
      val templateName = prefs[Keys.ACTIVE_TEMPLATE_ID] ?: ChatTemplateId.QWEN_CHATML.name
      val templateId = runCatching { ChatTemplateId.valueOf(templateName) }.getOrDefault(ChatTemplateId.QWEN_CHATML)
      val themeName = prefs[Keys.THEME_MODE] ?: ThemeMode.LIGHT.name
      val themeMode = runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.LIGHT)
      RuntimeConfig(
        nCtx = prefs[Keys.N_CTX] ?: 2048,
        nThreads = prefs[Keys.N_THREADS] ?: 4,
        temperature = prefs[Keys.TEMPERATURE] ?: 0.7f,
        topP = prefs[Keys.TOP_P] ?: 0.9f,
        maxTokens = prefs[Keys.MAX_TOKENS] ?: 512,
        activeModelId = prefs[Keys.ACTIVE_MODEL_ID],
        activeTemplateId = templateId,
        systemPrompt = prefs[Keys.SYSTEM_PROMPT] ?: "你是一个运行在 Android 端侧的严谨、高效的 AI 助手。",
        customTemplatePattern =
          prefs[Keys.CUSTOM_TEMPLATE] ?: "System: {system}\nUser: {user}\nAssistant:",
        themeMode = themeMode,
      )
    }

  suspend fun updateConfig(transform: (RuntimeConfig) -> RuntimeConfig) {
    context.dataStore.edit { prefs ->
      val currentTemplate =
        runCatching {
          ChatTemplateId.valueOf(prefs[Keys.ACTIVE_TEMPLATE_ID] ?: ChatTemplateId.QWEN_CHATML.name)
        }.getOrDefault(ChatTemplateId.QWEN_CHATML)
      val currentTheme =
        runCatching {
          ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.LIGHT.name)
        }.getOrDefault(ThemeMode.LIGHT)

      val current =
        RuntimeConfig(
          nCtx = prefs[Keys.N_CTX] ?: 2048,
          nThreads = prefs[Keys.N_THREADS] ?: 4,
          temperature = prefs[Keys.TEMPERATURE] ?: 0.7f,
          topP = prefs[Keys.TOP_P] ?: 0.9f,
          maxTokens = prefs[Keys.MAX_TOKENS] ?: 512,
          activeModelId = prefs[Keys.ACTIVE_MODEL_ID],
          activeTemplateId = currentTemplate,
          systemPrompt = prefs[Keys.SYSTEM_PROMPT] ?: "你是一个运行在 Android 端侧的严谨、高效的 AI 助手。",
          customTemplatePattern =
            prefs[Keys.CUSTOM_TEMPLATE] ?: "System: {system}\nUser: {user}\nAssistant:",
          themeMode = currentTheme,
        )
      val next = transform(current)
      prefs[Keys.N_CTX] = next.nCtx
      prefs[Keys.N_THREADS] = next.nThreads
      prefs[Keys.TEMPERATURE] = next.temperature
      prefs[Keys.TOP_P] = next.topP
      prefs[Keys.MAX_TOKENS] = next.maxTokens
      if (next.activeModelId != null) {
        prefs[Keys.ACTIVE_MODEL_ID] = next.activeModelId
      } else {
        prefs.remove(Keys.ACTIVE_MODEL_ID)
      }
      prefs[Keys.ACTIVE_TEMPLATE_ID] = next.activeTemplateId.name
      prefs[Keys.SYSTEM_PROMPT] = next.systemPrompt
      prefs[Keys.CUSTOM_TEMPLATE] = next.customTemplatePattern
      prefs[Keys.THEME_MODE] = next.themeMode.name
    }
  }
}
