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

    @Test
    fun fallbackCandidatesAlwaysPrioritizeFastVerifiedModels() {
        val candidates = GeminiService.buildCandidateModels("gemini-4-hydrogen", allowFallback = true)
        assertEquals(
            listOf(
                "gemini-4-hydrogen",
                "gemini-4-helium",
                "gemini-3.5-flash-lite",
                "gemini-helium",
                "gemini-flash-latest"
            ),
            candidates
        )
    }

    @Test
    fun parseMealEstimatePreservesZeroCalorieBeverages() {
        val body = """
            {
              "candidates": [{
                "content": {
                  "parts": [{
                    "text": "{\"mealName\":\"Coca-Cola Zero Sugar\",\"mealType\":\"อาหารว่าง\",\"calories\":0,\"proteinG\":0,\"carbsG\":0,\"fatG\":0,\"sodiumMg\":35,\"sugarG\":0,\"fiberG\":0,\"portionSizeGrams\":330,\"confidenceScorePct\":98,\"detectedIngredients\":[\"น้ำอัดลมไม่มีน้ำตาล 330ml\"],\"coachRecommendation\":\"0 แคลอรี่ โซเดียม 35mg\"}"
                  }]
                }
              }]
            }
        """.trimIndent()
        val parsed = GeminiService().parseMealEstimateResponse(body)
        assertEquals("Coca-Cola Zero Sugar", parsed.mealName)
        assertEquals(0, parsed.calories)
        assertEquals(0.0, parsed.proteinG, 0.001)
        assertEquals(0.0, parsed.carbsG, 0.001)
        assertEquals(0.0, parsed.fatG, 0.001)
        assertEquals(35, parsed.sodiumMg)
        assertEquals(0.0, parsed.sugarG, 0.001)
    }
}
