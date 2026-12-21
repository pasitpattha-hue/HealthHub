package com.example

import com.example.data.remote.GeminiService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Gemini4ModelTest {

    @Test
    fun defaultsToGemini4HeliumAndPreservesAllGemini4Models() {
        assertEquals("gemini-4-helium", GeminiService.DEFAULT_GEMINI_MODEL)
        assertEquals("gemini-4-helium", GeminiService.normalizeModelId(""))
        assertEquals("gemini-4-hydrogen", GeminiService.normalizeModelId("gemini-4-hydrogen"))
        assertEquals("gemini-4-carbon", GeminiService.normalizeModelId("gemini-4-carbon"))
        assertEquals("gemini-4-neon", GeminiService.normalizeModelId("gemini-4-neon"))
        assertEquals("gemini-3.8-flash", GeminiService.normalizeModelId("gemini-3.8-flash"))
        assertTrue(GeminiService.SUPPORTED_MODELS.any { it.id == "gemini-4-helium" })
        assertTrue(GeminiService.SUPPORTED_MODELS.any { it.id == "gemini-4-carbon" })
    }

    @Test
    fun parseAvailableModelsRanksGemini4FirstAndFiltersNonChatModels() {
        val raw = """
            {
              "models": [
                { "name": "models/gemini-2.5-flash", "displayName": "Gemini 2.5 Flash", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-nano-banana-3", "displayName": "Nano Banana 3", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-3.5-transcribe", "displayName": "Transcribe", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/lyria-4", "displayName": "Lyria 4", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-3.8-flash", "displayName": "Gemini 3.8 Flash", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-flash-latest", "displayName": "Gemini Flash Latest", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-4-carbon", "displayName": "Gemini 4 Carbon", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-4-helium", "displayName": "Gemini 4 Helium", "supportedGenerationMethods": ["generateContent"] },
                { "name": "models/gemini-4-hydrogen", "displayName": "Gemini 4 Hydrogen", "supportedGenerationMethods": ["generateContent"] }
              ]
            }
        """.trimIndent()

        val parsed = GeminiService.parseAvailableModelsJson(raw)
        val ids = parsed.map { it.id }
        assertEquals(
            listOf(
                "gemini-4-helium",
                "gemini-4-hydrogen",
                "gemini-4-carbon",
                "gemini-flash-latest",
                "gemini-3.8-flash",
                "gemini-2.5-flash"
            ),
            ids
        )
        assertFalse(ids.contains("gemini-nano-banana-3"))
        assertFalse(ids.contains("gemini-3.5-transcribe"))
        assertFalse(ids.contains("lyria-4"))
    }

    @Test
    fun extractResponseTextSkipsGemini4ThoughtParts() {
        val body = """
            {
              "candidates": [{
                "content": {
                  "parts": [
                    { "thought": true, "text": "internal reasoning..." },
                    { "text": "OK" }
                  ]
                }
              }]
            }
        """.trimIndent()
        assertEquals("OK", GeminiService.extractResponseText(body))
    }
}
