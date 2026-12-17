package com.example.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.example.data.local.SeedData
import com.example.data.model.DailySummary
import com.example.data.model.DeviceSource
import com.example.data.model.GeminiChatMessage
import com.example.ui.components.BottomNavigationBar
import com.example.ui.screens.CommandScreen
import com.example.ui.screens.MainScreenTab
import com.example.ui.screens.NutritionScreen
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.LocalAppThemeMode
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ObsidianDeep

private fun previewDailySummaries(): List<DailySummary> =
    SeedData.initialDailySummaries.map { item ->
        DailySummary(
            date = item.date,
            intakeKcal = item.intakeKcal,
            carbsG = item.carbsG,
            fatG = item.fatG,
            proteinG = item.proteinG,
            sodiumMg = item.sodiumMg,
            activeBurnKcal = item.activeBurnKcal,
            workoutTitle = item.workoutTitle,
            weightKg = item.weightKg,
            weightSource = DeviceSource.EVOLT_360,
            smmKg = item.smmKg,
            bodyFatPct = item.bodyFatPct,
            aptCm = item.aptCm,
            sleepHrvMs = item.sleepHrvMs,
            sleepScore = item.sleepScore,
            sugarG = item.sugarG
        )
    }

@Composable
private fun PreviewShowcaseFrame(
    themeMode: AppThemeMode,
    selectedTab: MainScreenTab,
    content: @Composable () -> Unit
) {
    MyApplicationTheme(themeMode = themeMode) {
        CompositionLocalProvider(
            LocalAppLanguage provides AppLanguage.TH,
            LocalAppThemeMode provides themeMode
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = ObsidianDeep) {
                Scaffold(
                    containerColor = ObsidianDeep,
                    bottomBar = {
                        BottomNavigationBar(
                            selectedIndex = selectedTab.index,
                            onTabSelected = {},
                            items = MainScreenTab.entries.map { it.toBottomBarItem() },
                            onOpenTrends = {}
                        )
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ObsidianDeep)
                            .padding(innerPadding)
                    ) {
                        content()
                    }
                }
            }
        }
    }
}

@Preview(
    name = "Gotoinc Command Dark",
    widthDp = 412,
    heightDp = 915,
    showBackground = true
)
@Composable
fun GotoincCommandDarkPreview() {
    val summaries = previewDailySummaries()
    PreviewShowcaseFrame(themeMode = AppThemeMode.DARK, selectedTab = MainScreenTab.DASHBOARD) {
        CommandScreen(
            dailySummaries = summaries,
            todayMeals = SeedData.initialMeals,
            allMeals = SeedData.initialMeals,
            selectedDate = "2026-10-23",
            geminiChatMessages = listOf(
                GeminiChatMessage(
                    id = "preview-dark-1",
                    isUser = false,
                    message = "พร้อมวิเคราะห์โภชนาการ, TDEE และกราฟวิ่ง .fit/.tcx/.gpx จาก Watch ได้ทันที",
                    timestampLabel = "09:30"
                )
            ),
            waterIntakeMl = 2250,
            onAddMeal = { _, _, _, _, _, _, _ -> },
            onOpenSettings = {},
            onOpenInsights = {},
            userName = "Alex Runner"
        )
    }
}

@Preview(
    name = "Gotoinc Command Light",
    widthDp = 412,
    heightDp = 915,
    showBackground = true
)
@Composable
fun GotoincCommandLightPreview() {
    val summaries = previewDailySummaries()
    PreviewShowcaseFrame(themeMode = AppThemeMode.LIGHT, selectedTab = MainScreenTab.DASHBOARD) {
        CommandScreen(
            dailySummaries = summaries,
            todayMeals = SeedData.initialMeals,
            allMeals = SeedData.initialMeals,
            selectedDate = "2026-10-23",
            geminiChatMessages = listOf(
                GeminiChatMessage(
                    id = "preview-light-1",
                    isUser = false,
                    message = "โปรตีนวันนี้ 135g / 120g เยี่ยมมาก! พร้อมสำหรับการฟื้นฟูหลังวิ่ง Zone 2",
                    timestampLabel = "09:30"
                )
            ),
            waterIntakeMl = 2250,
            onAddMeal = { _, _, _, _, _, _, _ -> },
            onOpenSettings = {},
            onOpenInsights = {},
            userName = "Alex Runner"
        )
    }
}

@Preview(
    name = "Gotoinc Nutrition Rings",
    widthDp = 412,
    heightDp = 915,
    showBackground = true
)
@Composable
fun GotoincNutritionDarkPreview() {
    val summaries = previewDailySummaries()
    PreviewShowcaseFrame(themeMode = AppThemeMode.DARK, selectedTab = MainScreenTab.NUTRITION) {
        NutritionScreen(
            currentSummary = summaries.first(),
            todayMeals = SeedData.initialMeals,
            allMeals = SeedData.initialMeals,
            dailySummaries = summaries,
            selectedDate = "2026-10-23",
            waterIntakeMl = 2250,
            onAddMeal = { _, _, _, _, _, _, _ -> },
            onDeleteMeal = {}
        )
    }
}
