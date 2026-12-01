package com.slwogames.mobile.translation

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.slwogames.protocol.TranslationProvider
import com.slwogames.protocol.TranslationStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Collections
import java.util.concurrent.TimeUnit

/**
 * Sard-style context-aware EN->AR translator:
 * - Keeps the last 3 dialogue lines + game name as context for accurate pronouns & story flow.
 * - Supports 100% free offline ML Kit OR DeepSeek / OpenAI-compatible REST API.
 */
class ContextTranslator {
    private val mlkit = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.ARABIC)
            .build()
    )
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val recentLines = ArrayDeque<String>(3)
    private val cache = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(150, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 300
        }
    )

    @Volatile private var offlineReady = false

    suspend fun warmUp(): Boolean {
        if (offlineReady) return true
        return runCatching {
            mlkit.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            offlineReady = true
            true
        }.getOrDefault(false)
    }

    suspend fun translate(
        english: String,
        gameTitle: String,
        style: TranslationStyle,
        provider: TranslationProvider,
        cloudUrl: String = "",
        cloudModel: String = "",
        cloudKey: String = "",
        bypassCache: Boolean = false
    ): Pair<String, String> {
        val text = english.trim()
        if (text.isEmpty()) return "" to provider.displayNameAr

        val key = "${provider.name}|${style.name}|$gameTitle|$text"
        if (!bypassCache) {
            cache[key]?.let { return it to "${provider.displayNameAr} (ذاكرة سريعة)" }
        }

        if (provider == TranslationProvider.DEEPSEEK_OR_OPENAI && cloudKey.isNotBlank()) {
            val ai = translateWithContextApi(text, gameTitle, style, cloudUrl, cloudModel, cloudKey)
            if (!ai.isNullOrBlank()) {
                pushContext(text)
                cache[key] = ai
                return ai to "DeepSeek / AI سياقي"
            }
        }

        warmUp()
        val offline = runCatching { mlkit.translate(text).await().trim() }
            .getOrElse { "جاري تحميل نموذج الترجمة المحلي..." }
        pushContext(text)
        cache[key] = offline
        return offline to TranslationProvider.ML_KIT_OFFLINE.displayNameAr
    }

    private fun pushContext(line: String) {
        synchronized(recentLines) {
            if (recentLines.size >= 3) recentLines.removeFirst()
            recentLines.addLast(line)
        }
    }

    private suspend fun translateWithContextApi(
        line: String,
        gameTitle: String,
        style: TranslationStyle,
        url: String,
        model: String,
        apiKey: String
    ): String? = withContext(Dispatchers.IO) {
        val ctx = synchronized(recentLines) { recentLines.joinToString(" | ") }
        val sys = "You are a professional Arabic video-game localizer for '$gameTitle'. Style: ${style.displayNameAr}. " +
            "Previous lines context: [$ctx]. Translate the user's line into fluent Arabic ONLY, no quotes or notes."
        val bodyJson = buildJsonObject {
            put("model", model)
            put("temperature", 0.2)
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "system"); put("content", sys) })
                add(buildJsonObject { put("role", "user"); put("content", line) })
            })
        }.toString()

        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val root = Json { ignoreUnknownKeys = true }.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull?.trim()
            }
        }.getOrNull()
    }

    fun close() { runCatching { mlkit.close() } }
}
