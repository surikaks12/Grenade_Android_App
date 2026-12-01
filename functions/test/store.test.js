'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const game = require('../game');
const room = require('../room');
const store = require('../store');

function started() {
  const r = room.newRoom('ABC123');
  room.join(r, 'a', 'A');
  room.join(r, 'b', 'B');
  game.round(r);
  return r;
}

test('compacting a room and expanding it again gives the same room', () => {
  const r = started();
  game.play(r, r.players[0], [r.players[0].hand[0].id]);
  game.draw(r, r.players[0], 'previous', r.available[0].id);
  const restored = store.expand(JSON.parse(JSON.stringify(store.compact(r))));
  assert.deepEqual(restored, JSON.parse(JSON.stringify(r)));
});

test('the compact form is less than half the size', () => {
  const r = started();
  assert.ok(JSON.stringify(store.compact(r)).length < JSON.stringify(r).length / 2);
});

test('compacting does not change the room it is given', () => {
  const r = started();
  const before = JSON.stringify(r);
  store.compact(r);
  assert.equal(JSON.stringify(r), before);
});

test('expand still reads rooms stored with full card objects', () => {
  const r = started();
  assert.deepEqual(store.expand(JSON.parse(JSON.stringify(r))), JSON.parse(JSON.stringify(r)));
});

test('a view only includes the last result while it is being shown', () => {
  const r = started();
  r.result = { declarer: 'A', total: 3, caught: false, hands: [] };
  assert.equal(room.snapshot(r, r.players[0]).result, null);
  r.phase = 'results';
  assert.equal(room.snapshot(r, r.players[0]).result.declarer, 'A');
  r.phase = 'finished';
  assert.equal(room.snapshot(r, r.players[0]).result.declarer, 'A');
});
