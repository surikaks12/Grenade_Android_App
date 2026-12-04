'use strict';
/**
 * Pure rules engine for Grenade. It never touches Firebase, so it can be unit-tested
 * with plain Node. Every function mutates the room object it is given.
 * Ported from the original game rules: server-authoritative, hidden hands.
 */
const crypto = require('node:crypto');

const SUITS = ['♠', '♥', '♦', '♣'];
const HAND_SIZE = 5;
const MAX_CARD_VALUE = 10;
const ACE_HIGH_RANK = 14;
const MIN_RUN_LENGTH = 3;
const MIN_DECLARE_TURN = 3;
const HALVING_STEP = 50;
const ELIMINATION_SCORE = 200;

/** Error whose message is safe to show to players. */
class GameError extends Error {}

/** Point value of one card: ace 1, number cards face value, J/Q/K 10. */
const value = (card) => Math.min(card.rank, MAX_CARD_VALUE);

/** Point total of a player's hand. */
const total = (player) => player.hand.reduce((sum, card) => sum + value(card), 0);

/** Fisher-Yates shuffle in place using a cryptographically secure random source. */
function shuffle(cards) {
  for (let i = cards.length - 1; i > 0; i--) {
    const j = crypto.randomInt(i + 1);
    [cards[i], cards[j]] = [cards[j], cards[i]];
  }
  return cards;
}

/** A fresh shuffled 52-card deck (no jokers). */
function deck() {
  const cards = [];
  for (const suit of SUITS) {
    for (let rank = 1; rank <= 13; rank++) cards.push({ id: `${suit}${rank}`, suit, rank });
  }
  return shuffle(cards);
}

const isConsecutive = (ranks) => {
  const sorted = [...ranks].sort((a, b) => a - b);
  return sorted.every((rank, i) => i === 0 || rank === sorted[i - 1] + 1);
};

/**
 * Is this selection a legal play? A single card, a pair/trips/quads, or a same-suit run of at
 * least three. Aces are low or high; there is no wraparound (K-A-2 is invalid).
 */
function valid(cards) {
  if (cards.length === 0) return false;
  if (cards.length === 1) return true;
  if (cards.length <= 4 && cards.every((c) => c.rank === cards[0].rank)) return true;
  if (cards.length < MIN_RUN_LENGTH) return false;
  if (!cards.every((c) => c.suit === cards[0].suit)) return false;
  const low = cards.map((c) => c.rank);
  const high = cards.map((c) => (c.rank === 1 ? ACE_HIGH_RANK : c.rank));
  return isConsecutive(low) || isConsecutive(high);
}

/**
 * Start a new round for all surviving players, or finish the game if one or none remain.
 * The winner of the previous round (room.roundWinner) goes first; before any round has
 * been played the first surviving player starts. The previous round's result is cleared,
 * since it is no longer shown and would otherwise be downloaded with the room on every move.
 */
function round(room) {
  const active = room.players.filter((p) => !p.out);
  if (active.length < 2) {
    room.phase = 'finished';
    room.winner = active[0]?.id || '';
    return;
  }
  room.round += 1;
  room.deck = deck();
  room.discard = [];
  room.pending = [];
  room.lastDraw = null;
  room.result = null;
  for (const p of room.players) {
    p.hand = p.out ? [] : room.deck.splice(0, HAND_SIZE);
    p.turnsStarted = 0;
  }
  const first = room.deck.pop();
  room.discard.push(first);
  room.available = [first];
  const previousWinner = active.find((p) => p.id === room.roundWinner);
  const starter = previousWinner || active[(room.round - 1) % active.length];
  room.turn = starter.id;
  starter.turnsStarted = 1;
  room.phase = 'play';
  room.stage = 'discard';
  room.message = `Round ${room.round} started.`;
}

/** Draw from the deck, recycling older discards if it is empty. */
function drawDeck(room) {
  if (room.deck.length === 0) {
    const reserved = new Set(room.available.map((c) => c.id));
    const recycled = room.discard.filter((c) => !reserved.has(c.id));
    room.discard = room.discard.filter((c) => reserved.has(c.id));
    room.deck = shuffle(recycled);
  }
  if (room.deck.length === 0) throw new GameError('No deck cards remain. Pick a card from the previous play.');
  return room.deck.pop();
}

/** Move to the next surviving player and start their discard step. */
function next(room) {
  const active = room.players.filter((p) => !p.out);
  const index = active.findIndex((p) => p.id === room.turn);
  const nextPlayer = active[(index + 1) % active.length];
  room.turn = nextPlayer.id;
  room.stage = 'discard';
  nextPlayer.turnsStarted = (nextPlayer.turnsStarted || 0) + 1;
}

/** Play a legal group of cards. They stay pending until the player has drawn. */
function play(room, player, ids) {
  if (room.phase !== 'play' || room.turn !== player.id || room.stage !== 'discard') {
    throw new GameError('It is not your discard step.');
  }
  if (!Array.isArray(ids) || new Set(ids).size !== ids.length) throw new GameError('Invalid selection.');
  const cards = ids.map((id) => player.hand.find((c) => c.id === id));
  if (cards.some((c) => !c) || !valid(cards)) {
    throw new GameError('Play a single card, pair, trips, four of a kind, or a same-suit run of at least three cards.');
  }
  player.hand = player.hand.filter((c) => !ids.includes(c.id));
  room.pending = cards;
  room.stage = 'draw';
  room.message = `${player.name} played ${cards.length} card(s).`;
}

/**
 * Draw exactly one card from the deck or from the previous player's play.
 * The draw is recorded in room.lastDraw so every player can animate where the card came from.
 * A card taken from the previous play was already public, so it is included; a deck card is not.
 */
function draw(room, player, source, id) {
  if (room.phase !== 'play' || room.turn !== player.id || room.stage !== 'draw') {
    throw new GameError('Discard before drawing.');
  }
  let card;
  if (source === 'deck') {
    card = drawDeck(room);
  } else if (source === 'previous') {
    card = room.available.find((c) => c.id === id);
    if (!card) throw new GameError('Choose a card from the previous play.');
    room.discard = room.discard.filter((c) => c.id !== id);
  } else {
    throw new GameError('Invalid draw source.');
  }
  player.hand.push(card);
  room.drawSeq = (room.drawSeq || 0) + 1;
  room.lastDraw = { by: player.id, source, card: source === 'previous' ? card : null, seq: room.drawSeq };
  room.discard.push(...room.pending);
  room.available = [...room.pending];
  room.pending = [];
  if (room.settings.declareTiming === 'after') room.stage = 'declare';
  else next(room);
}

/**
 * Who wins a round. A successful declarer wins. If the declaration was caught, the opponent
 * with the lowest hand total wins; ties go to whoever sits first after the declarer.
 */
function roundWinner(active, declarer, caught) {
  if (!caught) return declarer;
  const index = active.indexOf(declarer);
  const afterDeclarer = [...active.slice(index + 1), ...active.slice(0, index)];
  return afterDeclarer.reduce((best, p) => (total(p) < total(best) ? p : best));
}

/**
 * End the round with a declaration. Caught if any opponent has an equal or lower total.
 * When caught, the declarer adds their total plus the highest opposing total, and every
 * opponent with a higher total than the declarer adds their own total; opponents with an
 * equal or lower total add nothing. When the declaration succeeds, opponents add their
 * totals if the room option scoreOthers is on. A player whose score changed this round and
 * now sits on a positive exact multiple of 50 is halved once. A score that did not change
 * (for example one already halved to 50 that adds nothing) is not halved again. Then scores
 * above 200 are eliminated.
 */
function declare(room, player) {
  const requiredStage = room.settings.declareTiming === 'after' ? 'declare' : 'discard';
  if (room.phase !== 'play' || room.turn !== player.id || room.stage !== requiredStage) {
    throw new GameError('You cannot declare at this point in your turn.');
  }
  if ((player.turnsStarted || 0) < MIN_DECLARE_TURN) {
    throw new GameError('You cannot declare until your third turn of this round.');
  }
  const active = room.players.filter((p) => !p.out);
  const others = active.filter((p) => p.id !== player.id);
  const declared = total(player);
  const caught = others.some((p) => total(p) <= declared);
  const winner = roundWinner(active, player, caught);
  const before = Object.fromEntries(active.map((p) => [p.id, p.score]));

  if (caught) {
    player.score += declared + Math.max(...others.map(total));
    others.forEach((p) => {
      if (total(p) > declared) p.score += total(p);
    });
  } else if (room.settings.scoreOthers) {
    others.forEach((p) => { p.score += total(p); });
  }

  room.result = {
    declarer: player.name,
    total: declared,
    caught,
    hands: active.map((p) => ({ id: p.id, name: p.name, total: total(p), hand: [...p.hand] })),
  };

  for (const p of active) {
    const beforeHalving = p.score;
    const changed = beforeHalving !== before[p.id];
    const halved = changed && beforeHalving > 0 && beforeHalving % HALVING_STEP === 0;
    if (halved) p.score /= 2;
    p.out = p.score > ELIMINATION_SCORE;
    const entry = room.result.hands.find((h) => h.id === p.id);
    entry.scoring = { before: before[p.id], added: beforeHalving - before[p.id], halved, after: p.score, out: p.out };
  }

  room.roundWinner = winner.id;
  room.phase = 'results';
  const survivors = room.players.filter((p) => !p.out);
  const startsNext = survivors.length > 1 ? ' and starts the next round' : '';
  room.message = caught
    ? `${player.name} was caught! ${winner.name} wins the round${startsNext}.`
    : `${player.name} wins the round${startsNext}.`;
  if (survivors.length <= 1) {
    room.phase = 'finished';
    room.winner = survivors[0]?.id || '';
  }
}

module.exports = { GameError, value, total, deck, valid, round, play, draw, declare, next };
