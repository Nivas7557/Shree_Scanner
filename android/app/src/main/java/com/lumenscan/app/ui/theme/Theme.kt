package com.lumenscan.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LumenSky = Color(0xFF38BDF8)
val LumenSkyDeep = Color(0xFF0284C7)
val LumenCyan = Color(0xFF22D3EE)
val LumenRose = Color(0xFFF43F5E)
val LumenEmerald = Color(0xFF10B981)
val LumenAmber = Color(0xFFF59E0B)

private val DarkColors = darkColorScheme(
    primary = LumenSky,
    onPrimary = Color(0xFF04101B),
    secondary = LumenCyan,
    background = Color(0xFF070A10),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0F1624),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF172033),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0x26FFFFFF),
    error = LumenRose
)

private val LightColors = lightColorScheme(
    primary = LumenSkyDeep,
    onPrimary = Color.White,
    secondary = LumenSky,
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = LumenRose
)

@Composable
fun LumenScanTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}

@Composable
fun GlossPanel(
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val brush = if (darkTheme) {
        Brush.linearGradient(
            colors = listOf(Color(0xDC181F2E), Color(0xEB0D111B))
        )
    } else {
        Brush.linearGradient(
            colors = listOf(Color(0xEBFFFFFF), Color(0xDCF1F5F9))
        )
    }
    val border = if (darkTheme) Color(0x1EFFFFFF) else Color(0xCCCBD5E1)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, border)
    ) {
        Box(modifier = Modifier.background(brush), content = content)
    }
}
