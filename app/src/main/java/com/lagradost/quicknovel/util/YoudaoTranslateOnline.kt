package com.lagradost.quicknovel.util

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.lagradost.quicknovel.MainActivity
import com.lagradost.quicknovel.mvvm.logError
import kotlinx.coroutines.delay
import kotlin.math.pow

/**
 * Youdao Translate Engine (NetEase)
 * Based on https://github.com/bookfere/Ebook-Translator-Calibre-Plugin
 */
object YoudaoTranslateOnline {

    private const val baseUrl = "https://openapi.youdao.com/api"

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class YoudaoResponse(
        val translation: List<String>?,
        val errorCode: String? = "0"
    )

    /**
     * Generate SHA256 signature for Youdao API v3
     */
    private fun generateSignature(appKey: String, query: String?, salt: String, curtime: String, appSecret: String): String {
        val signStr = appKey + truncateText(query) + salt + curtime + appSecret
        return sha256(signStr)
    }

    private fun sha256(input: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val digest = md.digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun truncateText(text: String?): String {
        if (text.isNullOrBlank()) return ""
        return if (text.length <= 20) text else text.substring(0, 10) + text.length.toString() + text.substring(text.length - 10)
    }

    /**
     * Translate using Youdao Translate API
     * @param paragraphs List of text paragraphs to translate
     * @param from Source language code (e.g., "zh-CHS", "en", "ja")
     * @param to Target language code (e.g., "en", "zh-CHS", "ja")
     * @param appId Youdao App ID
     * @param appSecret Youdao App Secret
     * @param loading Callback for progress updates
     */
    suspend fun onlineTranslate(
        paragraphs: List<String>,
        from: String,
        to: String,
        appId: String,
        appSecret: String,
        loading: suspend (Int, Int) -> Unit = { _, _ -> }
    ): List<String> {
        if (paragraphs.isEmpty()) return emptyList()
        if (appId.isBlank() || appSecret.isBlank()) {
            throw IllegalArgumentException("Youdao App ID and App Secret are required")
        }

        return paragraphs.mapIndexed { i, paragraph ->
            loading.invoke(i, paragraphs.size)
            translateParagraph(paragraph, from, to, appId, appSecret)
        }
    }

    private suspend fun translateParagraph(
        text: String,
        from: String,
        to: String,
        appId: String,
        appSecret: String,
        retry: Int = 0
    ): String {
        try {
            val curtime = (System.currentTimeMillis() / 1000).toString()
            val salt = java.util.UUID.randomUUID().toString()
            val sign = generateSignature(appId, text, salt, curtime, appSecret)

            val response = MainActivity.app.get(
                url = baseUrl,
                params = mapOf(
                    "from" to from,
                    "to" to to,
                    "signType" to "v3",
                    "curtime" to curtime,
                    "appKey" to appId,
                    "q" to text,
                    "salt" to salt,
                    "sign" to sign,
                    "vocabId" to "false"
                )
            ).parsed<YoudaoResponse>()

            // Check for error codes
            when (response.errorCode) {
                "0" -> return response.translation?.firstOrNull() ?: text
                "401" -> throw Exception("Invalid authentication credentials")
                "402" -> throw Exception("Insufficient account balance")
                "403" -> throw Exception("IP address not allowed")
                "404" -> throw Exception("Language not supported")
                "411" -> throw Exception("Request frequency exceeded")
                "412" -> throw Exception("Parameter format error")
                "503" -> throw Exception("Service unavailable")
                else -> throw Exception("Youdao API error: ${response.errorCode}")
            }

        } catch (t: Throwable) {
            logError(t)

            if (retry < 2) {
                delay(500L * (2.0.pow(retry).toLong()))
                return translateParagraph(text, from, to, appId, appSecret, retry + 1)
            }

            throw t
        }
    }

    /**
     * Youdao language codes mapping
     * Common codes: zh-CHS=Simplified Chinese, zh-CHT=Traditional Chinese, 
     * en=English, ja=Japanese, ko=Korean, etc.
     */
    val languageCodes = mapOf(
        "Chinese (Simplified)" to "zh-CHS",
        "Chinese (Traditional)" to "zh-CHT",
        "English" to "en",
        "Japanese" to "ja",
        "Korean" to "ko",
        "French" to "fr",
        "Spanish" to "es",
        "German" to "de",
        "Russian" to "ru",
        "Italian" to "it",
        "Portuguese" to "pt",
        "Arabic" to "ar",
        "Thai" to "th",
        "Vietnamese" to "vi",
        "Indonesian" to "id",
        "Malay" to "ms",
        "Turkish" to "tr",
        "Hindi" to "hi",
        "Bengali" to "bn",
        "Urdu" to "ur",
        "Persian" to "fa",
        "Hebrew" to "he",
        "Greek" to "el",
        "Polish" to "pl",
        "Dutch" to "nl",
        "Swedish" to "sv",
        "Norwegian" to "no",
        "Danish" to "da",
        "Finnish" to "fi",
        "Czech" to "cs",
        "Romanian" to "ro",
        "Hungarian" to "hu",
        "Ukrainian" to "uk",
        "Bulgarian" to "bg",
        "Croatian" to "hr",
        "Slovak" to "sk",
        "Slovenian" to "sl",
        "Estonian" to "et",
        "Latvian" to "lv",
        "Lithuanian" to "lt",
        "Auto" to "auto"
    )
}
