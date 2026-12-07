'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const room = require('../room');

const IDLE = 90 * 1000;
const NOW = 10_000_000;

function roomAtResults(playerIds = ['a', 'b', 'c']) {
  const state = room.newRoom('ABC123', {});
  for (const id of playerIds) room.join(state, id, id.toUpperCase());
  state.phase = 'results';
  state.updated = NOW - IDLE - 1;
  return state;
}

test('an idle host at the results screen passes the role to the next player', () => {
  const state = roomAtResults();
  assert.equal(room.handOverHost(state, NOW, IDLE), true);
  assert.equal(state.host, 'b');
});

test('the role passes along the seats and wraps around to the first player', () => {
  const state = roomAtResults();
  state.host = 'c';
  assert.equal(room.handOverHost(state, NOW, IDLE), true);
  assert.equal(state.host, 'a');
});

test('eliminated players are skipped', () => {
  const state = roomAtResults();
  state.players.find((p) => p.id === 'b').out = true;
  assert.equal(room.handOverHost(state, NOW, IDLE), true);
  assert.equal(state.host, 'c');
});

test('an eliminated host hands over to the first surviving player', () => {
  const state = roomAtResults();
  state.players.find((p) => p.id === 'a').out = true;
  assert.equal(room.handOverHost(state, NOW, IDLE), true);
  assert.equal(state.host, 'b');
});

test('nothing changes before the host has been idle long enough', () => {
  const state = roomAtResults();
  state.updated = NOW - IDLE + 1000;
  assert.equal(room.handOverHost(state, NOW, IDLE), false);
  assert.equal(state.host, 'a');
});

test('nothing changes outside the results screen', () => {
  for (const phase of ['lobby', 'play', 'finished']) {
    const state = roomAtResults();
    state.phase = phase;
    assert.equal(room.handOverHost(state, NOW, IDLE), false);
    assert.equal(state.host, 'a');
  }
});

test('nothing changes when fewer than two players are left', () => {
  const state = roomAtResults(['a', 'b']);
  state.players.find((p) => p.id === 'b').out = true;
  assert.equal(room.handOverHost(state, NOW, IDLE), false);
  assert.equal(state.host, 'a');
});

test('the new host sees themselves as host and can start the next round', () => {
  const state = roomAtResults();
  room.handOverHost(state, NOW, IDLE);
  assert.equal(room.snapshot(state, state.players[1]).host, 'b');
  assert.throws(() => room.handle(state, 'a', { type: 'next' }), /Only the host/);
});
