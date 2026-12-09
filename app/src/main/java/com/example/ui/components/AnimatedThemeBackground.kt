package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalAnimatedBackgroundEnabled
import com.example.ui.theme.LocalAnimationsEnabled
import com.example.ui.theme.LocalAppPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AnimatedThemeBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalAppPalette.current
    val bgEnabled = LocalAnimatedBackgroundEnabled.current
    val animationsEnabled = LocalAnimationsEnabled.current

    val transition = rememberInfiniteTransition(label = "bg_orbs")
    val phaseA by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phaseA"
    )
    val phaseB by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 19000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phaseB"
    )

    val effA = if (bgEnabled && animationsEnabled) phaseA else 0.7f
    val effB = if (bgEnabled && animationsEnabled) phaseB else 1.9f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        if (bgEnabled) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val minDim = minOf(w, h)

                val orb1Center = Offset(
                    x = w * (0.82f + 0.08f * cos(effA)),
                    y = h * (0.12f + 0.05f * sin(effA))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.orbOne.copy(alpha = 0.85f), Color.Transparent),
                        center = orb1Center,
                        radius = minDim * 0.68f
                    ),
                    radius = minDim * 0.68f,
                    center = orb1Center
                )

                val orb2Center = Offset(
                    x = w * (0.14f + 0.07f * sin(effB)),
                    y = h * (0.38f + 0.06f * cos(effB))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.orbTwo.copy(alpha = 0.78f), Color.Transparent),
                        center = orb2Center,
                        radius = minDim * 0.62f
                    ),
                    radius = minDim * 0.62f,
                    center = orb2Center
                )

                val orb3Center = Offset(
                    x = w * (0.72f + 0.09f * sin(effA + 1.1f)),
                    y = h * (0.84f + 0.06f * cos(effB + 0.8f))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.orbThree.copy(alpha = 0.72f), Color.Transparent),
                        center = orb3Center,
                        radius = minDim * 0.65f
                    ),
                    radius = minDim * 0.65f,
                    center = orb3Center
                )

                // Soft decorative rings & floating dots for upbeat stationery feel
                val ringCenter = Offset(
                    x = w * (0.16f + 0.02f * cos(effA)),
                    y = h * (0.14f + 0.02f * sin(effB))
                )
                drawCircle(
                    color = palette.primary.copy(alpha = 0.08f),
                    radius = 26.dp.toPx(),
                    center = ringCenter,
                    style = Stroke(width = 1.6.dp.toPx())
                )
                drawCircle(
                    color = palette.secondary.copy(alpha = 0.16f),
                    radius = 5.dp.toPx(),
                    center = Offset(
                        x = w * (0.86f + 0.025f * sin(effB)),
                        y = h * (0.56f + 0.025f * cos(effA))
                    )
                )
                drawCircle(
                    color = palette.tertiary.copy(alpha = 0.15f),
                    radius = 4.dp.toPx(),
                    center = Offset(
                        x = w * (0.28f + 0.02f * cos(effB)),
                        y = h * (0.76f + 0.02f * sin(effA))
                    )
                )
            }
        }
        content()
    }
}
