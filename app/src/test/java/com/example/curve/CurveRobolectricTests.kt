package com.example.curve

import androidx.test.core.app.ApplicationProvider
import com.example.data.health.ActivityFileFormat
import com.example.data.health.DriveActivityFile
import com.example.data.local.AppDatabase
import com.example.data.local.CurveCacheStore
import com.example.data.remote.GeminiService
import com.example.data.remote.HealthHubGoogleDriveClient
import com.example.domain.curve.CurveFeatureEngine
import com.example.domain.curve.CurveSummaryJson
import com.example.ui.theme.AppLanguage
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeminiCurveCritiqueTest {

    private fun summary() = CurveFeatureEngine.build(CurveFixtures.parseOk(CurveFixtures.buildFit(CurveFixtures.points(2400))))

    @Test
    fun missingKeyFallsBackToDeterministicOfflineCritique() = runBlocking {
        val svc = GeminiService()
        val a = svc.critiqueWorkoutCurve(summary(), AppLanguage.TH).getOrThrow()
        val b = svc.critiqueWorkoutCurve(summary(), AppLanguage.TH).getOrThrow()
        assertEquals("offline", a.source)
        assertNull(a.model)
        assertFalse(a.aiIncomplete)
        assertEquals(a.copy(createdAtIso = ""), b.copy(createdAtIso = ""))
        assertTrue(a.recommendationsTh.size in 1..3)
        // Robolectric hides keys, so even an explicit override stays offline (no network in unit tests).
        val c = svc.critiqueWorkoutCurve(summary(), AppLanguage.EN, apiKeyOverride = "dummy-key").getOrThrow()
        assertEquals("offline", c.source)
    }

    @Test
    fun aiAnswerIsValidatedStrictly() {
        val svc = GeminiService()
        fun body(text: String) = JSONObject().put(
            "candidates", org.json.JSONArray().put(
                JSONObject().put("content", JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", text))))
            )
        ).toString()
        val good = """{"headlineTh":"h","pacingTh":"p","terrainTh":"t","fatigueTh":"f","recommendationsTh":["a","b"]}"""
        val ok = svc.parseCurveCritiqueResponse(body(good), "gemini-flash-latest")
        assertNotNull(ok)
        assertEquals("gemini", ok!!.source)
        assertEquals("gemini-flash-latest", ok.model)
        assertNull(svc.parseCurveCritiqueResponse(body("""{"headlineTh":"h","pacingTh":"","terrainTh":"t","fatigueTh":"f","recommendationsTh":["a"]}"""), "m"))
        assertNull(svc.parseCurveCritiqueResponse(body("""{"headlineTh":"h","pacingTh":"p","terrainTh":"t","fatigueTh":"f","recommendationsTh":["a","b","c","d"]}"""), "m"))
        assertNull(svc.parseCurveCritiqueResponse(body("""{"headlineTh":"h","pacingTh":"p","terrainTh":"t","fatigueTh":"f","recommendationsTh":[]}"""), "m"))
        assertNull(svc.parseCurveCritiqueResponse(body("not json"), "m"))
        assertNull(svc.parseCurveCritiqueResponse(body("""{"headlineTh":"${"x".repeat(601)}","pacingTh":"p","terrainTh":"t","fatigueTh":"f","recommendationsTh":["a"]}"""), "m"))
        assertNull(svc.parseCurveCritiqueResponse("{}", "m"))
    }

    @Test
    fun dynamicGeminiModelsNormalizeLegacyDeadIdsFilterNonChatAndRoundTripCache() {
        assertEquals("gemini-flash-latest", GeminiService.normalizeModelId("gemini-4-hydrogen"))
        assertEquals("gemini-flash-latest", GeminiService.normalizeModelId("gemini-3.8-flash"))
        assertEquals("gemini-flash-latest", GeminiService.normalizeModelId("   "))
        assertEquals("gemini-2.5-pro", GeminiService.normalizeModelId("gemini-2.5-pro"))

        val apiPayload = """
            {
              "models": [
                {"name": "models/embedding-001", "supportedGenerationMethods": ["embedContent"]},
                {"name": "models/gemini-2.5-flash-tts", "displayName": "TTS", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-2.5-pro", "displayName": "Gemini 2.5 Pro", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-flash-latest", "displayName": "Gemini Flash Latest", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3-flash-preview", "displayName": "Gemini 3 Flash Preview", "supportedGenerationMethods": ["generateContent"]}
              ]
            }
        """.trimIndent()
        val parsed = GeminiService.parseAvailableModelsJson(apiPayload)
        assertEquals(
            listOf("gemini-flash-latest", "gemini-3-flash-preview", "gemini-2.5-pro"),
            parsed.map { it.id }
        )
        val roundTripped = GeminiService.deserializeModelOptionsJson(
            GeminiService.serializeModelOptionsJson(parsed)
        )
        assertEquals(parsed.map { it.id }, roundTripped.map { it.id })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DriveActivityClientTest {

    @Test
    fun folderAndFileQueriesMatchTheSpec() {
        assertEquals(
            "name = 'Health Sync Activities' and mimeType = 'application/vnd.google-apps.folder' and trashed = false",
            HealthHubGoogleDriveClient.buildHealthSyncFolderQuery()
        )
        assertEquals(
            "'abc' in parents and trashed = false and (name contains '.fit' or name contains '.tcx' or name contains '.gpx')",
            HealthHubGoogleDriveClient.buildActivityFilesQuery("abc")
        )
        assertEquals(
            "trashed = false and (name contains '.fit' or name contains '.tcx' or name contains '.gpx')",
            HealthHubGoogleDriveClient.buildActivityFilesQuery(null)
        )
        assertTrue(HealthHubGoogleDriveClient.buildHealthSyncFolderQuery("O'Brien").contains("O\\'Brien"))
    }

    @Test
    fun listUrlIsReadOnlySortedAndNeverCarriesCredentials() {
        val url = HealthHubGoogleDriveClient.buildActivityListUrl(HealthHubGoogleDriveClient.buildActivityFilesQuery("f1"), 500, "tok en")
        assertTrue(url.startsWith("https://www.googleapis.com/drive/v3/files?"))
        assertTrue(url.contains("spaces=drive"))
        assertTrue(url.contains("orderBy=modifiedTime+desc"))
        assertTrue(url.contains("pageSize=100"))
        assertTrue(url.contains("pageToken=tok+en"))
        assertFalse(url.contains("key=")); assertFalse(url.contains("access_token"))
        assertTrue(HealthHubGoogleDriveClient.buildActivityDownloadUrl("id/1").endsWith("?alt=media"))
    }

    @Test
    fun clientSideFilterAcceptsOnlyRealActivityExtensions() {
        val raw = """{"nextPageToken":"n2","files":[
            {"id":"1","name":"Run.FIT","mimeType":"application/octet-stream","size":"1024","modifiedTime":"2026-12-13T10:00:00Z"},
            {"id":"2","name":"hike.tcx.gz","mimeType":"application/gzip","modifiedTime":"2026-12-12T10:00:00Z"},
            {"id":"3","name":"my.fitness.doc","mimeType":"x","modifiedTime":"2026-12-11T10:00:00Z"},
            {"id":"4","name":"notes.fit.txt","mimeType":"x","modifiedTime":"2026-12-10T10:00:00Z"},
            {"id":"5","name":"ride.tcx","mimeType":"text/xml","size":"x","modifiedTime":"2026-12-09T10:00:00Z"}]}"""
        val page = HealthHubGoogleDriveClient.parseActivityFilesResponse(raw, searchedWholeDrive = true)
        assertEquals(listOf("1", "2", "5"), page.files.map { it.id })
        assertEquals("n2", page.nextPageToken)
        assertTrue(page.searchedWholeDrive)
        assertEquals(ActivityFileFormat.FIT, page.files[0].format)
        assertEquals(1024L, page.files[0].sizeBytes)
        assertTrue(page.files[1].gzipped)
        assertNull(page.files[2].sizeBytes)
    }

    @Test
    fun newestFolderWinsWhenSeveralMatch() {
        val raw = """{"files":[{"id":"old","modifiedTime":"2025-01-01T00:00:00Z"},{"id":"new","modifiedTime":"2026-01-01T00:00:00Z"}]}"""
        assertEquals("new", HealthHubGoogleDriveClient.parseHealthSyncFolderResponse(raw))
        assertNull(HealthHubGoogleDriveClient.parseHealthSyncFolderResponse("""{"files":[]}"""))
        assertNull(HealthHubGoogleDriveClient.parseHealthSyncFolderResponse("garbage"))
    }

    @Test
    fun oversizedDownloadsAreRejectedBeforeAnyNetworkCall() = runBlocking {
        val file = DriveActivityFile("1", "big.fit", "x", 60L * 1024 * 1024, "t", ActivityFileFormat.FIT, false)
        try {
            HealthHubGoogleDriveClient.downloadActivityFile("token", file)
            org.junit.Assert.fail("expected TOO_LARGE")
        } catch (e: HealthHubGoogleDriveClient.DriveActivityException) {
            assertEquals("TOO_LARGE", e.code)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CurveCacheStoreTest {

    private fun tmp(): File = Files.createTempDirectory("curve_cache").toFile()

    private fun hillyEntry(key: String): CurveCacheStore.Entry {
        val pts = ArrayList<SynthPoint>()
        var dist = 0.0
        var alt = 100.0
        for (t in 0 until 3200) {
            val up = (t / 400) % 2 == 0
            pts.add(SynthPoint(t, 150 + (if (up) 12 else 0), 3.0, if (up) 84 else 80, alt, dist))
            dist += 3.0
            alt += if (up) 0.24 else -0.24
        }
        val session = CurveFixtures.parseOk(CurveFixtures.buildFit(pts))
        return CurveCacheStore.Entry(
            key, CurveFeatureEngine.build(session), CurveFeatureEngine.downsampleForChart(session), null, null, System.currentTimeMillis()
        )
    }

    @Test
    fun roundTripPreservesSummaryChartAndCritique() = runBlocking {
        val store = CurveCacheStore(tmp())
        val e = hillyEntry("drive:abc:2026-12-13T10:00:00Z")
        val critique = com.example.domain.curve.CurveHeuristicCoach.critique(e.summary, AppLanguage.TH, "2026-12-13T00:00:00Z")
        assertTrue(store.put(e.copy(critique = critique, critiqueLang = "TH")))
        val back = store.get(e.key)
        assertNotNull(back)
        assertEquals(e.summary, back!!.summary)
        assertEquals(e.chart, back.chart)
        assertEquals(critique, back.critique)
        assertEquals("TH", back.critiqueLang)
        assertEquals(CurveSummaryJson.toJson(e.summary), CurveSummaryJson.toJson(back.summary))
        assertEquals(e.key, store.latest()!!.key)
    }

    @Test
    fun corruptFileIsAMissAndGetsDeleted() = runBlocking {
        val dir = tmp()
        val store = CurveCacheStore(dir)
        val key = "drive:x:1"
        File(dir, CurveCacheStore.fileNameForKey(key)).writeText("{not json")
        assertNull(store.get(key))
        assertFalse(File(dir, CurveCacheStore.fileNameForKey(key)).exists())
    }

    @Test
    fun lruKeepsAtMostThirtyFiles() = runBlocking {
        val dir = tmp()
        val store = CurveCacheStore(dir)
        val base = hillyEntry("seed")
        val t0 = System.currentTimeMillis() - 1_000_000
        for (i in 0 until 33) {
            val key = "drive:f$i:t"
            store.put(base.copy(key = key))
            File(dir, CurveCacheStore.fileNameForKey(key)).setLastModified(t0 + i * 1000L)
            store.prune()
        }
        val files = dir.listFiles { f -> f.name.endsWith(".json") }!!
        assertTrue(files.size <= CurveCacheStore.MAX_FILES)
        assertNull(store.get("drive:f0:t"))
        assertNotNull(store.get("drive:f32:t"))
    }
}

class DatabaseVersionGuardTest {

    @Test
    fun roomStaysAtVersionSevenWithSixMigrations() {
        assertEquals(6, AppDatabase.ALL_MIGRATIONS.size)
        val candidates = listOf(
            File("src/main/java/com/example/data/local/AppDatabase.kt"),
            File("app/src/main/java/com/example/data/local/AppDatabase.kt")
        )
        val src = candidates.first { it.exists() }.readText()
        assertTrue("Room version must stay 7", Regex("""version\s*=\s*7\b""").containsMatchIn(src))
    }
}
