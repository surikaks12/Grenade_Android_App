package com.surikaks.grenade.feature

import com.surikaks.grenade.domain.Card
import com.surikaks.grenade.domain.Game
import com.surikaks.grenade.domain.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameContractTest {
    private val ace = Card("♠1", "♠", 1)

    private fun game(
        turn: String = "me",
        stage: String = Game.STAGE_DISCARD,
        round: Int = 1,
        hand: List<Card> = listOf(ace),
    ) = Game(
        code = "ABC123", hostId = "me", myId = "me", phase = Game.PHASE_PLAY, stage = stage, round = round,
        turnId = turn, message = "", settings = Settings(), deckCount = 30, available = emptyList(),
        pending = emptyList(), hand = hand, players = emptyList(), result = null, winnerId = "",
    )

    @Test
    fun selectionSurvivesUnrelatedUpdate() {
        val updated = reduceSnapshot(UiState(game = game(), selectedCardIds = setOf(ace.id)), game().copy(message = "hi"))
        assertEquals(setOf(ace.id), updated.selectedCardIds)
    }

    @Test
    fun selectionClearsWhenStageTurnOrRoundChanges() {
        val before = UiState(game = game(), selectedCardIds = setOf(ace.id))
        assertTrue(reduceSnapshot(before, game(stage = Game.STAGE_DRAW)).selectedCardIds.isEmpty())
        assertTrue(reduceSnapshot(before, game(turn = "other")).selectedCardIds.isEmpty())
        assertTrue(reduceSnapshot(before, game(round = 2)).selectedCardIds.isEmpty())
    }

    @Test
    fun selectionDropsCardsNoLongerInHand() {
        val before = UiState(game = game(), selectedCardIds = setOf(ace.id))
        assertTrue(reduceSnapshot(before, game(hand = emptyList())).selectedCardIds.isEmpty())
    }

    @Test
    fun handTotalScoresAcesAsOneAndFaceCardsAsTen() {
        val hand = listOf(ace, Card("♥13", "♥", 13), Card("♣12", "♣", 12))
        assertEquals(21, game(hand = hand).handTotal)
    }

    @Test
    fun declareAvailabilityFollowsStageAndTurn() {
        assertTrue(game().canDeclare)
        assertFalse(game(stage = Game.STAGE_DRAW).canDeclare)
        assertFalse(game(turn = "other").canDeclare)
        val after = game(stage = Game.STAGE_DECLARE).copy(settings = Settings(declareTiming = Settings.DECLARE_AFTER))
        assertTrue(after.canDeclare)
    }

    @Test
    fun serverOriginMustBeBareHttpOrigin() {
        assertEquals("https://example.com", normalizeServerOrigin(" https://example.com/ "))
        assertEquals("http://10.0.2.2:3000", normalizeServerOrigin("http://10.0.2.2:3000"))
        assertNull(normalizeServerOrigin("example.com"))
        assertNull(normalizeServerOrigin("https://example.com/room?x=1"))
        assertNull(normalizeServerOrigin("ftp://example.com"))
    }
}
