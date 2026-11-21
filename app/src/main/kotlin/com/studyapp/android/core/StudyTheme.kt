package com.studyapp.android.core

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.activity.compose.LocalActivity
import androidx.core.view.WindowCompat
import androidx.compose.ui.graphics.Color
import com.studyapp.engine.ThemeMode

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
@Composable fun StudyTheme(mode: ThemeMode, content: @Composable () -> Unit) {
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
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Typography(), content = content)
}
