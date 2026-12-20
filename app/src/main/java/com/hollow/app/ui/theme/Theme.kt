package com.hollow.app.ui.theme

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val IsoVaultLightScheme = lightColorScheme(
    primary = MonoPrimaryLight,
    onPrimary = MonoOnPrimaryLight,
    primaryContainer = MonoPrimaryContainerLight,
    onPrimaryContainer = MonoOnPrimaryContainerLight,

    secondary = MonoSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = MonoSecondaryContainerLight,
    onSecondaryContainer = MonoSecondaryLight,

    tertiary = MonoTertiaryLight,
    onTertiary = Color.White,
    tertiaryContainer = MonoTertiaryContainerLight,
    onTertiaryContainer = MonoTertiaryLight,

    background = MonoBackgroundLight,
    onBackground = MonoOnBackgroundLight,
    surface = MonoSurfaceLight,
    onSurface = MonoOnSurfaceLight,
    surfaceVariant = MonoSurfaceVariantLight,
    onSurfaceVariant = MonoOnSurfaceVariantLight,

    surfaceContainerLowest = MonoSurfaceContainerLowestLight,
    surfaceContainerLow = MonoSurfaceContainerLowLight,
    surfaceContainer = MonoSurfaceContainerLight,
    surfaceContainerHigh = MonoSurfaceContainerHighLight,
    surfaceContainerHighest = MonoSurfaceContainerHighestLight,

    outline = MonoOutlineLight,
    outlineVariant = MonoOutlineVariantLight,
    inverseSurface = MonoInverseSurfaceLight,
    inverseOnSurface = Color.White,

    error = MonoErrorLight,
    onError = Color.White,
    errorContainer = MonoErrorContainerLight,
    onErrorContainer = MonoOnErrorContainerLight
)

// Pure Black AMOLED Monochromatic Dark Scheme (#000000 canvas)
private val IsoVaultAmoledDarkScheme = darkColorScheme(
    primary = MonoPrimaryDark,
    onPrimary = MonoOnPrimaryDark,
    primaryContainer = MonoPrimaryContainerDark,
    onPrimaryContainer = MonoOnPrimaryContainerDark,

    secondary = MonoSecondaryDark,
    onSecondary = MonoOnPrimaryDark,
    secondaryContainer = MonoSecondaryContainerDark,
    onSecondaryContainer = MonoOnSecondaryContainerDark,

    tertiary = MonoTertiaryDark,
    onTertiary = MonoOnPrimaryDark,
    tertiaryContainer = MonoTertiaryContainerDark,
    onTertiaryContainer = MonoOnTertiaryContainerDark,

    background = MonoBackgroundAmoledDark,
    onBackground = MonoOnBackgroundDark,
    surface = MonoSurfaceAmoledDark,
    onSurface = MonoOnSurfaceDark,
    surfaceVariant = MonoSurfaceVariantAmoledDark,
    onSurfaceVariant = MonoOnSurfaceVariantDark,

    surfaceBright = Color(0xFF28282D),
    surfaceDim = MonoBackgroundAmoledDark,
    surfaceContainerLowest = MonoSurfaceContainerLowestAmoledDark,
    surfaceContainerLow = MonoSurfaceContainerLowAmoledDark,
    surfaceContainer = MonoSurfaceContainerAmoledDark,
    surfaceContainerHigh = MonoSurfaceContainerHighAmoledDark,
    surfaceContainerHighest = MonoSurfaceContainerHighestAmoledDark,

    outline = MonoOutlineDark,
    outlineVariant = MonoOutlineVariantAmoledDark,
    inverseSurface = MonoInverseSurfaceDark,
    inverseOnSurface = MonoBackgroundAmoledDark,

    error = MonoErrorDark,
    onError = Color(0xFF2B070B),
    errorContainer = MonoErrorContainerDark,
    onErrorContainer = MonoOnErrorContainerDark
)

// Non-AMOLED Darker Black Monochromatic Dark Scheme (#080809 canvas)
private val IsoVaultDarkScheme = darkColorScheme(
    primary = MonoPrimaryDark,
    onPrimary = MonoOnPrimaryDark,
    primaryContainer = MonoPrimaryContainerDark,
    onPrimaryContainer = MonoOnPrimaryContainerDark,

    secondary = MonoSecondaryDark,
    onSecondary = MonoOnPrimaryDark,
    secondaryContainer = MonoSecondaryContainerDark,
    onSecondaryContainer = MonoOnSecondaryContainerDark,

    tertiary = MonoTertiaryDark,
    onTertiary = MonoOnPrimaryDark,
    tertiaryContainer = MonoTertiaryContainerDark,
    onTertiaryContainer = MonoOnTertiaryContainerDark,

    background = MonoBackgroundDark,
    onBackground = MonoOnBackgroundDark,
    surface = MonoSurfaceDark,
    onSurface = MonoOnSurfaceDark,
    surfaceVariant = MonoSurfaceVariantDark,
    onSurfaceVariant = MonoOnSurfaceVariantDark,

    surfaceBright = Color(0xFF2C2C32),
    surfaceDim = Color(0xFF050506),
    surfaceContainerLowest = MonoSurfaceContainerLowestDark,
    surfaceContainerLow = MonoSurfaceContainerLowDark,
    surfaceContainer = MonoSurfaceContainerDark,
    surfaceContainerHigh = MonoSurfaceContainerHighDark,
    surfaceContainerHighest = MonoSurfaceContainerHighestDark,

    outline = MonoOutlineDark,
    outlineVariant = MonoOutlineVariantDark,
    inverseSurface = MonoInverseSurfaceDark,
    inverseOnSurface = MonoBackgroundDark,

    error = MonoErrorDark,
    onError = Color(0xFF2B070B),
    errorContainer = MonoErrorContainerDark,
    onErrorContainer = MonoOnErrorContainerDark
)

/**
 * Detects whether this device uses an AMOLED/OLED display panel.
 * Returns true for AMOLED panels (pure #000000 black) and false for LCD/IPS/non-AMOLED panels
 * (uses darker carbon black #080809 instead).
 */
@SuppressLint("PrivateApi")
fun detectAmoledDisplay(context: Context): Boolean {
    try {
        val sysPropClass = Class.forName("android.os.SystemProperties")
        val getMethod = sysPropClass.getMethod("get", String::class.java, String::class.java)
        val panelProps = listOf(
            "ro.vendor.display.panel_type",
            "vendor.display.panel_type",
            "ro.display.type",
            "persist.sys.display.type"
        )
        for (prop in panelProps) {
            val value = (getMethod.invoke(null, prop, "") as? String)?.lowercase().orEmpty()
            if (value.isNotEmpty()) {
                if (value.contains("lcd") || value.contains("ips") || value.contains("tft") || value.contains("ltps")) {
                    return false
                }
                if (value.contains("amoled") || value.contains("oled") || value.contains("poled") || value.contains("ltpo")) {
                    return true
                }
            }
        }
    } catch (_: Throwable) {
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        if (display != null) {
            @Suppress("DEPRECATION")
            val hasHdr = display.isHdr && (display.hdrCapabilities?.supportedHdrTypes?.isNotEmpty() == true)
            if (hasHdr) return true
        }
    }
    return false
}

val IsoVaultProShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

val ShapeCardExtraLarge = RoundedCornerShape(22.dp)
val ShapeCardStandard = RoundedCornerShape(18.dp)
val ShapeTileLarge = RoundedCornerShape(20.dp)
val ShapeThumbnailMedium = RoundedCornerShape(12.dp)
val ShapeFloatingBar = RoundedCornerShape(24.dp)
val ShapeBulkActionBar = RoundedCornerShape(20.dp)

/**
 * M3E Grouped list row corner helper:
 * Outer corner 18dp, inner corner 4dp, gap 2dp.
 */
fun groupedRowShape(isTop: Boolean, isBottom: Boolean): RoundedCornerShape {
    val topRadius = if (isTop) 18.dp else 4.dp
    val bottomRadius = if (isBottom) 18.dp else 4.dp
    return RoundedCornerShape(topRadius, topRadius, bottomRadius, bottomRadius)
}

@Composable
fun IsoVaultTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    amoledBlack: Boolean? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isAmoled = remember(context, amoledBlack) {
        amoledBlack ?: detectAmoledDisplay(context)
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme && isAmoled -> IsoVaultAmoledDarkScheme
        darkTheme -> IsoVaultDarkScheme
        else -> IsoVaultLightScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = IsoVaultProShapes,
        content = content
    )
}

val AppLightColorScheme = IsoVaultLightScheme
val AppAmoledDarkColorScheme = IsoVaultAmoledDarkScheme
val AppDarkColorScheme = IsoVaultDarkScheme
val AppShapes = IsoVaultProShapes

@Composable
fun AppTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) = IsoVaultTheme(darkTheme = darkTheme, dynamicColor = dynamicColor, content = content)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) = IsoVaultTheme(darkTheme = darkTheme, dynamicColor = dynamicColor, content = content)
