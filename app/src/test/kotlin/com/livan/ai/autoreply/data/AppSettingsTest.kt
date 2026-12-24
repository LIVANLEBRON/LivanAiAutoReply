package com.livan.ai.autoreply.data

import org.junit.Assert.*
import org.junit.Test

class AppSettingsTest {

    @Test
    fun testUrlBuildingWithTailscaleIpAndPort() {
        val settings = AppSettings(
            serverHost = "100.85.12.34",
            serverPort = 3000,
            apiEndpoint = "/api/chat"
        )

        assertEquals("http://100.85.12.34:3000/api/chat", settings.buildFullUrl())
        assertEquals("http://100.85.12.34:3000", settings.buildBaseUrl())
    }

    @Test
    fun testUrlBuildingWithHttpPrefixAndSlashEndpoint() {
        val settings = AppSettings(
            serverHost = "http://100.85.12.34/",
            serverPort = 11434,
            apiEndpoint = "api/chat"
        )

        assertEquals("http://100.85.12.34:11434/api/chat", settings.buildFullUrl())
        assertEquals("http://100.85.12.34:11434", settings.buildBaseUrl())
    }

    @Test
    fun testCloudAiProviderResolution() {
        val gemini = AppSettings(aiProvider = AiProvider.GEMINI.name, geminiModel = "gemini-3.5-flash-lite")
        assertEquals(AiProvider.GEMINI, gemini.resolvedProvider())
        assertEquals("gemini-3.5-flash-lite", gemini.activeModelName())

        val groq = AppSettings(aiProvider = AiProvider.OPENAI_COMPAT.name, openAiModel = "llama-3.3-70b-versatile")
        assertEquals(AiProvider.OPENAI_COMPAT, groq.resolvedProvider())
        assertEquals("llama-3.3-70b-versatile", groq.activeModelName())

        val ollama = AppSettings(aiProvider = AiProvider.OLLAMA.name, selectedModel = "livan:latest")
        assertEquals(AiProvider.OLLAMA, ollama.resolvedProvider())
        assertEquals("livan:latest", ollama.activeModelName())
    }
}
