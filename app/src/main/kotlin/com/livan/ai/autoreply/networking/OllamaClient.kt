package com.livan.ai.autoreply.networking

import com.livan.ai.autoreply.data.AiProvider
import com.livan.ai.autoreply.data.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class OllamaTestResult(
    val isSuccess: Boolean,
    val latencyMs: Long,
    val models: List<String> = emptyList(),
    val errorMessage: String? = null,
    val resolvedHost: String? = null
)

class OllamaClient {

    private fun buildHttpClient(timeoutSeconds: Int): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            .writeTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    suspend fun generateChatReply(
        settings: AppSettings,
        systemPrompt: String,
        userMessage: String,
        conversationHistory: List<Pair<String, String>> = emptyList()
    ): Result<String> = withContext(Dispatchers.IO) {
        when (settings.resolvedProvider()) {
            AiProvider.GEMINI -> generateGeminiReply(settings, systemPrompt, userMessage, conversationHistory)
            AiProvider.OPENAI_COMPAT -> generateOpenAiCompatReply(settings, systemPrompt, userMessage, conversationHistory)
            AiProvider.OLLAMA -> generateOllamaReply(settings, systemPrompt, userMessage, conversationHistory)
        }
    }

    private fun generateGeminiReply(
        settings: AppSettings,
        systemPrompt: String,
        userMessage: String,
        conversationHistory: List<Pair<String, String>>
    ): Result<String> {
        val apiKey = settings.geminiApiKey.trim()
        if (apiKey.isBlank()) {
            return Result.failure(IOException("Falta configurar tu API Key de Google Gemini en la pestaña IA."))
        }

        val primaryModel = settings.geminiModel.trim().removePrefix("models/").ifBlank { "gemini-3.5-flash-lite" }
        val candidateModels = linkedSetOf(
            primaryModel,
            "gemini-3.5-flash-lite",
            "gemini-flash-lite-latest"
        ).toList()

        val client = buildHttpClient(settings.timeoutSeconds)
        val mediaType = "application/json; charset=utf-8".toMediaType()

        val payloadJson = JSONObject().apply {
            if (systemPrompt.isNotBlank()) {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemPrompt.trim())))
                })
            }

            val contents = JSONArray()
            conversationHistory.takeLast(settings.maxContextMessages).forEach { (role, content) ->
                val geminiRole = if (role.equals("assistant", ignoreCase = true) || role.equals("model", ignoreCase = true)) {
                    "model"
                } else {
                    "user"
                }
                contents.put(JSONObject().apply {
                    put("role", geminiRole)
                    put("parts", JSONArray().put(JSONObject().put("text", content)))
                })
            }
            contents.put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userMessage.trim())))
            })
            put("contents", contents)

            put("generationConfig", JSONObject().apply {
                put("temperature", settings.temperature.toDouble())
                put("maxOutputTokens", 280)
                put("stopSequences", JSONArray().apply {
                    put("\nUser:")
                    put("\nUsuario:")
                    put("\nLivan:")
                    put("\nLiván:")
                    put("\nContacto:")
                })
            })

            put("safetySettings", JSONArray().apply {
                listOf(
                    "HARM_CATEGORY_HARASSMENT",
                    "HARM_CATEGORY_HATE_SPEECH",
                    "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                    "HARM_CATEGORY_DANGEROUS_CONTENT"
                ).forEach { cat ->
                    put(JSONObject().apply {
                        put("category", cat)
                        put("threshold", "BLOCK_ONLY_HIGH")
                    })
                }
            })
        }

        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
        var lastError: Exception? = null

        for (modelName in candidateModels) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$encodedKey"
            try {
                val request = Request.Builder()
                    .url(url)
                    .post(payloadJson.toString().toRequestBody(mediaType))
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "LivanAIAutoReply/1.1 (Android)")
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val errMsg = extractJsonErrorMessage(bodyStr) ?: "HTTP ${response.code}: ${response.message}"
                        lastError = IOException("Gemini ($modelName): $errMsg")
                        // Reintentar con modelo de respaldo si es 404 (modelo deprecado) o 503 (alta demanda temporal)
                        if (response.code == 404 || response.code == 503 || response.code == 429) {
                            continue
                        }
                        return Result.failure(lastError!!)
                    }

                    val root = JSONObject(bodyStr)
                    val candidates = root.optJSONArray("candidates")
                    if (candidates != null && candidates.length() > 0) {
                        val contentObj = candidates.getJSONObject(0).optJSONObject("content")
                        val parts = contentObj?.optJSONArray("parts")
                        if (parts != null) {
                            val sb = StringBuilder()
                            for (i in 0 until parts.length()) {
                                val part = parts.optJSONObject(i) ?: continue
                                if (part.optBoolean("thought", false)) continue
                                sb.append(part.optString("text", ""))
                            }
                            val cleaned = cleanModelOutput(sb.toString())
                            if (cleaned.isNotBlank()) {
                                return Result.success(cleaned)
                            }
                        }
                    }
                    lastError = IOException("Gemini devolvió una respuesta vacía ($modelName)")
                }
            } catch (e: Exception) {
                lastError = e
            }
        }

        return Result.failure(lastError ?: IOException("No se pudo obtener respuesta de Google Gemini"))
    }

    private fun generateOpenAiCompatReply(
        settings: AppSettings,
        systemPrompt: String,
        userMessage: String,
        conversationHistory: List<Pair<String, String>>
    ): Result<String> {
        val apiKey = settings.openAiApiKey.trim()
        if (apiKey.isBlank()) {
            return Result.failure(IOException("Falta configurar tu API Key en la pestaña IA."))
        }
        val baseUrl = settings.openAiBaseUrl.trim().removeSuffix("/").ifBlank { "https://api.groq.com/openai/v1" }
        val url = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"
        val model = settings.openAiModel.trim().ifBlank { "llama-3.3-70b-versatile" }
        val client = buildHttpClient(settings.timeoutSeconds)

        return try {
            val messagesArray = JSONArray()
            if (systemPrompt.isNotBlank()) {
                messagesArray.put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt.trim())
                })
            }
            conversationHistory.takeLast(settings.maxContextMessages).forEach { (role, content) ->
                messagesArray.put(JSONObject().apply {
                    put("role", role)
                    put("content", content)
                })
            }
            messagesArray.put(JSONObject().apply {
                put("role", "user")
                put("content", userMessage.trim())
            })

            val rootJson = JSONObject().apply {
                put("model", model)
                put("temperature", settings.temperature.toDouble())
                put("max_tokens", 260)
                put("messages", messagesArray)
            }

            val mediaType = "application/json; charset=utf-8".toMediaType()
            val request = Request.Builder()
                .url(url)
                .post(rootJson.toString().toRequestBody(mediaType))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer $apiKey")
                .header("User-Agent", "LivanAIAutoReply/1.1 (Android)")
                .build()

            client.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errMsg = extractJsonErrorMessage(bodyStr) ?: "HTTP ${response.code}: ${response.message}"
                    return Result.failure(IOException("API ($model): $errMsg"))
                }
                val json = JSONObject(bodyStr)
                val choices = json.optJSONArray("choices")
                if (choices != null && choices.length() > 0) {
                    val content = choices.getJSONObject(0)
                        .optJSONObject("message")
                        ?.optString("content", "")
                        .orEmpty()
                    val cleaned = cleanModelOutput(content)
                    if (cleaned.isNotBlank()) {
                        return Result.success(cleaned)
                    }
                }
                Result.failure(IOException("No se pudo extraer la respuesta del proveedor API"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun generateOllamaReply(
        settings: AppSettings,
        systemPrompt: String,
        userMessage: String,
        conversationHistory: List<Pair<String, String>>
    ): Result<String> {
        val client = buildHttpClient(settings.timeoutSeconds)
        val url = settings.buildFullUrl()

        return try {
            val rootJson = JSONObject().apply {
                put("model", settings.selectedModel)
                put("stream", false)

                val options = JSONObject().apply {
                    put("temperature", settings.temperature.toDouble())
                    val stopArray = JSONArray().apply {
                        put("\nUser:")
                        put("\nUsuario:")
                        put("\nLivan:")
                        put("\nLiván:")
                        put("\nIván:")
                        put("\nIvan:")
                        put("\nContacto:")
                        put("\nRemitente:")
                        put("\n[")
                    }
                    put("stop", stopArray)
                }
                put("options", options)

                val messagesArray = JSONArray()
                if (systemPrompt.isNotBlank()) {
                    messagesArray.put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemPrompt.trim())
                    })
                }
                conversationHistory.takeLast(settings.maxContextMessages).forEach { (role, content) ->
                    messagesArray.put(JSONObject().apply {
                        put("role", role)
                        put("content", content)
                    })
                }
                messagesArray.put(JSONObject().apply {
                    put("role", "user")
                    put("content", userMessage.trim())
                })

                put("messages", messagesArray)
            }

            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = rootJson.toString().toRequestBody(mediaType)

            val request = Request.Builder()
                .url(url)
                .post(requestBody)
                .header("Content-Type", "application/json")
                .header("User-Agent", "LivanAIAutoReply/1.1 (Android)")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string().orEmpty()
                    return Result.failure(
                        IOException("HTTP ${response.code}: ${response.message}. $errorBody")
                    )
                }

                val responseBody = response.body?.string()
                    ?: return Result.failure(IOException("Respuesta vacía del servidor Ollama"))

                val responseJson = JSONObject(responseBody)

                if (responseJson.has("message")) {
                    val messageObj = responseJson.getJSONObject("message")
                    val content = messageObj.optString("content", "").trim()
                    if (content.isNotBlank()) {
                        val cleaned = cleanModelOutput(content)
                        if (cleaned.isNotBlank()) {
                            return Result.success(cleaned)
                        }
                    }
                }

                if (responseJson.has("response")) {
                    val content = responseJson.optString("response", "").trim()
                    if (content.isNotBlank()) {
                        val cleaned = cleanModelOutput(content)
                        if (cleaned.isNotBlank()) {
                            return Result.success(cleaned)
                        }
                    }
                }

                Result.failure(IOException("No se pudo extraer 'message.content' de la respuesta JSON"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun testConnectionAndFetchModels(settings: AppSettings): OllamaTestResult = withContext(Dispatchers.IO) {
        when (settings.resolvedProvider()) {
            AiProvider.GEMINI -> testGeminiConnection(settings)
            AiProvider.OPENAI_COMPAT -> testOpenAiCompatConnection(settings)
            AiProvider.OLLAMA -> testOllamaConnection(settings)
        }
    }

    private fun testGeminiConnection(settings: AppSettings): OllamaTestResult {
        val apiKey = settings.geminiApiKey.trim()
        if (apiKey.isBlank()) {
            return OllamaTestResult(
                isSuccess = false,
                latencyMs = 0L,
                errorMessage = "Pega tu API Key de Google Gemini para activar las respuestas sin PC."
            )
        }
        val startTime = System.currentTimeMillis()
        val client = buildHttpClient(12)
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
        val url = "https://generativelanguage.googleapis.com/v1beta/models?key=$encodedKey"

        return try {
            val request = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", "LivanAIAutoReply/1.1 (Android)")
                .build()

            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - startTime
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val msg = extractJsonErrorMessage(body) ?: "HTTP ${response.code}: API Key no válida"
                    return OllamaTestResult(isSuccess = false, latencyMs = latency, errorMessage = msg)
                }

                val json = JSONObject(body)
                val modelsArr = json.optJSONArray("models")
                val filtered = mutableListOf<String>()
                if (modelsArr != null) {
                    for (i in 0 until modelsArr.length()) {
                        val m = modelsArr.optJSONObject(i) ?: continue
                        val methods = m.optJSONArray("supportedGenerationMethods") ?: continue
                        var supportsGen = false
                        for (j in 0 until methods.length()) {
                            if ("generateContent".equals(methods.optString(j), ignoreCase = true)) {
                                supportsGen = true
                                break
                            }
                        }
                        if (!supportsGen) continue
                        val name = m.optString("name", "").removePrefix("models/")
                        val lower = name.lowercase()
                        if (name.isBlank() ||
                            lower.contains("image") ||
                            lower.contains("tts") ||
                            lower.contains("transcribe") ||
                            lower.contains("lyria") ||
                            lower.contains("robotics") ||
                            lower.contains("computer-use") ||
                            lower.contains("nano-banana") ||
                            lower == "gemini-2.5-flash" ||
                            lower == "gemini-2.5-flash-lite"
                        ) continue
                        filtered.add(name)
                    }
                }

                val priority = listOf(
                    "gemini-3.5-flash-lite",
                    "gemini-3.5-flash",
                    "gemini-3.1-flash-lite",
                    "gemini-flash-lite-latest",
                    "gemini-flash-latest"
                )
                val ordered = (priority.filter { filtered.contains(it) } + filtered.filterNot { priority.contains(it) }).distinct()

                OllamaTestResult(
                    isSuccess = true,
                    latencyMs = latency,
                    models = ordered.ifEmpty { listOf("gemini-3.5-flash-lite", "gemini-3.5-flash") }
                )
            }
        } catch (e: Exception) {
            OllamaTestResult(
                isSuccess = false,
                latencyMs = 0L,
                errorMessage = "Error conectando con Google Gemini: ${e.localizedMessage ?: "sin internet"}"
            )
        }
    }

    private fun testOpenAiCompatConnection(settings: AppSettings): OllamaTestResult {
        val apiKey = settings.openAiApiKey.trim()
        if (apiKey.isBlank()) {
            return OllamaTestResult(
                isSuccess = false,
                latencyMs = 0L,
                errorMessage = "Pega tu API Key (Groq / OpenRouter / OpenAI)."
            )
        }
        val baseUrl = settings.openAiBaseUrl.trim().removeSuffix("/").ifBlank { "https://api.groq.com/openai/v1" }
        val url = "$baseUrl/models"
        val startTime = System.currentTimeMillis()
        val client = buildHttpClient(12)

        return try {
            val request = Request.Builder()
                .url(url)
                .get()
                .header("Authorization", "Bearer $apiKey")
                .header("User-Agent", "LivanAIAutoReply/1.1 (Android)")
                .build()

            client.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - startTime
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val msg = extractJsonErrorMessage(body) ?: "HTTP ${response.code}: Error de autenticación"
                    return OllamaTestResult(isSuccess = false, latencyMs = latency, errorMessage = msg)
                }
                val json = JSONObject(body)
                val dataArr = json.optJSONArray("data")
                val list = mutableListOf<String>()
                if (dataArr != null) {
                    for (i in 0 until dataArr.length()) {
                        val id = dataArr.optJSONObject(i)?.optString("id", "").orEmpty()
                        if (id.isNotBlank()) list.add(id)
                    }
                }
                OllamaTestResult(
                    isSuccess = true,
                    latencyMs = latency,
                    models = list.sorted()
                )
            }
        } catch (e: Exception) {
            OllamaTestResult(
                isSuccess = false,
                latencyMs = 0L,
                errorMessage = "Error conectando con $baseUrl: ${e.localizedMessage ?: "sin internet"}"
            )
        }
    }

    private fun testOllamaConnection(settings: AppSettings): OllamaTestResult {
        val candidates = linkedSetOf(
            settings.serverHost.trim(),
            "100.89.243.4",
            "nobara-pc",
            "10.0.0.29"
        ).filter { it.isNotBlank() }

        var lastError: Exception? = null
        for (host in candidates) {
            val testSettings = settings.copy(serverHost = host)
            val startTime = System.currentTimeMillis()
            val client = buildHttpClient(4)
            val tagsUrl = "${testSettings.buildBaseUrl()}/api/tags"

            try {
                val request = Request.Builder()
                    .url(tagsUrl)
                    .get()
                    .header("User-Agent", "LivanAIAutoReply/1.1 (Android)")
                    .build()

                client.newCall(request).execute().use { response ->
                    val latency = System.currentTimeMillis() - startTime
                    if (response.isSuccessful) {
                        val body = response.body?.string().orEmpty()
                        val json = JSONObject(body)
                        val modelsList = mutableListOf<String>()
                        if (json.has("models")) {
                            val modelsArray = json.getJSONArray("models")
                            for (i in 0 until modelsArray.length()) {
                                val modelObj = modelsArray.getJSONObject(i)
                                val name = modelObj.optString("name", "")
                                if (name.isNotBlank()) modelsList.add(name)
                            }
                        }
                        return OllamaTestResult(
                            isSuccess = true,
                            latencyMs = latency,
                            models = modelsList,
                            resolvedHost = host
                        )
                    }
                }
            } catch (e: Exception) {
                lastError = e
            }
        }

        val baseUrl = settings.buildBaseUrl()
        val readableMsg = when {
            lastError?.message?.contains("Failed to connect", ignoreCase = true) == true ->
                "No se pudo conectar a $baseUrl. Verifica que Tailscale esté activo en tu teléfono."
            lastError?.message?.contains("timeout", ignoreCase = true) == true ->
                "Tiempo de espera agotado al conectar a $baseUrl."
            else -> lastError?.localizedMessage ?: "No se pudo conectar a $baseUrl"
        }
        return OllamaTestResult(
            isSuccess = false,
            latencyMs = 0L,
            errorMessage = readableMsg
        )
    }

    private fun extractJsonErrorMessage(raw: String): String? {
        return try {
            val obj = JSONObject(raw)
            obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        fun cleanModelOutput(raw: String): String {
            var text = raw.trim()

            // 1. Strip reasoning and thinking blocks
            text = text.replace(Regex("(?s)<think>.*?</think>"), "")
            text = text.replace(Regex("(?s)<thought>.*?</thought>"), "")
            text = text.replace(Regex("(?s)<reasoning>.*?</reasoning>"), "")
            text = text.replace(Regex("(?s)\\[pensamiento:.*?\\]", RegexOption.IGNORE_CASE), "")

            // 2. Strip markdown blocks if enclosed
            if (text.startsWith("```") && text.endsWith("```")) {
                text = text.removeSurrounding("```").trim()
            }

            // 3. Strip outer quotation marks
            if ((text.startsWith("\"") && text.endsWith("\"")) || (text.startsWith("'") && text.endsWith("'"))) {
                text = text.substring(1, text.length - 1).trim()
            }

            // 4. Strip dialogue prefixes
            text = text.replace(Regex("^(?:Livan|Liván|Livana|Iván|Ivan|Yo|Asistente|Bot|IA|Respuesta|Mensaje|Output):\\s*", RegexOption.IGNORE_CASE), "")

            // 5. Strip outer quotation marks again if inside prefix
            if ((text.startsWith("\"") && text.endsWith("\"")) || (text.startsWith("'") && text.endsWith("'"))) {
                text = text.substring(1, text.length - 1).trim()
            }

            // 6. Remove customer service endings
            val servicePhrases = listOf(
                Regex("¿?En qué (?:más )?te puedo (?:ayudar|colaborar).*?$", RegexOption.IGNORE_CASE),
                Regex("¿?Qué más puedo hacer por ti.*?$", RegexOption.IGNORE_CASE),
                Regex("¿?En qué te ayudo.*?$", RegexOption.IGNORE_CASE),
                Regex("Si necesitas algo(?: más)?, solo dime.*?$", RegexOption.IGNORE_CASE),
                Regex("Quedo a tu disposición.*?$", RegexOption.IGNORE_CASE),
                Regex("Espero haberte ayudado.*?$", RegexOption.IGNORE_CASE)
            )
            for (regex in servicePhrases) {
                text = text.replace(regex, "").trim()
            }

            return text.trim()
        }
    }
}
