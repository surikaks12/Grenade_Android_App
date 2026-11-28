'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const game = require('../game');

const card = (suit, rank) => ({ id: `${suit}${rank}`, suit, rank });
const S = '♠', H = '♥', D = '♦', C = '♣';

/** A room in the play phase where player [turnIndex] is about to act and may declare. */
function table(hands, turnIndex = 0) {
  const players = hands.map((hand, i) => ({
    id: `u${i}`, name: `P${i}`, score: 0, out: false, hand, turnsStarted: 3,
  }));
  return {
    code: 'ABC123', players, phase: 'play', round: 1, host: 'u0', turn: `u${turnIndex}`, stage: 'discard',
    settings: { scoreOthers: true, declareTiming: 'before' }, deck: [], discard: [], available: [], pending: [],
  };
}

test('a successful declarer starts the next round', () => {
  const r = table([[card(S, 1)], [card(D, 9)], [card(H, 4)]]);
  game.declare(r, r.players[0]);
  assert.match(r.message, /P0 wins the round and starts the next round/);
  game.round(r);
  assert.equal(r.turn, 'u0');
  assert.equal(r.players[0].turnsStarted, 1);
  assert.equal(r.players[1].turnsStarted, 0);
  assert.equal(r.players[2].turnsStarted, 0);
});

test('when caught, the opponent with the lowest hand starts the next round', () => {
  const r = table([[card(S, 6)], [card(D, 4)], [card(H, 9)]]);
  game.declare(r, r.players[0]);
  assert.equal(r.result.caught, true);
  assert.match(r.message, /P0 was caught! P1 wins the round and starts the next round/);
  game.round(r);
  assert.equal(r.turn, 'u1');
});

test('ties go to the first player after the declarer, wrapping around the table', () => {
  const r = table([[card(H, 4)], [card(D, 6)], [card(C, 4)]], 1);
  game.declare(r, r.players[1]);
  game.round(r);
  assert.equal(r.turn, 'u2');
});

test('the first round starts with the first player', () => {
  const r = table([[], []]);
  r.phase = 'lobby'; r.round = 0;
  game.round(r);
  assert.equal(r.turn, 'u0');
});

test('without a previous winner the start rotates', () => {
  const r = table([[], []]);
  r.round = 1;
  game.round(r);
  assert.equal(r.turn, 'u1');
});

test('an eliminated previous winner is skipped', () => {
  const r = table([[], [], []]);
  r.roundWinner = 'u1';
  r.players[1].out = true;
  game.round(r);
  assert.notEqual(r.turn, 'u1');
});

test('the final round message does not promise another round', () => {
  const r = table([[card(S, 1)], [card(D, 9)]]);
  r.players[1].score = 192;
  game.declare(r, r.players[0]);
  assert.equal(r.phase, 'finished');
  assert.doesNotMatch(r.message, /starts the next round/);
});
