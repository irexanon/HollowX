package com.hollow.app.ui.theme

import androidx.compose.ui.graphics.Color

// ============================================================================
// HollowX Monochromatic Palette
// - AMOLED displays: Pure #000000 canvas + deep charcoal elevated cards
// - Non-AMOLED displays: Darker neutral carbon black (#080809) canvas
// ============================================================================

// Light Scheme Roles (Pure Monochrome Crisp White & Charcoal)
val MonoPrimaryLight = Color(0xFF111113)
val MonoOnPrimaryLight = Color(0xFFFFFFFF)
val MonoPrimaryContainerLight = Color(0xFFE4E4E7)
val MonoOnPrimaryContainerLight = Color(0xFF111113)

val MonoSecondaryLight = Color(0xFF3F3F46)
val MonoSecondaryContainerLight = Color(0xFFF0F0F2)

val MonoTertiaryLight = Color(0xFF52525B)
val MonoTertiaryContainerLight = Color(0xFFEAEAEF)

val MonoErrorLight = Color(0xFFDC2626)
val MonoErrorContainerLight = Color(0xFFFEE2E2)
val MonoOnErrorContainerLight = Color(0xFF7F1D1D)

val MonoBackgroundLight = Color(0xFFF7F7F8)
val MonoSurfaceLight = Color(0xFFFFFFFF)
val MonoSurfaceVariantLight = Color(0xFFECECEF)
val MonoOnSurfaceLight = Color(0xFF111113)
val MonoOnBackgroundLight = Color(0xFF111113)
val MonoOnSurfaceVariantLight = Color(0xFF52525B)

val MonoOutlineLight = Color(0xFFA1A1AA)
val MonoOutlineVariantLight = Color(0xFFE4E4E7)

val MonoSurfaceContainerLowestLight = Color(0xFFFFFFFF)
val MonoSurfaceContainerLowLight = Color(0xFFF2F2F4)
val MonoSurfaceContainerLight = Color(0xFFEAEAEF)
val MonoSurfaceContainerHighLight = Color(0xFFE2E2E6)
val MonoSurfaceContainerHighestLight = Color(0xFFD7D7DC)
val MonoInverseSurfaceLight = Color(0xFF111113)

// Shared Monochromatic Dark Foreground & Accent Roles
val MonoPrimaryDark = Color(0xFFFFFFFF)
val MonoOnPrimaryDark = Color(0xFF000000)
val MonoPrimaryContainerDark = Color(0xFF25252B)
val MonoOnPrimaryContainerDark = Color(0xFFFFFFFF)

val MonoSecondaryDark = Color(0xFFE4E4E7)
val MonoSecondaryContainerDark = Color(0xFF222228)
val MonoOnSecondaryContainerDark = Color(0xFFF4F4F5)

val MonoTertiaryDark = Color(0xFFA1A1AA)
val MonoTertiaryContainerDark = Color(0xFF1B1B20)
val MonoOnTertiaryContainerDark = Color(0xFFE4E4E7)

val MonoErrorDark = Color(0xFFF87171)
val MonoErrorContainerDark = Color(0xFF2C1215)
val MonoOnErrorContainerDark = Color(0xFFFEE2E2)

val MonoOnSurfaceDark = Color(0xFFF4F4F5)
val MonoOnBackgroundDark = Color(0xFFF4F4F5)
val MonoOnSurfaceVariantDark = Color(0xFF9E9EA8)

val MonoOutlineDark = Color(0xFF3F3F46)
val MonoInverseSurfaceDark = Color(0xFFF4F4F5)

// 1) Pure Black AMOLED Surfaces (#000000 canvas + crisp elevated charcoal cards matching classic HollowX)
val MonoBackgroundAmoledDark = Color(0xFF000000)
val MonoSurfaceAmoledDark = Color(0xFF17171B)
val MonoSurfaceVariantAmoledDark = Color(0xFF212127)
val MonoOutlineVariantAmoledDark = Color(0xFF2D2D35)
val MonoSurfaceContainerLowestAmoledDark = Color(0xFF000000)
val MonoSurfaceContainerLowAmoledDark = Color(0xFF17171B)
val MonoSurfaceContainerAmoledDark = Color(0xFF1D1D23)
val MonoSurfaceContainerHighAmoledDark = Color(0xFF25252C)
val MonoSurfaceContainerHighestAmoledDark = Color(0xFF2E2E36)

// 2) Non-AMOLED Rich Dark Surfaces (#08080A canvas + crisp elevated charcoal cards)
val MonoBackgroundDark = Color(0xFF08080A)
val MonoSurfaceDark = Color(0xFF19191E)
val MonoSurfaceVariantDark = Color(0xFF23232A)
val MonoOutlineVariantDark = Color(0xFF303039)
val MonoSurfaceContainerLowestDark = Color(0xFF060608)
val MonoSurfaceContainerLowDark = Color(0xFF19191E)
val MonoSurfaceContainerDark = Color(0xFF1F1F26)
val MonoSurfaceContainerHighDark = Color(0xFF27272F)
val MonoSurfaceContainerHighestDark = Color(0xFF31313A)

// Window background (splash) pure black
val WindowSplashBackground = Color(0xFF000000)

// Monochrome Chart & Category Accents
val ChartBlue = Color(0xFFE4E4E7)
val ChartViolet = Color(0xFFD4D4D8)
val ChartTeal = Color(0xFFFFFFFF)
val ChartAmber = Color(0xFFA1A1AA)
val ChartRose = Color(0xFF71717A)
val ChartSlate = Color(0xFF52525B)

object ChartPalette {
    val Blue = ChartBlue
    val Violet = ChartViolet
    val Teal = ChartTeal
    val Amber = ChartAmber
    val Rose = ChartRose
    val Slate = ChartSlate
}

// Semantic Status Colors & Containers (Used strictly for status indicators/dots/badges)
val StatusConnected = Color(0xFF34D399)
val StatusActiveGreen = Color(0xFF34D399)
val StatusActiveContainer = Color(0xFF0F241B)
val StatusWorking = Color(0xFFFBBF24)
val StatusWarningAmber = Color(0xFFFBBF24)
val StatusWarningContainer = Color(0xFF281E0B)
val StatusOffline = Color(0xFFF87171)
val StatusErrorRed = Color(0xFFF87171)
val StatusErrorContainer = Color(0xFF2C1215)
val StatusInfoBlue = Color(0xFFD4D4D8)
val StatusInfoContainer = Color(0xFF1B1B1E)

// Alpha Tokens
object AlphaTokens {
    const val ICON_BLOB_BG = 0.14f
    const val HERO_SECONDARY_TEXT = 0.86f
    const val OUTLINE_BORDER = 0.45f
    const val DISABLED_ICON = 0.38f
    const val GRID_BADGE = 0.60f
}

// Backward Compatibility Aliases for Existing App Screens
val ProEmeraldPrimary = MonoPrimaryLight
val ProEmeraldDark = MonoSurfaceContainerLowAmoledDark
val ProEmeraldLight = MonoPrimaryDark
val ProEmeraldContainer = MonoPrimaryContainerLight
val ProEmeraldContainerDark = MonoPrimaryContainerDark

val ProIndigoSecondary = MonoSecondaryLight
val ProIndigoContainer = MonoSecondaryContainerLight
val ProIndigoDark = MonoSecondaryDark
val ProIndigoContainerDark = MonoSecondaryContainerDark

val ProAmberTertiary = StatusWarningAmber
val ProAmberContainer = Color(0xFFFEF3C7)
val ProAmberDark = StatusWarningAmber
val ProAmberContainerDark = StatusWarningContainer

val ProCoralError = MonoErrorLight
val ProCoralContainer = MonoErrorContainerLight
val ProCoralDark = MonoErrorDark
val ProCoralContainerDark = MonoErrorContainerDark

val ProVioletAccent = ChartViolet
val ProVioletContainer = Color(0xFFECECEF)
val ProCyanAccent = ChartTeal

val ProBackgroundLight = MonoBackgroundLight
val ProSurfaceLight = MonoSurfaceLight
val ProSurfaceLowLight = MonoSurfaceContainerLowLight
val ProSurfaceContainerLight = MonoSurfaceContainerLight
val ProSurfaceHighLight = MonoSurfaceContainerHighLight
val ProOutlineLight = MonoOutlineLight
val ProOutlineSubtleLight = MonoOutlineVariantLight

val ProBackgroundDark = MonoBackgroundAmoledDark
val ProSurfaceDark = MonoSurfaceAmoledDark
val ProSurfaceLowDark = MonoSurfaceContainerLowAmoledDark
val ProSurfaceContainerDark = MonoSurfaceContainerAmoledDark
val ProSurfaceHighDark = MonoSurfaceContainerHighAmoledDark
val ProOutlineDark = MonoOutlineDark
val ProOutlineSubtleDark = MonoOutlineVariantAmoledDark

val ProInkPrimary = MonoOnSurfaceLight
val ProInkSecondary = MonoOnSurfaceVariantLight
val ProInkTertiary = MonoOutlineLight

val ClaySecondary = MonoErrorLight
val ClaySoft = MonoErrorContainerLight
val LavenderAccent = ChartViolet
val LavenderSoft = Color(0xFFECECEF)

val TerminalBlack = Color(0xFF000000)
val TerminalGreen = Color(0xFF34D399)
