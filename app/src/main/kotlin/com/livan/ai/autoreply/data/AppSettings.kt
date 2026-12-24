package com.livan.ai.autoreply.data

import kotlinx.serialization.Serializable

enum class AiProvider(val displayName: String, val shortLabel: String) {
    GEMINI("Google Gemini (Sin PC)", "Gemini"),
    OPENAI_COMPAT("Groq / OpenAI API", "Groq / API"),
    OLLAMA("Ollama Local (PC / Tailscale)", "Ollama PC");

    companion object {
        fun fromName(name: String?): AiProvider {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: GEMINI
        }
    }
}

@Serializable
data class AppSettings(
    val isMasterEnabled: Boolean = true,
    val aiProvider: String = AiProvider.GEMINI.name,
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-3.5-flash-lite",
    val openAiBaseUrl: String = "https://api.groq.com/openai/v1",
    val openAiApiKey: String = "",
    val openAiModel: String = "llama-3.3-70b-versatile",
    val serverHost: String = "100.89.243.4",
    val serverPort: Int = 11434,
    val apiEndpoint: String = "/api/chat",
    val selectedModel: String = "livan:latest",
    val timeoutSeconds: Int = 30,
    val temperature: Float = 0.4f,
    val defaultPersonality: String = PersonalityPreset.NATURAL.name,
    val customSystemPrompt: String = PersonalityPreset.NATURAL.defaultPrompt,
    val maxContextMessages: Int = 5,
    val maxRepliesPerMinute: Int = 5,
    val cooldownSecondsPerContact: Int = 10,
    val ignoreGroupsGlobally: Boolean = true,
    val requireManualConfirmation: Boolean = false,
    val replyPrefix: String = ""
) {
    fun resolvedProvider(): AiProvider = AiProvider.fromName(aiProvider)

    fun activeModelName(): String = when (resolvedProvider()) {
        AiProvider.GEMINI -> geminiModel.ifBlank { "gemini-3.5-flash-lite" }
        AiProvider.OPENAI_COMPAT -> openAiModel.ifBlank { "llama-3.3-70b-versatile" }
        AiProvider.OLLAMA -> selectedModel.ifBlank { "livan:latest" }
    }

    fun activeProviderDisplayName(): String = resolvedProvider().displayName

    fun activeConnectionSummary(): String = when (resolvedProvider()) {
        AiProvider.GEMINI -> if (geminiApiKey.isNotBlank()) "Nube directa (API Key configurada)" else "Falta pegar API Key en pestaña IA"
        AiProvider.OPENAI_COMPAT -> openAiBaseUrl.trim().removeSuffix("/")
        AiProvider.OLLAMA -> "$serverHost:$serverPort"
    }

    fun getEffectiveSystemPrompt(): String {
        val preset = PersonalityPreset.fromName(defaultPersonality)
        return if (preset == PersonalityPreset.PERSONALIZADA && customSystemPrompt.isNotBlank()) {
            customSystemPrompt
        } else if (customSystemPrompt.isNotBlank()) {
            customSystemPrompt
        } else {
            preset.defaultPrompt
        }
    }

    fun buildFullUrl(): String {
        val cleanHost = serverHost.trim().removeSuffix("/")
        val formattedHost = if (!cleanHost.startsWith("http://") && !cleanHost.startsWith("https://")) {
            "http://$cleanHost"
        } else {
            cleanHost
        }
        val cleanEndpoint = if (apiEndpoint.startsWith("/")) apiEndpoint else "/$apiEndpoint"
        return "$formattedHost:$serverPort$cleanEndpoint"
    }

    fun buildBaseUrl(): String {
        val cleanHost = serverHost.trim().removeSuffix("/")
        val formattedHost = if (!cleanHost.startsWith("http://") && !cleanHost.startsWith("https://")) {
            "http://$cleanHost"
        } else {
            cleanHost
        }
        return "$formattedHost:$serverPort"
    }
}
