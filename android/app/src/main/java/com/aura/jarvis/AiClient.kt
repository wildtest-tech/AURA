package com.aura.jarvis

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object AiClient {

    suspend fun ask(
        provider: AiProvider,
        apiKey: String,
        modelOverride: String,
        systemPrompt: String,
        userMessage: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val reply = when (provider) {
                AiProvider.OPENAI -> callOpenAiCompatible(
                    endpoint = "https://api.openai.com/v1/chat/completions",
                    apiKey = apiKey,
                    model = modelOverride.ifBlank { "gpt-4o-mini" },
                    systemPrompt = systemPrompt,
                    userMessage = userMessage
                )
                AiProvider.OPENROUTER -> callOpenAiCompatible(
                    endpoint = "https://openrouter.ai/api/v1/chat/completions",
                    apiKey = apiKey,
                    model = modelOverride.ifBlank { "google/gemini-2.0-flash-001" },
                    systemPrompt = systemPrompt,
                    userMessage = userMessage
                )
                AiProvider.GEMINI -> callGemini(
                    apiKey = apiKey,
                    model = modelOverride.ifBlank { "gemini-2.0-flash" },
                    systemPrompt = systemPrompt,
                    userMessage = userMessage
                )
            }
            Result.success(reply.trim())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun callOpenAiCompatible(
        endpoint: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userMessage: String
    ): String {
        val body = JSONObject().apply {
            put("model", model)
            put("max_tokens", 300)
            put("temperature", 0.6)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userMessage))
            })
        }

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 25000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }

        val response = executeJson(conn, body.toString())
        val json = JSONObject(response)
        return json.getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .getString("content")
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userMessage: String
    ): String {
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val body = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", systemPrompt))
                })
            })
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", userMessage))
                    })
                })
            })
        }

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 25000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }

        val response = executeJson(conn, body.toString())
        val json = JSONObject(response)
        return json.getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
    }

    private fun executeJson(conn: HttpURLConnection, payload: String): String {
        try {
            OutputStreamWriter(conn.outputStream).use { it.write(payload) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = BufferedReader(InputStreamReader(stream)).use { it.readText() }
            if (code !in 200..299) {
                throw IllegalStateException("API error ($code): ${text.take(220)}")
            }
            return text
        } finally {
            conn.disconnect()
        }
    }
}
