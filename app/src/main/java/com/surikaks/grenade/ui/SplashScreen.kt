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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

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

private const val FAN_STEP_DEGREES = 14f
private const val FAN_PIVOT_Y = 1.6f

// Timing in milliseconds. Total is about 4 seconds including the 300 ms fade-out set in MainActivity.
private const val FAN_MILLIS = 1400
private const val FUSE_MILLIS = 1800
private const val FLASH_IN_MILLIS = 150
private const val FLASH_OUT_MILLIS = 350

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
 * Launch splash: five cards fan out, the title appears under them, a fuse burns down beneath the title,
 * and a flash ends it. Tap anywhere to skip. [onFinished] is called when the animation ends or is skipped.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val fan = remember { Animatable(0f) }
    val fuse = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        fan.animateTo(1f, tween(durationMillis = FAN_MILLIS, easing = FastOutSlowInEasing))
        fuse.animateTo(1f, tween(durationMillis = FUSE_MILLIS, easing = LinearEasing))
        flash.animateTo(1f, tween(durationMillis = FLASH_IN_MILLIS))
        flash.animateTo(0f, tween(durationMillis = FLASH_OUT_MILLIS))
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SplashBackground)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinished,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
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
        Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = flash.value * 0.85f)))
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
