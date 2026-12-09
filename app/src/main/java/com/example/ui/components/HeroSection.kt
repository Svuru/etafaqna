package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.LocalAnimationsEnabled
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.TajawalFontFamily

@Composable
fun HeroSection(
    onNewAgreementClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 18.dp)
    ) {
        val showSideArt = maxWidth >= 560.dp
        if (showSideArt) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                HeroCopy(
                    onNewAgreementClick = onNewAgreementClick,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(20.dp))
                HeroArt(modifier = Modifier.size(width = 270.dp, height = 210.dp))
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                HeroCopy(onNewAgreementClick = onNewAgreementClick)
            }
        }
    }
}

@Composable
private fun HeroCopy(
    onNewAgreementClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAppPalette.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val infinite = rememberInfiniteTransition(label = "hero_eyebrow_spark")
    val sparkScale by infinite.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sparkScale"
    )

    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = palette.primary,
                modifier = Modifier
                    .size(17.dp)
                    .scale(if (animationsEnabled) sparkScale else 1f)
            )
            Text(
                text = stringResource(R.string.hero_eyebrow),
                color = palette.primary,
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = buildAnnotatedString {
                append(stringResource(R.string.hero_title_line_1))
                append("\n")
                append(stringResource(R.string.hero_title_line_2_prefix))
                withStyle(SpanStyle(color = palette.primary)) {
                    append(stringResource(R.string.hero_title_line_2_accent))
                }
            },
            fontFamily = TajawalFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 36.sp,
            lineHeight = 44.sp,
            color = InkPrimary
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.hero_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = InkMuted,
            lineHeight = 22.sp
        )

        Spacer(modifier = Modifier.height(18.dp))

        Button(
            onClick = onNewAgreementClick,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.primary,
                contentColor = Color.White
            ),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 13.dp),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("new_agreement_cta")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.hero_cta),
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
    }
}

@Composable
private fun HeroArt(modifier: Modifier = Modifier) {
    val palette = LocalAppPalette.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val transition = rememberInfiniteTransition(label = "hero_art")

    val floatBackY by transition.animateFloat(
        initialValue = 5f,
        targetValue = 11f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatBackY"
    )
    val floatFrontY by transition.animateFloat(
        initialValue = -7f,
        targetValue = -1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatFrontY"
    )
    val sparklePulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sparklePulse"
    )

    val effectiveBackY = if (animationsEnabled) floatBackY else 8f
    val effectiveFrontY = if (animationsEnabled) floatFrontY else -4f
    val effectiveSparkle = if (animationsEnabled) sparklePulse else 1f

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val orbitStroke = Stroke(width = 1.5.dp.toPx())
            val orbitColor = palette.primary.copy(alpha = 0.22f)
            rotate(degrees = -25f) {
                drawOval(
                    color = orbitColor,
                    topLeft = Offset(size.width * 0.05f, size.height * 0.14f),
                    size = Size(size.width * 0.90f, size.height * 0.72f),
                    style = orbitStroke
                )
            }
            rotate(degrees = 25f) {
                drawOval(
                    color = palette.secondary.copy(alpha = 0.24f),
                    topLeft = Offset(size.width * 0.16f, size.height * 0.22f),
                    size = Size(size.width * 0.68f, size.height * 0.56f),
                    style = orbitStroke
                )
            }
        }

        // Back tilted card
        Surface(
            modifier = Modifier
                .size(width = 148.dp, height = 94.dp)
                .offset(x = (-22).dp, y = effectiveBackY.dp)
                .rotate(-12f)
                .shadow(10.dp, RoundedCornerShape(18.dp), ambientColor = palette.primary.copy(alpha = 0.16f)),
            shape = RoundedCornerShape(18.dp),
            color = palette.surface
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = palette.primaryDot,
                    modifier = Modifier.size(20.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.8f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.softSurface)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.softSurface)
                )
            }
        }

        // Front tilted card
        Surface(
            modifier = Modifier
                .size(width = 164.dp, height = 118.dp)
                .offset(x = 14.dp, y = effectiveFrontY.dp)
                .rotate(7f)
                .shadow(14.dp, RoundedCornerShape(18.dp), ambientColor = palette.primary.copy(alpha = 0.20f)),
            shape = RoundedCornerShape(18.dp),
            color = palette.surface
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.primaryTint),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = palette.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.softSurface)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.72f)
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.softSurface)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.45f)
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(palette.softSurface)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .clip(RoundedCornerShape(20.dp))
                        .background(palette.secondaryTint)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = stringResource(R.string.hero_art_badge),
                        color = palette.secondaryFg,
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // Accent sparkles
        Text(
            text = "✳",
            color = palette.secondary,
            fontSize = 20.sp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 18.dp, y = 16.dp)
                .scale(effectiveSparkle)
        )
        Text(
            text = "✦",
            color = palette.tertiary,
            fontSize = 18.sp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-14).dp, y = (-20).dp)
                .scale(effectiveSparkle)
        )
    }
}
