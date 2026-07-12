package com.lagradost.quicknovel.util

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.lagradost.quicknovel.BaseApplication
import com.lagradost.quicknovel.MainActivity
import com.lagradost.quicknovel.mvvm.logError
import kotlinx.coroutines.delay
import kotlin.math.pow

private const val KEY_ENABLED = "openai_translate_enabled"
private const val KEY_URL = "openai_translate_url"
private const val KEY_API_KEY = "openai_translate_key"
private const val KEY_MODEL = "openai_translate_model"
private const val KEY_PROMPT = "openai_translate_prompt"

private const val DEFAULT_URL = "https://api.openai.com/v1/chat/completions"
private const val DEFAULT_MODEL = "gpt-3.5-turbo"
private const val DEFAULT_PROMPT =
    "You are a translator. Translate the following text keeping the same meaning, tone and formatting. Only output the translation."

@JsonIgnoreProperties(ignoreUnknown = true)
data class OpenAiMessage(val role: String? = null, val content: String? = null)

@JsonIgnoreProperties(ignoreUnknown = true)
data class OpenAiChoice(val message: OpenAiMessage? = null)

@JsonIgnoreProperties(ignoreUnknown = true)
data class OpenAiTranslationResponse(
    val choices: List<OpenAiChoice>? = null,
    val error: Map<String, Any?>? = null
)

object OpenAiTranslate {

    private const val paragraphsSeparator = "\nXQZX\n"
    private const val charsLimit = 2000
    private val paragraphsSeparatorRegex = Regex("\\n?XQZX\\n?")

    fun isEnabled(): Boolean {
        return BaseApplication.getKey<Boolean>(KEY_ENABLED, false) ?: false
    }

    suspend fun onlineTranslate(
        paragraphs: List<String>,
        from: String,
        to: String,
        loading: suspend (Int, Int) -> Unit = { _, _ -> }
    ): List<String> {
        if (paragraphs.isEmpty()) return emptyList()

        val url =
            BaseApplication.getKey<String>(KEY_URL, null)?.takeIf { it.isNotBlank() }
                ?: DEFAULT_URL
        val apiKey = BaseApplication.getKey<String>(KEY_API_KEY, null) ?: ""
        val model =
            BaseApplication.getKey<String>(KEY_MODEL, null)?.takeIf { it.isNotBlank() }
                ?: DEFAULT_MODEL
        val prompt = BaseApplication.getKey<String>(KEY_PROMPT, null)?.takeIf { it.isNotBlank() }
            ?: "Translate the following text from $from to $to. Only output the translation."

        val chunks = paragraphs.chunkByLimit()
        val translatedChunks = chunks.mapIndexed { i, chunk ->
            loading.invoke(i, chunks.size)
            translateChunk(chunk, url, apiKey, model, prompt)
        }

        return translatedChunks.flatMap { it.split(paragraphsSeparatorRegex) }
    }

    private suspend fun translateChunk(
        text: String,
        url: String,
        apiKey: String,
        model: String,
        prompt: String,
        retry: Boolean = false
    ): String {
        var retryNumber = 0
        val maxRetry = 3

        while (retryNumber < maxRetry) {
            try {
                val messages = listOf(
                    mapOf("role" to "system", "content" to prompt),
                    mapOf("role" to "user", "content" to text)
                )
                val body = mapOf(
                    "model" to model,
                    "messages" to messages,
                    "temperature" to 0.3
                )
                val response = MainActivity.app.post(
                    url,
                    headers = mapOf(
                        "Authorization" to "Bearer $apiKey",
                        "Content-Type" to "application/json"
                    ),
                    json = body
                ).parsed<OpenAiTranslationResponse>()

                val content = response.choices?.firstOrNull()?.message?.content
                if (content != null) return content

                throw Exception("OpenAI returned no translation: ${response.error}")
            } catch (t: Throwable) {
                logError(t)

                if (t is java.net.UnknownHostException) throw t

                retryNumber++

                if (retryNumber >= maxRetry) throw t

                delay(500L * (2.0.pow(retryNumber).toLong()))
            }
        }

        return "" //this never happens
    }

    private fun List<String>.chunkByLimit(): List<String> {
        if (this.isEmpty()) return emptyList()
        val combinedChunks = mutableListOf<String>()
        var currentChunk = StringBuilder()

        for (t in this) {
            val text = t.trim().ifBlank { " " }.let {
                it + paragraphsSeparator
            }

            if (text.length > charsLimit) {
                if (currentChunk.isNotEmpty()) {
                    combinedChunks.add(currentChunk.toString().removeSuffix(paragraphsSeparator))
                    currentChunk = StringBuilder()
                }
                combinedChunks.add(text.removeSuffix(paragraphsSeparator))
                continue
            }

            if (currentChunk.length + text.length > charsLimit) {
                combinedChunks.add(currentChunk.toString().removeSuffix(paragraphsSeparator))
                currentChunk = StringBuilder()
            }
            currentChunk.append(text)
        }

        if (currentChunk.isNotEmpty()) {
            combinedChunks.add(currentChunk.toString().removeSuffix(paragraphsSeparator))
        }
        return combinedChunks
    }
}
