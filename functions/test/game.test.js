'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const game = require('../game');
const room = require('../room');

const card = (suit, rank) => ({ id: `${suit}${rank}`, suit, rank });
const S = '♠', H = '♥', D = '♦', C = '♣';

/** A two-or-more player room already in the play phase, with chosen hands. */
function playRoom(hands, settings = {}) {
  const r = room.newRoom('ABC123', settings);
  hands.forEach((hand, i) => {
    const p = room.join(r, `u${i}`, `P${i}`);
    p.hand = hand;
    p.turnsStarted = 3;
  });
  r.phase = 'play'; r.round = 1; r.turn = 'u0'; r.stage = 'discard';
  r.deck = [card(C, 9), card(C, 8)]; r.discard = []; r.available = []; r.pending = [];
  return r;
}

test('deck has 52 unique cards', () => {
  const d = game.deck();
  assert.equal(d.length, 52);
  assert.equal(new Set(d.map((c) => c.id)).size, 52);
});

test('valid plays', () => {
  assert.ok(game.valid([card(S, 5)]));
  assert.ok(game.valid([card(S, 5), card(H, 5)]));
  assert.ok(game.valid([card(S, 5), card(H, 5), card(D, 5), card(C, 5)]));
  assert.ok(game.valid([card(S, 1), card(S, 2), card(S, 3)]));
  assert.ok(game.valid([card(S, 12), card(S, 13), card(S, 1)]));
});

test('invalid plays', () => {
  assert.ok(!game.valid([]));
  assert.ok(!game.valid([card(S, 5), card(H, 6)]));
  assert.ok(!game.valid([card(S, 13), card(S, 1), card(S, 2)]));
  assert.ok(!game.valid([card(S, 3), card(H, 4), card(S, 5)]));
  assert.ok(!game.valid([card(S, 3), card(S, 4)]));
});

test('round deals five cards, one face-up card, and rotates the starter', () => {
  const r = room.newRoom('ABC123');
  room.join(r, 'a', 'A'); room.join(r, 'b', 'B');
  game.round(r);
  assert.equal(r.players[0].hand.length, 5);
  assert.equal(r.available.length, 1);
  assert.equal(r.turn, 'a');
  assert.equal(r.deck.length, 52 - 10 - 1);
  game.round(r);
  assert.equal(r.turn, 'b');
});

test('cannot draw your own current play, and one draw ends the turn', () => {
  const r = playRoom([[card(S, 5), card(H, 6)], [card(D, 2)]]);
  r.available = [card(D, 9)];
  game.play(r, r.players[0], [`${S}5`]);
  assert.throws(() => game.draw(r, r.players[0], 'previous', `${S}5`), /previous play/);
  game.draw(r, r.players[0], 'previous', `${D}9`);
  assert.equal(r.turn, 'u1');
  assert.deepEqual(r.available.map((c) => c.id), [`${S}5`]);
});

test('turn order is enforced', () => {
  const r = playRoom([[card(S, 5)], [card(D, 2)]]);
  assert.throws(() => game.play(r, r.players[1], [`${D}2`]), /discard step/);
});

test('declare needs the third turn', () => {
  const r = playRoom([[card(S, 1)], [card(D, 9)]]);
  r.players[0].turnsStarted = 2;
  assert.throws(() => game.declare(r, r.players[0]), /third turn/);
});

test('successful declaration scores opponents when scoreOthers is on', () => {
  const r = playRoom([[card(S, 1)], [card(D, 9)], [card(H, 4)]]);
  game.declare(r, r.players[0]);
  assert.equal(r.result.caught, false);
  assert.equal(r.players[0].score, 0);
  assert.equal(r.players[1].score, 9);
  assert.equal(r.players[2].score, 4);
  assert.equal(r.phase, 'results');
});

test('successful declaration scores nobody when scoreOthers is off', () => {
  const r = playRoom([[card(S, 1)], [card(D, 9)]], { scoreOthers: false });
  game.declare(r, r.players[0]);
  assert.equal(r.players[1].score, 0);
});

test('caught declaration: declarer adds own total plus the highest opposing total, higher hands add their own', () => {
  const r = playRoom([[card(S, 5)], [card(D, 5)], [card(H, 13)]]);
  game.declare(r, r.players[0]);
  assert.equal(r.result.caught, true);
  assert.equal(r.players[0].score, 5 + 10);
  assert.equal(r.players[1].score, 0);
  assert.equal(r.players[2].score, 10);
});

test('caught declaration: lower hands add nothing and higher hands add their totals', () => {
  const r = playRoom([[card(S, 6)], [card(D, 4)], [card(H, 9)], [card(C, 7)]]);
  game.declare(r, r.players[0]);
  assert.equal(r.result.caught, true);
  assert.equal(r.players[0].score, 6 + 9);
  assert.equal(r.players[1].score, 0);
  assert.equal(r.players[2].score, 9);
  assert.equal(r.players[3].score, 7);
});

test('caught declaration still scores higher hands when scoreOthers is off', () => {
  const r = playRoom([[card(S, 6)], [card(D, 4)], [card(H, 9)]], { scoreOthers: false });
  game.declare(r, r.players[0]);
  assert.equal(r.players[2].score, 9);
});

test('a total of exactly 50 is halved once', () => {
  const r = playRoom([[card(S, 5)], [card(D, 5)]]);
  r.players[0].score = 40;
  game.declare(r, r.players[0]);
  assert.equal(r.players[0].score, 25);
  assert.equal(r.result.hands[0].scoring.halved, true);
});

test('exactly 200 halves to 100 and survives', () => {
  const r = playRoom([[card(S, 5)], [card(D, 5)]]);
  r.players[0].score = 190;
  game.declare(r, r.players[0]);
  assert.equal(r.players[0].score, 100);
  assert.equal(r.players[0].out, false);
});

test('201 is eliminated and a lone survivor wins the game', () => {
  const r = playRoom([[card(S, 1)], [card(D, 9)]]);
  r.players[1].score = 192;
  game.declare(r, r.players[0]);
  assert.equal(r.players[1].score, 201);
  assert.equal(r.players[1].out, true);
  assert.equal(r.phase, 'finished');
  assert.equal(r.winner, 'u0');
});

test('zero stays zero and a multiple of 50 that did not change is not halved again', () => {
  const r = playRoom([[card(S, 1)], [card(D, 9)], [card(H, 4)]], { scoreOthers: false });
  r.players[2].score = 50;
  game.declare(r, r.players[0]);
  assert.equal(r.players[0].score, 0);
  assert.equal(r.players[2].score, 50);
  assert.equal(r.result.hands[2].scoring.halved, false);
});

test('a player already on 50 who adds points and lands on 100 is halved back to 50', () => {
  const r = playRoom([[card(S, 1)], [card(D, 10)]]);
  r.players[1].score = 90;
  game.declare(r, r.players[0]);
  assert.equal(r.players[1].score, 50);
  assert.equal(r.result.hands[1].scoring.halved, true);
});

test('reaching 50 over several rounds halves only on the round that lands on it', () => {
  const r = playRoom([[card(S, 1)], [card(D, 9)]]);
  r.players[1].score = 32;
  game.declare(r, r.players[0]);
  assert.equal(r.players[1].score, 41);
  assert.equal(r.result.hands[1].scoring.halved, false);
  r.phase = 'play'; r.turn = 'u0'; r.stage = 'discard';
  game.declare(r, r.players[0]);
  assert.equal(r.players[1].score, 25);
  assert.equal(r.result.hands[1].scoring.halved, true);
  r.phase = 'play'; r.turn = 'u0'; r.stage = 'discard';
  r.settings.scoreOthers = false;
  game.declare(r, r.players[0]);
  assert.equal(r.players[1].score, 25);
});

test('snapshot hides other hands and the deck', () => {
  const r = playRoom([[card(S, 1)], [card(D, 9)]]);
  const view = room.snapshot(r, r.players[0]);
  assert.equal(view.hand.length, 1);
  assert.equal(view.deckCount, 2);
  const text = JSON.stringify(view);
  assert.ok(!text.includes(`${D}9`));
  assert.ok(!('deck' in view));
});

test('joining rules', () => {
  const r = room.newRoom('ABC123');
  for (let i = 0; i < 8; i++) room.join(r, `u${i}`, 'x');
  assert.throws(() => room.join(r, 'u9', 'late'), /full/);
  assert.equal(room.join(r, 'u3', 'again').id, 'u3');
  r.phase = 'play';
  assert.throws(() => room.join(newRoomWith(), 'stranger', 'x'), /already started/);
  function newRoomWith() { const q = room.newRoom('Q'); q.phase = 'play'; return q; }
});

test('only the host can start and at least two players are needed', () => {
  const r = room.newRoom('ABC123');
  room.join(r, 'a', 'A');
  assert.throws(() => room.handle(r, 'a', { type: 'start' }), /two players/);
  room.join(r, 'b', 'B');
  assert.throws(() => room.handle(r, 'b', { type: 'start' }), /host/);
  room.handle(r, 'a', { type: 'start' });
  assert.equal(r.phase, 'play');
});

test('stock recycling keeps the previous play out of the deck', () => {
  const r = playRoom([[card(S, 5), card(H, 6)], [card(D, 2)]]);
  r.deck = [];
  r.available = [card(D, 9)];
  r.discard = [card(D, 9), card(C, 2), card(C, 3)];
  game.play(r, r.players[0], [`${S}5`]);
  game.draw(r, r.players[0], 'deck');
  assert.equal(r.deck.length, 1);
  assert.ok(r.discard.some((c) => c.id === `${D}9`));
});
