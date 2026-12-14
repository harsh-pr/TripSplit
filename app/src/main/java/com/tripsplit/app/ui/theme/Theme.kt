package com.tripsplit.app.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.tripsplit.app.domain.ExpenseCategory

object AmoledColors {
    // True Monochrome Pitch-Black + Graphite Surfaces
    val Black = Color(0xFF000000)
    val Surface = Color(0xFF0C0C0F)
    val SurfaceElevated = Color(0xFF141418)
    val SurfaceHighlight = Color(0xFF1F1F26)
    val CapsuleSurface = Color(0xFF121216)
    val CapsulePill = Color(0xFF272730)

    val Border = Color(0xFF26262F)
    val BorderSoft = Color(0xFF1B1B22)
    val BorderStrong = Color(0xFF3A3A47)

    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFFA0A0AC)
    val TextMuted = Color(0xFF666672)

    // Primary Monochrome Interactive Accent
    val AccentWhite = Color(0xFFF4F4F6)
    val AccentSubtleBg = Color(0xFF22222A)

    // Restrained Semantic Accents (used strictly on small indicators/amounts, never loud full boxes)
    val Emerald = Color(0xFF34D399)   // Positive / Online indicator
    val EmeraldDim = Color(0xFF181D1B)
    val Amber = Color(0xFFFBBF24)     // Cash indicator
    val AmberDim = Color(0xFF1E1C16)
    val Indigo = Color(0xFFD4D4DE)    // Monochrome Silver for Personal (no blue tint)
    val IndigoDim = Color(0xFF1C1C22)
    val Cyan = Color(0xFFD4D4DE)      // Monochrome Silver for Group Summary
    val Coral = Color(0xFFFB7185)     // Negative / Over-budget / Delete
    val CoralDim = Color(0xFF241518)

    val HeroCardBrush = Brush.verticalGradient(
        colors = listOf(Color(0xFF16161B), Color(0xFF0B0B0E))
    )
    val PersonalHeroBrush = Brush.verticalGradient(
        colors = listOf(Color(0xFF17171D), Color(0xFF0B0B0E))
    )
}

fun ExpenseCategory.icon(): ImageVector = when (this) {
    ExpenseCategory.FOOD -> Icons.Rounded.Restaurant
    ExpenseCategory.TRAVEL -> Icons.Rounded.Train
    ExpenseCategory.STAY -> Icons.Rounded.Hotel
    ExpenseCategory.LOCAL_TRANSPORT -> Icons.Rounded.DirectionsCar
    ExpenseCategory.ACTIVITIES -> Icons.Rounded.Explore
    ExpenseCategory.SHOPPING -> Icons.Rounded.ShoppingBag
    ExpenseCategory.MISC -> Icons.AutoMirrored.Rounded.ReceiptLong
}

fun ExpenseCategory.accentColor(): Color = when (this) {
    ExpenseCategory.FOOD -> AmoledColors.Amber
    ExpenseCategory.TRAVEL -> AmoledColors.TextPrimary
    ExpenseCategory.STAY -> AmoledColors.TextSecondary
    ExpenseCategory.LOCAL_TRANSPORT -> AmoledColors.Emerald
    ExpenseCategory.ACTIVITIES -> AmoledColors.TextPrimary
    ExpenseCategory.SHOPPING -> AmoledColors.TextSecondary
    ExpenseCategory.MISC -> AmoledColors.TextMuted
}

private val AmoledColorScheme = darkColorScheme(
    primary = AmoledColors.AccentWhite,
    onPrimary = Color.Black,
    secondary = AmoledColors.TextSecondary,
    onSecondary = Color.Black,
    tertiary = AmoledColors.TextSecondary,
    background = AmoledColors.Black,
    onBackground = AmoledColors.TextPrimary,
    surface = AmoledColors.Surface,
    onSurface = AmoledColors.TextPrimary,
    surfaceVariant = AmoledColors.SurfaceElevated,
    onSurfaceVariant = AmoledColors.TextSecondary,
    outline = AmoledColors.Border,
    error = AmoledColors.Coral
)

val TripSplitTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 31.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.9).sp,
        fontFeatureSettings = "tnum",
        color = AmoledColors.TextPrimary
    ),
    headlineMedium = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
        fontFeatureSettings = "tnum",
        color = AmoledColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
        color = AmoledColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        color = AmoledColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        color = AmoledColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
        color = AmoledColors.TextSecondary
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum",
        color = AmoledColors.TextMuted
    )
)

@Composable
fun TripSplitTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AmoledColorScheme,
        typography = TripSplitTypography,
        content = content
    )
}
