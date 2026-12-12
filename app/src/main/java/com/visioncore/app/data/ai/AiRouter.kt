package com.visioncore.app.data.ai

import com.visioncore.app.data.model.BrainType
import com.visioncore.app.data.model.ChatMessage
import com.visioncore.app.data.model.MessageRole
import com.visioncore.app.security.InputSanitizer
import com.visioncore.app.security.KeystoreManager
import com.visioncore.app.security.SecurityEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.ConnectionSpec
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.util.concurrent.TimeUnit

class AiRouter(
    private val keystoreManager: KeystoreManager,
    private val securityEngine: SecurityEngine
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(securityEngine.ipPrivacyInterceptor)
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun streamReply(
        brain: BrainType,
        modelName: String,
        history: List<ChatMessage>,
        userPrompt: String,
        authenticatedUid: String?,
        resourceOwnerUid: String?,
        isOnline: Boolean,
        voiceMode: Boolean = false
    ): Flow<String> = flow {
        val customUrl = if (brain == BrainType.CUSTOM) keystoreManager.getCustomUrl() else null
        val secEval = securityEngine.evaluateChatRequest(
            prompt = userPrompt,
            authenticatedUid = authenticatedUid,
            resourceOwnerUid = resourceOwnerUid,
            isOnline = isOnline,
            customEndpointUrl = customUrl
        )
        if (!secEval.allowed) {
            throw SecurityException(secEval.blockReason)
        }

        val apiKey = keystoreManager.getDecryptedApiKey(brain)
            ?: throw IllegalStateException("No API key configured for ${brain.displayName}. Open Settings to add your key.")

        val cleanModel = modelName.trim().ifEmpty {
            throw IllegalStateException("Please select a model for ${brain.displayName}.")
        }
        val detectedLang = LanguageDetector.detectLanguage(secEval.sanitizedPayload)
        val systemPrompt = LanguageDetector.buildSystemPrompt(brain, detectedLang, voiceMode)

        val request = when (brain) {
            BrainType.GEMINI -> buildGeminiRequest(cleanModel, apiKey, systemPrompt, history, secEval.sanitizedPayload)
            BrainType.CLAUDE -> buildClaudeRequest(cleanModel, apiKey, systemPrompt, history, secEval.sanitizedPayload)
            BrainType.GROQ_LLAMA -> buildOpenAiCompatRequest(
                url = "https://api.groq.com/openai/v1/chat/completions",
                model = cleanModel,
                apiKey = apiKey,
                systemPrompt = systemPrompt,
                history = history,
                userPrompt = secEval.sanitizedPayload
            )
            BrainType.CUSTOM -> {
                val urlCheck = InputSanitizer.validateCustomBrainUrl(customUrl ?: "")
                if (!urlCheck.isAllowed) throw SecurityException(urlCheck.reason)
                buildOpenAiCompatRequest(
                    url = urlCheck.sanitizedText,
                    model = cleanModel,
                    apiKey = apiKey,
                    systemPrompt = systemPrompt,
                    history = history,
                    userPrompt = secEval.sanitizedPayload
                )
            }
        }

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val rawErr = response.body?.string()?.take(280) ?: "HTTP ${response.code}"
                // Never echo API keys in error text
                val safeErr = rawErr.replace(apiKey, "***")
                throw IllegalStateException("${brain.displayName} API error (${response.code}): $safeErr")
            }

            val contentType = response.header("Content-Type") ?: ""
            val body = response.body ?: throw IllegalStateException("Empty response body.")

            if (contentType.contains("application/json", ignoreCase = true)) {
                val fullText = extractNonStreamingText(brain, body.string())
                if (fullText.isNotEmpty()) emit(fullText)
                return@use
            }

            BufferedReader(body.charStream()).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line?.trim().orEmpty()
                    if (!trimmed.startsWith("data:")) continue
                    val data = trimmed.removePrefix("data:").trim()
                    if (data == "[DONE]" || data.isEmpty()) continue

                    val chunk = extractStreamingDelta(brain, data)
                    if (chunk.isNotEmpty()) {
                        emit(chunk)
                    }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun buildGeminiRequest(
        model: String,
        apiKey: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        userPrompt: String
    ): Request {
        val safeModel = when {
    model.contains("pro", ignoreCase = true) -> "gemini-3.8-flash"
    model.contains("2.5") -> "gemini-3.6-flash"
    else -> "gemini-3.5-flash-lite"
        }
        val contents = buildJsonArray {
            history.takeLast(14).forEach { msg ->
                add(buildJsonObject {
                    put("role", if (msg.role == MessageRole.USER) "user" else "model")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", msg.content) })
                    })
                })
            }
            add(buildJsonObject {
                put("role", "user")
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", userPrompt) })
                })
            })
        }

        val payload = buildJsonObject {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", systemPrompt) })
                })
            })
            put("contents", contents)
        }

        return Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$safeModel:streamGenerateContent?alt=sse")
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private fun buildClaudeRequest(
        model: String,
        apiKey: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        userPrompt: String
    ): Request {
        val messages = buildJsonArray {
            history.takeLast(14).forEach { msg ->
                add(buildJsonObject {
                    put("role", if (msg.role == MessageRole.USER) "user" else "assistant")
                    put("content", msg.content)
                })
            }
            add(buildJsonObject {
                put("role", "user")
                put("content", userPrompt)
            })
        }

        val payload = buildJsonObject {
            put("model", model)
            put("max_tokens", 4096)
            put("stream", true)
            put("system", systemPrompt)
            put("messages", messages)
        }

        return Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private fun buildOpenAiCompatRequest(
        url: String,
        model: String,
        apiKey: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        userPrompt: String
    ): Request {
        val messages = buildJsonArray {
            add(buildJsonObject {
                put("role", "system")
                put("content", systemPrompt)
            })
            history.takeLast(14).forEach { msg ->
                add(buildJsonObject {
                    put("role", if (msg.role == MessageRole.USER) "user" else "assistant")
                    put("content", msg.content)
                })
            }
            add(buildJsonObject {
                put("role", "user")
                put("content", userPrompt)
            })
        }

        val payload = buildJsonObject {
            put("model", model)
            put("stream", true)
            put("messages", messages)
        }

        return Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private fun extractStreamingDelta(brain: BrainType, jsonLine: String): String {
        val obj = runCatching { json.parseToJsonElement(jsonLine).jsonObject }.getOrNull() ?: return ""
        return when (brain) {
            BrainType.GEMINI -> extractGeminiText(obj)
            BrainType.CLAUDE -> {
                val type = obj["type"]?.jsonPrimitive?.contentOrNull
                if (type == "content_block_delta") {
                    obj["delta"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull ?: ""
                } else {
                    ""
                }
            }
            BrainType.GROQ_LLAMA, BrainType.CUSTOM -> extractOpenAiDelta(obj)
        }
    }

    private fun extractNonStreamingText(brain: BrainType, rawJson: String): String {
        val obj = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return ""
        return when (brain) {
            BrainType.GEMINI -> extractGeminiText(obj)
            BrainType.CLAUDE -> {
                val content = obj["content"] as? JsonArray ?: return ""
                content.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("")
            }
            BrainType.GROQ_LLAMA, BrainType.CUSTOM -> {
                val choices = obj["choices"]?.jsonArray ?: return ""
                choices.firstOrNull()?.jsonObject?.get("message")?.jsonObject
                    ?.get("content")?.jsonPrimitive?.contentOrNull ?: ""
            }
        }
    }

    private fun extractGeminiText(obj: JsonObject): String {
        val candidates = obj["candidates"] as? JsonArray ?: return ""
        val first = candidates.firstOrNull()?.jsonObject ?: return ""
        val parts = first["content"]?.jsonObject?.get("parts") as? JsonArray ?: return ""
        return parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("")
    }

    private fun extractOpenAiDelta(obj: JsonObject): String {
        val choices = obj["choices"] as? JsonArray ?: return ""
        val first = choices.firstOrNull()?.jsonObject ?: return ""
        return first["delta"]?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
            ?: first["message"]?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
            ?: ""
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
