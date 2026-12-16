package com.example.ui.components

/**
 * Common glass / vessel size configuration for the quick-add buttons.
 */
data class GlassPreset(
    val amountMl: Int,
    val name: String,
    val vesselType: String,
    val iconEmoji: String,
    val testTag: String
)

val DEFAULT_GLASS_PRESETS = listOf(
    GlassPreset(
        amountMl = 150,
        name = "+150 ml",
        vesselType = "Cup / Sip",
        iconEmoji = "☕",
        testTag = "quick_add_150"
    ),
    GlassPreset(
        amountMl = 250,
        name = "+250 ml",
        vesselType = "Glass",
        iconEmoji = "🥛",
        testTag = "quick_add_250"
    ),
    GlassPreset(
        amountMl = 500,
        name = "+500 ml",
        vesselType = "Shaker",
        iconEmoji = "🍶",
        testTag = "quick_add_500"
    ),
    GlassPreset(
        amountMl = 750,
        name = "+750 ml",
        vesselType = "Bottle",
        iconEmoji = "🧴",
        testTag = "quick_add_750"
    )
)
