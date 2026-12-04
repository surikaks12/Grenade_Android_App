package com.surikaks.grenade.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private val SplashBackground = Color(0xFF0B2A1E)
private val TitleColor = Color(0xFFF5F5F5)
private val CardFace = Color(0xFFFAFAFA)
private val CardInkBlack = Color(0xFF1B1B1F)
private val CardInkRed = Color(0xFFC62828)
private val CardEdge = Color(0xFF9E9E9E)
private val FuseBurnt = Color(0xFF3A3A3A)
private val FuseRope = Color(0xFFC9A66B)
private val SparkCore = Color(0xFFFFF176)
private val SparkGlow = Color(0xFFFF9800)
private val FireEdge = Color(0xFFD84315)

private const val FAN_STEP_DEGREES = 14f
private const val FAN_PIVOT_Y = 1.6f

// Timing in milliseconds. About 4 seconds in total. The splash is removed the moment the reveal ends.
private const val FAN_MILLIS = 1400
private const val FUSE_MILLIS = 1800
private const val BOOM_MILLIS = 450
private const val REVEAL_MILLIS = 350

private const val DEBRIS_COUNT = 30

private data class FanCard(val rank: String, val suit: String) {
    val isRed: Boolean get() = suit == "♥" || suit == "♦"
}

private val FanCards = listOf(
    FanCard("A", "♠"),
    FanCard("K", "♥"),
    FanCard("Q", "♦"),
    FanCard("J", "♣"),
    FanCard("10", "♠"),
)

/**
 * Launch splash: five cards fan out, the title appears under them and a fuse burns down beneath it. The fuse
 * shakes the title, then it explodes: a fireball and shockwave grow over the whole screen while the cards and title
 * blow up and fade, debris flies outward, and the fireball and the splash background fade away to reveal the main
 * screen underneath. [onFinished] is called when the reveal ends, so nothing of the splash is left to see, or when
 * the user taps to skip.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val fan = remember { Animatable(0f) }
    val fuse = remember { Animatable(0f) }
    val boom = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        fan.animateTo(1f, tween(durationMillis = FAN_MILLIS, easing = FastOutSlowInEasing))
        fuse.animateTo(1f, tween(durationMillis = FUSE_MILLIS, easing = LinearEasing))
        boom.animateTo(1f, tween(durationMillis = BOOM_MILLIS, easing = LinearEasing))
        reveal.animateTo(1f, tween(durationMillis = REVEAL_MILLIS, easing = LinearEasing))
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SplashBackground.copy(alpha = 1f - reveal.value))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinished,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.graphicsLayer {
                val blast = boom.value
                // The last part of the fuse makes everything tremble; at the blast it swells and fades away.
                translationX = if (blast == 0f && fuse.value > 0.8f) sin(fuse.value * 500f) * 5f else 0f
                val swell = 1f + 0.7f * blast
                scaleX = swell
                scaleY = swell
                alpha = (1f - blast * 1.6f).coerceAtLeast(0f)
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            CardFan(progress = fan.value)
            Text(
                text = "GRENADE",
                color = TitleColor,
                fontSize = 40.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 6.sp,
                modifier = Modifier.alpha(fan.value),
            )
            Fuse(progress = fuse)
        }
        Explosion(boom = boom.value, reveal = reveal.value)
    }
}

/**
 * The blast: a fireball that grows until it covers the screen, a shockwave ring and flying sparks. [boom] goes
 * from 0 to 1 during the blast; [reveal] goes from 0 to 1 afterwards while everything fades out.
 */
@Composable
private fun Explosion(boom: Float, reveal: Float) {
    if (boom <= 0f) return
    Canvas(Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val reach = sqrt(size.width * size.width + size.height * size.height) / 2f
        val spread = 1f - (1f - boom) * (1f - boom)
        val visible = (1f - reveal).coerceIn(0f, 1f)

        val fireRadius = reach * 1.25f * spread
        if (fireRadius > 1f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, SparkCore, SparkGlow, FireEdge),
                    center = center,
                    radius = fireRadius * 1.4f,
                ),
                radius = fireRadius,
                center = center,
                alpha = visible,
            )
        }
        drawCircle(
            color = Color.White,
            radius = reach * 1.3f * spread,
            center = center,
            alpha = (1f - boom) * visible,
            style = Stroke(width = (12.dp.toPx() * (1f - boom)).coerceAtLeast(1f)),
        )
        repeat(DEBRIS_COUNT) { index ->
            val angle = (index * 2.0 * PI / DEBRIS_COUNT + (index % 3) * 0.15).toFloat()
            val speed = 0.45f + 0.55f * (((index * 7) % 10) / 10f)
            val distance = reach * 1.1f * spread * speed
            val position = Offset(center.x + cos(angle) * distance, center.y + sin(angle) * distance)
            val radius = (2 + (index % 4) * 2).dp.toPx() * (1f - 0.6f * boom)
            drawCircle(
                color = if (index % 2 == 0) SparkCore else SparkGlow,
                radius = radius,
                center = position,
                alpha = visible,
            )
        }
    }
}

/** Five cards that start stacked and spread into a hand-held fan as [progress] goes from 0 to 1. */
@Composable
private fun CardFan(progress: Float) {
    Box(Modifier.size(width = 260.dp, height = 190.dp), contentAlignment = Alignment.Center) {
        FanCards.forEachIndexed { index, card ->
            val angle = (index - FanCards.size / 2) * FAN_STEP_DEGREES * progress
            Box(
                Modifier.graphicsLayer {
                    rotationZ = angle
                    transformOrigin = TransformOrigin(0.5f, FAN_PIVOT_Y)
                    val scale = 0.7f + 0.3f * progress
                    scaleX = scale
                    scaleY = scale
                    alpha = 0.3f + 0.7f * progress
                },
            ) {
                FanCardFace(card)
            }
        }
    }
}

@Composable
private fun FanCardFace(card: FanCard) {
    val ink = if (card.isRed) CardInkRed else CardInkBlack
    Surface(
        modifier = Modifier.size(width = 80.dp, height = 116.dp),
        shape = RoundedCornerShape(10.dp),
        color = CardFace,
        border = BorderStroke(1.dp, CardEdge),
        shadowElevation = 4.dp,
    ) {
        Box(Modifier.fillMaxSize().padding(6.dp)) {
            Column(Modifier.align(Alignment.TopStart), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(card.rank, color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(card.suit, color = ink, fontSize = 16.sp)
            }
            Text(card.suit, color = ink, fontSize = 38.sp, modifier = Modifier.align(Alignment.Center))
        }
    }
}

/** A fuse that burns from left to right with a flickering spark at the burning end. */
@Composable
private fun Fuse(progress: Animatable<Float, *>) {
    Canvas(Modifier.width(200.dp).height(24.dp)) {
        val y = size.height / 2
        val x = size.width * progress.value
        val stroke = 4.dp.toPx()
        drawLine(FuseBurnt, Offset(0f, y), Offset(x, y), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(FuseRope, Offset(x, y), Offset(size.width, y), strokeWidth = stroke, cap = StrokeCap.Round)
        if (progress.value > 0f && progress.value < 1f) {
            val flicker = 1f + 0.3f * sin(progress.value * 80f)
            drawCircle(SparkGlow.copy(alpha = 0.6f), radius = 9.dp.toPx() * flicker, center = Offset(x, y))
            drawCircle(SparkCore, radius = 4.dp.toPx() * flicker, center = Offset(x, y))
        }
    }
}
