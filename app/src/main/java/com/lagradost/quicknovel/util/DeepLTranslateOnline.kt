package com.lagradost.quicknovel.util

import android.net.Uri
import com.fasterxml.jackson.annotation.JsonFormat
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.lagradost.quicknovel.MainActivity
import com.lagradost.quicknovel.mvvm.logError
import kotlinx.coroutines.delay
import kotlin.math.pow

/**
 * DeepL Translation Engine
 * Based on https://github.com/bookfere/Ebook-Translator-Calibre-Plugin
 */
object DeepLTranslateOnline {

    private const val freeBaseUrl = "https://api-free.deepl.com/v2/translate"
    private const val proBaseUrl = "https://api.deepl.com/v2/translate"

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class DeepLResponse(
        val translations: List<DeepLTranslation>
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class DeepLTranslation(
        val text: String
    )

    /**
     * Translate using DeepL API
     * @param paragraphs List of text paragraphs to translate
     * @param from Source language code (e.g., "EN", "DE")
     * @param to Target language code (e.g., "EN-US", "DE")
     * @param apiKey DeepL API key (required)
     * @param usePro Use Pro endpoint instead of Free (default: false)
     * @param loading Callback for progress updates
     */
    suspend fun onlineTranslate(
        paragraphs: List<String>,
        from: String,
        to: String,
        apiKey: String,
        usePro: Boolean = false,
        loading: suspend (Int, Int) -> Unit = { _, _ -> }
    ): List<String> {
        if (paragraphs.isEmpty()) return emptyList()
        if (apiKey.isBlank()) throw IllegalArgumentException("DeepL API key is required")

        val baseUrl = if (usePro) proBaseUrl else freeBaseUrl
        
        return paragraphs.mapIndexed { i, paragraph ->
            loading.invoke(i, paragraphs.size)
            translateParagraph(paragraph, from, to, apiKey, baseUrl)
        }
    }

    private suspend fun translateParagraph(
        text: String,
        from: String,
        to: String,
        apiKey: String,
        baseUrl: String,
        retry: Int = 0
    ): String {
        try {
            val maxRetries = 3
            
            val response = MainActivity.app.post(
                baseUrl,
                mapOf(
                    "Authorization" to "DeepL-Auth-Key $apiKey"
                ),
                data = mapOf(
                    "text" to text,
                    "target_lang" to to.uppercase(),
                    "source_lang" to from.uppercase().takeIf { it != "AUTO" }
                ).filterValues { it != null }
            ).parsed<DeepLResponse>()

            return response.translations.firstOrNull()?.text ?: text
            
        } catch (t: Throwable) {
            logError(t)
            
            if (retry < 2) {
                delay(500L * (2.0.pow(retry).toLong()))
                return translateParagraph(text, from, to, apiKey, baseUrl, retry + 1)
            }
            
            throw t
        }
    }

    /**
     * Get usage information from DeepL API
     */
    suspend fun getUsage(apiKey: String, usePro: Boolean = false): String? {
        return try {
            val baseUrl = if (usePro) 
                "https://api.deepl.com/v2/usage" 
            else 
                "https://api-free.deepl.com/v2/usage"
                
            val response = MainActivity.app.get(
                baseUrl,
                mapOf("Authorization" to "DeepL-Auth-Key $apiKey")
            )
            
            val json = response.parsed<Map<String, Any>>()
            val limit = (json["character_limit"] as? Number)?.toLong() ?: return null
            val count = (json["character_count"] as? Number)?.toLong() ?: return null
            val left = limit - count
            
            "$limit total, $count used, $left left"
        } catch (t: Throwable) {
            logError(t)
            null
        }
    }
}
