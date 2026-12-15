package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.GoogleAppsScriptService
import com.example.data.remote.HealthHubDriveAppConfig
import com.example.data.remote.HealthHubGoogleAuthManager
import com.example.data.remote.HealthHubGoogleDriveClient
import com.example.data.remote.HealthHubOtaUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HealthHubOtaAndDriveConfigTest {

    @Test
    fun normalizeVersionTagAndIsNewerVersionCompareSemVerCorrectly() {
        assertEquals("7.1.0", HealthHubOtaUpdater.normalizeVersionTag(" v7.1.0 "))
        assertEquals("7.2.0-beta.1", HealthHubOtaUpdater.normalizeVersionTag("V7.2.0-beta.1"))

        assertTrue(HealthHubOtaUpdater.isNewerVersion("7.1.0", "7.0.0"))
        assertTrue(HealthHubOtaUpdater.isNewerVersion("v7.10.0", "7.2.0"))
        assertTrue(HealthHubOtaUpdater.isNewerVersion("v8.0.0", "7.9.9"))
        assertFalse(HealthHubOtaUpdater.isNewerVersion("v7.1.0", "7.1.0"))
        assertFalse(HealthHubOtaUpdater.isNewerVersion("7.0.0", "7.1.0"))

        assertTrue(HealthHubOtaUpdater.isNewerVersion("7.2.0-rc.1", "7.1.0"))
        assertTrue(HealthHubOtaUpdater.isNewerVersion("7.2.0-rc.2", "7.2.0-rc.1"))
        assertTrue(HealthHubOtaUpdater.isNewerVersion("7.2.0", "7.2.0-rc.2"))
        assertFalse(HealthHubOtaUpdater.isNewerVersion("7.1.0-alpha.1", "7.1.0"))
    }

    @Test
    fun parseReleaseJsonExtractsHealthHubApkAssetAndChangelog() {
        val sampleJson = """
            {
              "tag_name": "v7.2.0",
              "html_url": "https://github.com/pasitpattha-hue/HealthHub/releases/tag/v7.2.0",
              "body": "- Added Gmail OAuth 2.0\n- Added Google Drive Auto-Restore",
              "assets": [
                {
                  "name": "HealthHub-v7.2.0-pc-portable.zip",
                  "size": 95123456,
                  "browser_download_url": "https://github.com/pasitpattha-hue/HealthHub/releases/download/v7.2.0/HealthHub-v7.2.0-pc-portable.zip"
                },
                {
                  "name": "HealthHub-v7.2.0-android.apk",
                  "size": 21123456,
                  "browser_download_url": "https://github.com/pasitpattha-hue/HealthHub/releases/download/v7.2.0/HealthHub-v7.2.0-android.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = HealthHubOtaUpdater.parseReleaseJson(sampleJson, currentVersion = "7.1.0")
        assertEquals("v7.2.0", parsed.tagName)
        assertEquals("7.2.0", parsed.versionName)
        assertEquals("7.1.0", parsed.currentVersionName)
        assertTrue(parsed.isUpdateAvailable)
        assertEquals("HealthHub-v7.2.0-android.apk", parsed.apkFileName)
        assertEquals(21123456L, parsed.apkSizeBytes)
        assertTrue(parsed.apkDownloadUrl!!.endsWith("HealthHub-v7.2.0-android.apk"))
        assertTrue(parsed.changelog.contains("Gmail OAuth"))
    }

    @Test
    fun serializeAndParseDriveConfigJsonRoundtripsCleanly() {
        val original = HealthHubDriveAppConfig(
            schemaVersion = 1,
            spreadsheetId = "1DemoHealthHubSheetId123456",
            gasUrl = "https://script.google.com/macros/s/AKfycbDemo123/exec",
            activeYear = 2026,
            updatedAt = "2026-12-13T14:00:00Z",
            updatedBy = "android",
            geminiApiKey = "demo-gem-key",
            geminiModel = "gemini-2.5-flash",
            googleClientId = "demo-google-client",
            githubReadToken = "demo-gh-token",
            stravaClientId = "123456",
            stravaClientSecret = "demo-strava-secret",
            stravaRefreshToken = "demo-strava-refresh",
            stravaAthleteName = "Pasit Runner",
        )
        val json = HealthHubGoogleDriveClient.serializeDriveConfigJson(original)
        val parsed = HealthHubGoogleDriveClient.parseDriveConfigJson(json)
        assertEquals(original, parsed)
        assertNull(HealthHubGoogleDriveClient.parseDriveConfigJson("not json"))
        assertNull(HealthHubGoogleDriveClient.parseDriveConfigJson("   "))
    }

    @Test
    fun buildWorkbookSearchQueryAndParseBatchGetToRfc4180CsvWorkCleanly() {
        val q = HealthHubGoogleDriveClient.buildWorkbookSearchQuery(2026)
        assertTrue(q.contains("name = '2026_HealthHub'"))
        assertTrue(q.contains("application/vnd.google-apps.spreadsheet"))
        assertTrue(q.contains("trashed = false"))

        val rawBatchGet = """
            {
              "spreadsheetId": "sheet_hh_1",
              "valueRanges": [
                {
                  "range": "'🥗 NUTRITION'!A1:K2",
                  "values": [
                    ["Date", "Meal", "Menu", "Calories", "Protein", "Carbs", "Fat", "Sugar", "Fiber", "Sodium", "หมายเหตุ"],
                    ["13/12/2026", "มื้อกลางวัน", "ข้าวมันไก่, ไม่หนัง", "520", "32", "55", "18", "2", "1.5", "920", "ไม่ใส่น้ำจิ้มเยอะ"]
                  ]
                },
                {
                  "range": "'🏃 WORKOUT'!A1:T1"
                }
              ]
            }
        """.trimIndent()

        val rowsByTab = HealthHubGoogleDriveClient.parseBatchGetResponse(rawBatchGet)
        assertEquals(2, rowsByTab.size)
        assertEquals(emptyList<List<String>>(), rowsByTab["🏃 WORKOUT"])

        val nutritionCsv = HealthHubGoogleDriveClient.rowsToRfc4180Csv(rowsByTab["🥗 NUTRITION"].orEmpty())
        val parsed = GoogleAppsScriptService().parseCsvMapToSheetData(mapOf("🥗 NUTRITION" to nutritionCsv))
        assertEquals(1, parsed.nutritionEntries.size)
        assertEquals("2026-12-13", parsed.nutritionEntries[0].date)
        assertEquals("ข้าวมันไก่, ไม่หนัง", parsed.nutritionEntries[0].name)
        assertEquals(520, parsed.nutritionEntries[0].calories)
    }

    @Test
    fun googleAuthManagerPersistsAndClearsSharedPreferencesState() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        HealthHubGoogleAuthManager.saveGoogleAuth(
            context = context,
            email = "athlete@example.com",
            name = "HealthHub User",
            accessToken = "ya29.dummy-token",
            expiresAtEpochMs = 1_900_000_000_000L,
        )

        val saved = HealthHubGoogleAuthManager.readAuthState(context)
        assertTrue(saved.isSignedIn)
        assertEquals("athlete@example.com", saved.email)
        assertEquals("HealthHub User", saved.name)
        assertEquals("ya29.dummy-token", saved.accessToken)
        assertEquals(1_900_000_000_000L, saved.expiresAtEpochMs)

        HealthHubGoogleAuthManager.clearCachedAccessToken(context)
        assertTrue(HealthHubGoogleAuthManager.isGoogleSignedIn(context))
        assertEquals("", HealthHubGoogleAuthManager.getGoogleAccessToken(context))

        HealthHubGoogleAuthManager.clearGoogleAuth(context)
        assertFalse(HealthHubGoogleAuthManager.isGoogleSignedIn(context))
        assertEquals("", HealthHubGoogleAuthManager.getGoogleAccountEmail(context))
    }

    @Test
    fun settingsProgressiveDisclosureAutoCollapsesOnlyWhenConnected() {
        assertFalse(
            com.example.ui.components.shouldAutoCollapseAdvancedSettings(
                googleSignedIn = false,
                spreadsheetId = com.example.data.model.HealthConstants.DEFAULT_SPREADSHEET_ID
            )
        )
        assertFalse(
            com.example.ui.components.shouldAutoCollapseAdvancedSettings(
                googleSignedIn = false,
                spreadsheetId = "   "
            )
        )
        assertTrue(
            com.example.ui.components.shouldAutoCollapseAdvancedSettings(
                googleSignedIn = true,
                spreadsheetId = com.example.data.model.HealthConstants.DEFAULT_SPREADSHEET_ID
            )
        )
        assertTrue(
            com.example.ui.components.shouldAutoCollapseAdvancedSettings(
                googleSignedIn = false,
                spreadsheetId = "1ConfiguredDemoHealthHubSheetId"
            )
        )
    }
}
