package com.lagradost.quicknovel.util

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.lagradost.quicknovel.MainActivity
import com.lagradost.quicknovel.mvvm.logError
import kotlinx.coroutines.delay
import kotlin.math.pow

/**
 * Baidu Translate Engine
 * Based on https://github.com/bookfere/Ebook-Translator-Calibre-Plugin
 */
object BaiduTranslateOnline {

    private const val baseUrl = "https://fanyi-api.baidu.com/api/trans/vip/translate"

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class BaiduResponse(
        val trans_result: List<BaiduResult>?,
        val error_code: String? = null,
        val error_msg: String? = null
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class BaiduResult(
        val dst: String
    )

    /**
     * Generate MD5 hash for Baidu API signature
     */
    private fun generateSignature(appId: String, query: String, salt: String, appKey: String): String {
        val signStr = "$appId$query$salt$appKey"
        return md5(signStr)
    }

    private fun md5(input: String): String {
        val md = java.security.MessageDigest.getInstance("MD5")
        val digest = md.digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Translate using Baidu Translate API
     * @param paragraphs List of text paragraphs to translate
     * @param from Source language code (e.g., "zh", "en", "jp")
     * @param to Target language code (e.g., "en", "zh", "kor")
     * @param appId Baidu App ID
     * @param appKey Baidu App Key/Secret
     * @param loading Callback for progress updates
     */
    suspend fun onlineTranslate(
        paragraphs: List<String>,
        from: String,
        to: String,
        appId: String,
        appKey: String,
        loading: suspend (Int, Int) -> Unit = { _, _ -> }
    ): List<String> {
        if (paragraphs.isEmpty()) return emptyList()
        if (appId.isBlank() || appKey.isBlank()) {
            throw IllegalArgumentException("Baidu App ID and App Key are required")
        }

        return paragraphs.mapIndexed { i, paragraph ->
            loading.invoke(i, paragraphs.size)
            translateParagraph(paragraph, from, to, appId, appKey)
        }
    }

    private suspend fun translateParagraph(
        text: String,
        from: String,
        to: String,
        appId: String,
        appKey: String,
        retry: Int = 0
    ): String {
        try {
            val salt = (32768..65536).random().toString()
            val sign = generateSignature(appId, text, salt, appKey)

            val response = MainActivity.app.get(
                url = baseUrl,
                params = mapOf(
                    "appid" to appId,
                    "q" to text,
                    "from" to from,
                    "to" to to,
                    "salt" to salt,
                    "sign" to sign
                )
            ).parsed<BaiduResponse>()

            return response.trans_result?.firstOrNull()?.dst ?: text

        } catch (t: Throwable) {
            logError(t)

            if (retry < 2) {
                delay(500L * (2.0.pow(retry).toLong()))
                return translateParagraph(text, from, to, appId, appKey, retry + 1)
            }

            throw t
        }
    }

    /**
     * Baidu language codes mapping
     * Common codes: zh=Chinese, en=English, jp=Japanese, kor=Korean, fra=French, 
     * spa=Spanish, de=German, ru=Russian, etc.
     */
    val languageCodes = mapOf(
        "Chinese" to "zh",
        "English" to "en",
        "Japanese" to "jp",
        "Korean" to "kor",
        "French" to "fra",
        "Spanish" to "spa",
        "German" to "de",
        "Russian" to "ru",
        "Italian" to "it",
        "Portuguese" to "pt",
        "Arabic" to "ara",
        "Thai" to "th",
        "Vietnamese" to "vie",
        "Indonesian" to "id",
        "Malay" to "may",
        "Turkish" to "tr",
        "Hindi" to "hi",
        "Bengali" to "ben",
        "Urdu" to "urd",
        "Persian" to "fa",
        "Hebrew" to "heb",
        "Greek" to "el",
        "Polish" to "pl",
        "Dutch" to "nl",
        "Swedish" to "swe",
        "Norwegian" to "no",
        "Danish" to "da",
        "Finnish" to "fi",
        "Czech" to "cs",
        "Romanian" to "ro",
        "Hungarian" to "hu",
        "Ukrainian" to "ukr",
        "Bulgarian" to "bul",
        "Croatian" to "hr",
        "Slovak" to "sk",
        "Slovenian" to "slo",
        "Estonian" to "est",
        "Latvian" to "lv",
        "Lithuanian" to "lt",
        "Auto" to "auto"
    )
}
