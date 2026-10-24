package com.emmy.spendingtracker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AppColors {
    val Bg = Color(0xFF0E1116)
    val Surface = Color(0xFF1B2029)
    val SurfaceHigh = Color(0xFF252C38)
    val Border = Color(0xFF2E3644)
    val NavBar = Color(0xFF1A1D22)
    val Blue = Color(0xFF0A6CFF)
    val BlueDark = Color(0xFF0046B8)
    val Income = Color(0xFF22C55E)
    val Expense = Color(0xFFEF4444)
    val Muted = Color(0xFF9AA3B2)
    val Gold = Color(0xFFFFB300)

    val palette = listOf(
        0xFF0A84FF, 0xFF30D158, 0xFFFF453A, 0xFFFF9F0A, 0xFFFFD60A,
        0xFF5E5CE6, 0xFFBF5AF2, 0xFFFF375F, 0xFF40C8E0, 0xFF64D2FF, 0xFFAC8E68,
    )
}

/** Account card styles: gradient colours + content colour. */
data class CardStyle(val start: Color, val end: Color, val content: Color)

val cardStyles = listOf(
    CardStyle(Color(0xFF1677FF), Color(0xFF0040A8), Color.White),      // blue
    CardStyle(Color(0xFFFFCC00), Color(0xFFE09A00), Color(0xFF1A1A1A)), // MoMo yellow
    CardStyle(Color(0xFF8B5CF6), Color(0xFF5B21B6), Color.White),
    CardStyle(Color(0xFF10B981), Color(0xFF047857), Color.White),
    CardStyle(Color(0xFFF43F5E), Color(0xFFBE123C), Color.White),
)

@Composable
fun SpendingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AppColors.Blue,
            onPrimary = Color.White,
            secondary = AppColors.Blue,
            background = AppColors.Bg,
            onBackground = Color.White,
            surface = AppColors.Surface,
            onSurface = Color.White,
            surfaceVariant = AppColors.SurfaceHigh,
            onSurfaceVariant = AppColors.Muted,
            surfaceContainerLowest = AppColors.Bg,
            surfaceContainerLow = AppColors.Surface,
            surfaceContainer = AppColors.Surface,
            surfaceContainerHigh = AppColors.SurfaceHigh,
            surfaceContainerHighest = AppColors.SurfaceHigh,
            outline = AppColors.Border,
            outlineVariant = AppColors.Border,
            error = AppColors.Expense,
        ),
        content = content
    )
}
