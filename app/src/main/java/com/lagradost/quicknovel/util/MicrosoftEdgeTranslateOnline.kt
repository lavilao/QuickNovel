package com.lagradost.quicknovel.util

import android.net.Uri
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.lagradost.quicknovel.MainActivity
import com.lagradost.quicknovel.mvvm.logError
import kotlinx.coroutines.delay
import kotlin.math.pow

/**
 * Microsoft Edge Translate Engine (Free)
 * Based on https://github.com/bookfere/Ebook-Translator-Calibre-Plugin
 */
object MicrosoftEdgeTranslateOnline {

    private const val authEndpoint = "https://edge.microsoft.com/translate/auth"
    private const val translateEndpoint = "https://api-edge.cognitive.microsofttranslator.com/translate"

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class EdgeResponse(
        val translations: List<EdgeTranslation>
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class EdgeTranslation(
        val text: String,
        val to: String? = null
    )

    private var accessToken: String? = null
    private var tokenExpiry: Long = 0

    /**
     * Get JWT access token for Microsoft Edge Translate
     */
    private suspend fun getAccessToken(): String {
        val currentTime = System.currentTimeMillis()
        
        // Return cached token if still valid
        if (!accessToken.isNullOrBlank() && currentTime < tokenExpiry) {
            return accessToken!!
        }

        try {
            val response = MainActivity.app.get(authEndpoint)
            val token = response.okhttpResponse.body?.string()?.trim()
                ?: throw Exception("Failed to get access token")

            // Parse JWT to get expiry time
            val parts = token.split(".")
            if (parts.size >= 2) {
                val payload = android.util.Base64.decode(parts[1], android.util.Base64.URL_SAFE)
                val json = String(payload)
                val expIndex = json.indexOf("\"exp\":")
                if (expIndex != -1) {
                    val expStart = expIndex + 6
                    val expEnd = json.indexOfAny(charArrayOf(',', '}'), expStart)
                    if (expEnd > expStart) {
                        val expTime = json.substring(expStart, expEnd).toLongOrNull()
                        if (expTime != null) {
                            tokenExpiry = expTime * 1000 // Convert to milliseconds
                        }
                    }
                }
            }

            accessToken = token
            return token
        } catch (t: Throwable) {
            logError(t)
            throw Exception("Failed to authenticate with Microsoft Edge: ${t.message}")
        }
    }

    /**
     * Translate using Microsoft Edge Translate API (Free)
     * @param paragraphs List of text paragraphs to translate
     * @param from Source language code (e.g., "en", "de", "es")
     * @param to Target language code (e.g., "en", "de", "es")
     * @param loading Callback for progress updates
     */
    suspend fun onlineTranslate(
        paragraphs: List<String>,
        from: String,
        to: String,
        loading: suspend (Int, Int) -> Unit = { _, _ -> }
    ): List<String> {
        if (paragraphs.isEmpty()) return emptyList()

        return paragraphs.mapIndexed { i, paragraph ->
            loading.invoke(i, paragraphs.size)
            translateParagraph(paragraph, from, to)
        }
    }

    private suspend fun translateParagraph(
        text: String,
        from: String,
        to: String,
        retry: Int = 0
    ): String {
        try {
            val token = getAccessToken()

            val queryParams = buildMap {
                put("to", to)
                put("api-version", "3.0")
                put("includeSentenceLength", "true")
                if (from.uppercase() != "AUTO") {
                    put("from", from)
                }
            }

            val queryString = queryParams.entries.joinToString("&") { "${it.key}=${it.value}" }
            val url = "$translateEndpoint?$queryString"

            val response = MainActivity.app.post(
                url,
                mapOf(
                    "Content-Type" to "application/json",
                    "Authorization" to "Bearer $token"
                ),
                data = listOf(mapOf("text" to text))
            ).parsed<List<EdgeResponse>>()

            return response.firstOrNull()?.translations?.firstOrNull()?.text ?: text

        } catch (t: Throwable) {
            logError(t)

            // Clear token on error to force refresh
            if (retry < 2) {
                accessToken = null
                delay(500L * (2.0.pow(retry).toLong()))
                return translateParagraph(text, from, to, retry + 1)
            }

            throw t
        }
    }
}
