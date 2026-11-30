package com.studyapp.android.core

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.activity.compose.LocalActivity
import androidx.core.view.WindowCompat
import androidx.compose.ui.graphics.Color
import com.studyapp.engine.ThemeMode
import com.studyapp.engine.ColorPalette
import com.studyapp.engine.StudyAccent
import androidx.compose.ui.graphics.toArgb

private val Light = lightColorScheme(
    primary = Color(0xFF24594B), onPrimary = Color.White,
    primaryContainer = Color(0xFFD4EADF), onPrimaryContainer = Color(0xFF123B30),
    secondary = Color(0xFF655B3E), secondaryContainer = Color(0xFFF0E5C9),
    background = Color(0xFFF8F9F4), surface = Color(0xFFF8F9F4),
    surfaceContainer = Color(0xFFEBEFE7), surfaceContainerLow = Color(0xFFF1F4ED),
    outline = Color(0xFF727B73),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFA0D2BA), onPrimary = Color(0xFF07382A),
    primaryContainer = Color(0xFF245241), onPrimaryContainer = Color(0xFFD3EFDF),
    secondary = Color(0xFFD2C6A6), secondaryContainer = Color(0xFF4D452E),
    background = Color(0xFF111713), surface = Color(0xFF111713),
    surfaceContainer = Color(0xFF202923), surfaceContainerLow = Color(0xFF18201B),
)
private val SkyLight = lightColorScheme(
    primary = Color(0xFF1A5DB7), onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E7FF), onPrimaryContainer = Color(0xFF0B2C56),
    secondary = Color(0xFF45627E), onSecondary = Color.White,
    secondaryContainer = Color(0xFFDFEAF7), onSecondaryContainer = Color(0xFF1B344E),
    background = Color.White, surface = Color.White, onBackground = Color(0xFF1A1C20), onSurface = Color(0xFF1A1C20),
    onSurfaceVariant = Color(0xFF454B55), surfaceContainer = Color(0xFFEDF3FA), surfaceContainerLow = Color(0xFFF5F8FC),
    outline = Color(0xFF737984),
)
private val SkyDark = darkColorScheme(
    primary = Color(0xFFA7C8FF), onPrimary = Color(0xFF003064),
    primaryContainer = Color(0xFF164681), onPrimaryContainer = Color(0xFFD8E7FF),
    secondary = Color(0xFFBCCBE0), secondaryContainer = Color(0xFF34465E),
    background = Color(0xFF10141B), surface = Color(0xFF10141B), onBackground = Color(0xFFE2E6EE), onSurface = Color(0xFFE2E6EE),
    surfaceContainer = Color(0xFF1D2530), surfaceContainerLow = Color(0xFF171E27),
)
@Composable fun StudyTheme(mode: ThemeMode, palette: ColorPalette = ColorPalette.SKY, amoled:Boolean=false, customAccent:String?=null, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.DARK -> true; ThemeMode.LIGHT -> false }
    val activity = LocalActivity.current
    SideEffect {
        activity?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    var colors = if (palette == ColorPalette.SKY) { if (dark) SkyDark else SkyLight } else { if (dark) Dark else Light }
    if(dark && amoled)colors=colors.copy(background=Color.Black,surface=Color.Black,surfaceContainerLowest=Color.Black,surfaceContainerLow=Color(0xFF0B0B0B),surfaceContainer=Color(0xFF151515),surfaceContainerHigh=Color(0xFF202020),surfaceContainerHighest=Color(0xFF292929))
    customAccent?.let {raw->runCatching {StudyAccent.parse(raw)}.getOrNull()?.let {rgb->
        val primary=StudyAccent.onSurface(rgb,colors.surface.toArgb() and 0xffffff)
        colors=colors.copy(primary=Color(0xff000000.toInt() or primary),onPrimary=Color(0xff000000.toInt() or StudyAccent.onColor(primary)))
    }}
    MaterialTheme(colorScheme = colors, typography = Typography(), content = content)
}
