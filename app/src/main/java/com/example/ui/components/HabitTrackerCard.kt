package com.example.ui.components

import androidx.compose.ui.graphics.Color

/**
 * Model representing a Daily Habit tracked in the HealthHub dashboard.
 */
data class HabitStreakItem(
    val id: String,
    val title: String,
    val category: String,
    val iconEmoji: String,
    val currentVal: Float,
    val targetVal: Float,
    val unit: String,
    val streakDays: Int,
    val isCompleted: Boolean,
    val accentColor: Color,
    val detailSubtitle: String,
    val weeklyHistory: List<Boolean> = listOf(true, true, true, true, true, true, false)
)
