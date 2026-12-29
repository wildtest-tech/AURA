package com.aura.jarvis

import android.content.Context
import org.json.JSONArray

enum class AiProvider(val displayName: String) {
    OPENAI("OpenAI"),
    GEMINI("Gemini"),
    OPENROUTER("OpenRouter")
}

class AssistantStore(context: Context) {
    private val prefs = context.getSharedPreferences("aura_prefs", Context.MODE_PRIVATE)

    var userName: String
        get() = prefs.getString("user_name", "") ?: ""
        set(value) = prefs.edit().putString("user_name", value.trim()).apply()

    var voiceEnabled: Boolean
        get() = prefs.getBoolean("voice_enabled", true)
        set(value) = prefs.edit().putBoolean("voice_enabled", value).apply()

    var provider: AiProvider
        get() = runCatching {
            AiProvider.valueOf(prefs.getString("ai_provider", AiProvider.OPENAI.name) ?: AiProvider.OPENAI.name)
        }.getOrDefault(AiProvider.OPENAI)
        set(value) = prefs.edit().putString("ai_provider", value.name).apply()

    var apiKey: String
        get() = prefs.getString("api_key", "") ?: ""
        set(value) = prefs.edit().putString("api_key", value.trim()).apply()

    var modelOverride: String
        get() = prefs.getString("model_override", "") ?: ""
        set(value) = prefs.edit().putString("model_override", value.trim()).apply()

    fun getMemories(): List<String> = readList("memories")

    fun addMemory(fact: String) {
        val trimmed = fact.trim()
        if (trimmed.isEmpty()) return
        val current = getMemories().toMutableList()
        if (current.none { it.equals(trimmed, ignoreCase = true) }) {
            current.add(0, trimmed)
            writeList("memories", current)
        }
    }

    fun removeMemoryAt(index: Int) {
        val current = getMemories().toMutableList()
        if (index in current.indices) {
            current.removeAt(index)
            writeList("memories", current)
        }
    }

    fun forgetMatching(query: String): Int {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return 0
        val current = getMemories()
        val kept = current.filterNot { it.lowercase().contains(q) }
        writeList("memories", kept)
        return current.size - kept.size
    }

    fun getReminders(): List<String> = readList("reminders")

    fun addReminder(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val current = getReminders().toMutableList()
        current.add(0, trimmed)
        writeList("reminders", current)
    }

    fun removeReminderAt(index: Int) {
        val current = getReminders().toMutableList()
        if (index in current.indices) {
            current.removeAt(index)
            writeList("reminders", current)
        }
    }

    private fun readList(key: String): List<String> {
        val raw = prefs.getString(key, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeList(key: String, items: List<String>) {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).apply()
    }
}
