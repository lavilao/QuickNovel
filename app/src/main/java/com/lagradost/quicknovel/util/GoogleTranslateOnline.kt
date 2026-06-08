package com.lagradost.quicknovel.util

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.lagradost.quicknovel.MainActivity
import com.lagradost.quicknovel.mvvm.logError
import kotlinx.coroutines.delay
import kotlin.math.pow

/**
 * Google Translate Engine (New Endpoint)
 * Based on https://github.com/bookfere/Ebook-Translator-Calibre-Plugin
 * Uses the new translate-pa.googleapis.com endpoint
 */
object GoogleTranslateOnline {

    private const val baseUrl = "https://translate-pa.googleapis.com/v1/translate"
    private const val apiKey = "AIzaSyDLEeFI5OtFBwYBIoK_jj5m32rZK5CkCXA"
    private const val paragraphsSeparator = "\nXQZX\n"
    private const val charsLimit = 1800
    private val paragraphsSeparatorRegex = Regex("\\n?XQZX\\n?")

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class GoogleNewResponse(
        val translation: String?
    )

    /**
     * Translate using Google's new free API endpoint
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
            val maxRetries = 3
            
            val queryParams = buildMap {
                put("params.client", "gtx")
                put("query.source_language", from.uppercase())
                put("query.target_language", to.uppercase())
                put("query.display_language", "en-US")
                put("data_types", "TRANSLATION")
                put("key", apiKey)
                put("query.text", text)
            }

            val queryString = queryParams.entries.joinToString("&") { "${it.key}=${java.net.URLEncoder.encode(it.value, "UTF-8")}" }
            val url = "$baseUrl?$queryString"

            val headers = mapOf(
                "Accept" to "*/*",
                "Accept-Encoding" to "gzip, deflate, br",
                "Accept-Language" to "en-US,en;q=0.9",
                "Content-Type" to "application/x-www-form-urlencoded",
                "User-Agent" to "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"
            )

            val response = MainActivity.app.get(url, headers).parsed<GoogleNewResponse>()

            return response.translation ?: text

        } catch (t: Throwable) {
            logError(t)

            if (retry < maxRetries - 1) {
                delay(500L * (2.0.pow(retry).toLong()))
                return translateParagraph(text, from, to, retry + 1)
            }

            throw t
        }
    }
}