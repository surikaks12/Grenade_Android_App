'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const game = require('../game');
const room = require('../room');

function twoPlayers() {
  const r = room.newRoom('ABC123');
  room.join(r, 'a', 'A');
  room.join(r, 'b', 'B');
  return r;
}

test('starting the next round clears the previous result', () => {
  const r = twoPlayers();
  game.round(r);
  r.players.forEach((p) => { p.turnsStarted = 3; });
  game.declare(r, r.players.find((p) => p.id === r.turn));
  assert.ok(r.result);
  game.round(r);
  assert.equal(r.result, null);
  assert.equal(r.phase, 'play');
});

test('the result is still there while the results are on screen', () => {
  const r = twoPlayers();
  game.round(r);
  r.players.forEach((p) => { p.turnsStarted = 3; });
  game.declare(r, r.players.find((p) => p.id === r.turn));
  assert.equal(r.phase === 'results' || r.phase === 'finished', true);
  assert.equal(room.snapshot(r, r.players[0]).result.declarer.length > 0, true);
});
