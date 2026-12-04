package com.surikaks.grenade.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

private const val SPADE = "\u2660"
private const val HEART = "\u2665"
private const val DIAMOND = "\u2666"
private const val CLUB = "\u2663"

private val SlideFeltLight = Color(0xFF2A8A4F)
private val SlideFeltDark = Color(0xFF0F4526)
private val SlideGold = Color(0xFFFFC107)
private val SlideInkBlack = Color(0xFF1B1B1F)
private val SlideInkRed = Color(0xFFC62828)
private val SlideCardBack = Color(0xFF1E3A8A)
private val SlideSafe = Color(0xFF81C784)
private val SlideCaught = Color(0xFFEF9A9A)

/** One slide: a picture drawn from cards, a title and a few sentences. */
private class Slide(val title: String, val body: String, val picture: @Composable () -> Unit)

private val Slides = listOf(
    Slide(
        title = "The goal",
        body = "Everyone starts each round with 5 cards. Aces count 1, number cards count their number, and J, Q and K count 10. " +
            "Keep your hand total low. Points add up from round to round, and if you go over 200 you are out. The last player standing wins.",
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardsRow(listOf("A" to SPADE, "2" to HEART, "3" to CLUB, "J" to DIAMOND, "K" to SPADE), width = 40.dp)
            PictureText("1 + 2 + 3 + 10 + 10 = 26")
        }
    },
    Slide(
        title = "Play cards",
        body = "Your turn starts by playing cards from your hand: a single card, a pair, three or four of a kind, or a run of 3 or more cards in the same suit. " +
            "Aces can be low or high, but a run cannot wrap around (K-A-2 is not allowed). Tap cards to raise them, then press Play.",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.Bottom) {
            Labeled("Pair") { CardsRow(listOf("7" to SPADE, "7" to HEART), width = 40.dp) }
            Labeled("Run of 3") { CardsRow(listOf("4" to HEART, "5" to HEART, "6" to HEART), width = 40.dp) }
        }
    },
    Slide(
        title = "Draw one card",
        body = "After playing, draw exactly one card. Take it from the face-down deck, or pick one of the cards the previous player just played. " +
            "You can never take from your own play. Everyone at the table sees where your card came from.",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Labeled("Deck") {
                Box(Modifier.size(52.dp, 72.dp)) {
                    SlideCardBack(40.dp, Modifier.offset(0.dp, 0.dp))
                    SlideCardBack(40.dp, Modifier.offset(4.dp, 4.dp))
                    SlideCardBack(40.dp, Modifier.offset(8.dp, 8.dp))
                }
            }
            PictureText("or")
            Labeled("Previous play") { CardsRow(listOf("9" to CLUB, "9" to DIAMOND), width = 40.dp) }
        }
    },
    Slide(
        title = "Declare",
        body = "If you think your hand is the lowest, press Declare. You cannot declare until your third turn of each round. " +
            "The room's setting decides whether you declare at the start of your turn or after you play and draw.",
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CardsRow(listOf("A" to SPADE, "2" to DIAMOND, "3" to CLUB, "2" to HEART, "A" to HEART), width = 38.dp)
            Surface(shape = RoundedCornerShape(20.dp), color = SlideGold) {
                Text(
                    "Declare 9",
                    color = SlideInkBlack,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
                )
            }
        }
    },
    Slide(
        title = "Safe or caught",
        body = "If every opponent has a higher total, your declaration works. If any opponent has the same total or lower, you are caught. " +
            "When it works, opponents score their hand totals, or nothing, depending on the room setting. " +
            "When you are caught, you score your own total plus the highest opponent total, and every opponent with a higher total than yours scores their own total too. " +
            "Opponents with the same total or lower score nothing.",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel("Safe \u2713", SlideSafe, listOf("You declare 9", "Others: 14 and 20", "Opponents score"))
            Panel("Caught \u2717", SlideCaught, listOf("You declare 9", "Others: 7 and 14", "You score 9 + 14", "The 14 scores 14", "The 7 scores 0"))
        }
    },
    Slide(
        title = "Scoring",
        body = "Scores add up round after round. If a round changes your score and it lands exactly on a positive multiple of 50 (50, 100, 150 or 200), it is cut in half. " +
            "A score that stays on a multiple of 50 because you added nothing is not halved again. It is halved again only when it changes and lands on another multiple of 50. " +
            "Go over 200 and you are eliminated.",
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip("50")
                PictureText("\u2192")
                Chip("25")
            }
            PictureText("Landing on a multiple of 50 halves it", size = 13)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip("201", Color(0xFFEF9A9A))
                PictureText("\u2192")
                PictureText("Out!")
            }
        }
    },
    Slide(
        title = "Next round",
        body = "The winner of a round starts the next one. If a declaration was caught, the opponent with the lowest hand wins the round; " +
            "ties go to the first player after the declarer. Keep playing until only one player is left.",
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("\uD83C\uDFC6", fontSize = 64.sp)
            PictureText("Last player standing wins")
        }
    },
)

/**
 * The how-to-play slides: a full-screen window you swipe left and right. The X in the title bar closes it.
 * On phones with a swipe-back gesture, a swipe from the screen edge is the system's back gesture, not a page swipe,
 * so the pager asks the system to leave its edges alone, and back goes to the previous slide instead of closing
 * (it closes only from the first slide). The stretch effect when you swipe past the first or last slide is turned off.
 * Held sideways, each slide puts the picture on the left and the text on the right, centered up and down, with
 * smaller text so the longest slide fits without scrolling.
 */
@Composable
fun HowToPlaySlides(onClose: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { Slides.size })
    val scope = rememberCoroutineScope()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        // Registered inside the dialog, so it is asked before the dialog's own close-on-back.
        BackHandler {
            if (pagerState.currentPage > 0) {
                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
            } else {
                onClose()
            }
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(
                        start = 20.dp,
                        end = 8.dp,
                        top = if (landscape) 2.dp else 8.dp,
                        bottom = if (landscape) 2.dp else 8.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("How to play", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("\u2715", fontSize = 22.sp) }
                }
                HorizontalDivider()
                // No overscroll effect: the pager and the slide text simply stop at the first and last slide.
                CompositionLocalProvider(LocalOverscrollFactory provides null) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.weight(1f).fillMaxWidth().systemGestureExclusion(),
                    ) { page ->
                        SlidePage(Slides[page], page + 1, Slides.size, landscape)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = if (landscape) 6.dp else 14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(Slides.size) { index ->
                        val active = index == pagerState.currentPage
                        Box(
                            Modifier.padding(horizontal = 4.dp).size(if (active) 10.dp else 8.dp).clip(CircleShape).background(
                                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SlidePage(slide: Slide, number: Int, total: Int, landscape: Boolean) {
    if (landscape) {
        val wide = LocalConfiguration.current.screenWidthDp >= 840
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(
                    Brush.radialGradient(listOf(SlideFeltLight, SlideFeltDark)),
                ),
                contentAlignment = Alignment.Center,
            ) { slide.picture() }
            // The text block sits in the middle of the right half, up and down. It scrolls only if it is taller
            // than the space.
            Box(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentAlignment = Alignment.CenterStart,
            ) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(slide.title, style = MaterialTheme.typography.titleLarge)
                        Text("$number / $total", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(slide.body, style = if (wide) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall)
                }
            }
        }
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(20.dp)).background(
                Brush.radialGradient(listOf(SlideFeltLight, SlideFeltDark)),
            ),
            contentAlignment = Alignment.Center,
        ) { slide.picture() }
        Text("$number / $total", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(slide.title, style = MaterialTheme.typography.headlineSmall)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(slide.body, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun PictureText(text: String, size: Int = 16) {
    Text(text, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
}

@Composable
private fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        content()
        Text(label, color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp)
    }
}

@Composable
private fun Chip(text: String, color: Color = Color.White) {
    Surface(shape = RoundedCornerShape(10.dp), color = color) {
        Text(
            text,
            color = SlideInkBlack,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun Panel(title: String, accent: Color, lines: List<String>) {
    Column(
        modifier = Modifier.width(130.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.28f))
            .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(12.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, color = accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        lines.forEach { Text(it, color = Color.White, fontSize = 12.sp) }
    }
}

@Composable
private fun CardsRow(cards: List<Pair<String, String>>, width: Dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        cards.forEach { (rank, suit) -> SlideCard(rank, suit, width) }
    }
}

@Composable
private fun SlideCard(rank: String, suit: String, width: Dp, modifier: Modifier = Modifier) {
    val ink = if (suit == HEART || suit == DIAMOND) SlideInkRed else SlideInkBlack
    Surface(
        modifier = modifier.size(width, width * 1.45f),
        shape = RoundedCornerShape(6.dp),
        color = Color(0xFFFAFAFA),
        border = BorderStroke(1.dp, Color(0xFF9E9E9E)),
        shadowElevation = 3.dp,
    ) {
        Box(Modifier.padding(3.dp)) {
            Text(rank, color = ink, fontSize = (width.value * 0.32f).sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopStart))
            Text(suit, color = ink, fontSize = (width.value * 0.5f).sp, modifier = Modifier.align(Alignment.Center))
        }
    }
}

@Composable
private fun SlideCardBack(width: Dp, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(width, width * 1.45f),
        shape = RoundedCornerShape(6.dp),
        color = SlideCardBack,
        border = BorderStroke(2.dp, Color.White),
        shadowElevation = 3.dp,
    ) {}
}
