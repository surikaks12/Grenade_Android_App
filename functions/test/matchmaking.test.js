'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const matchmaking = require('../matchmaking');

const NOW = 1_000_000;

test('a single player waits in the queue', () => {
  const result = matchmaking.claim(null, 'a', 'Ann', NOW);
  assert.deepEqual(result.group, []);
  assert.deepEqual(result.queue, { a: { name: 'Ann', since: NOW, seen: NOW } });
});

test('two players are matched and the queue empties', () => {
  const first = matchmaking.claim(null, 'a', 'Ann', NOW);
  const second = matchmaking.claim(first.queue, 'b', 'Bob', NOW + 1000);
  assert.deepEqual(second.group, [{ uid: 'a', name: 'Ann' }, { uid: 'b', name: 'Bob' }]);
  assert.equal(second.queue, null);
});

test('polling again keeps the original waiting time and refreshes the last-seen time', () => {
  const first = matchmaking.claim(null, 'a', 'Ann', NOW);
  const again = matchmaking.claim(first.queue, 'a', 'Ann', NOW + 3000);
  assert.deepEqual(again.group, []);
  assert.deepEqual(again.queue.a, { name: 'Ann', since: NOW, seen: NOW + 3000 });
});

test('a player whose app stopped asking is dropped and never matched', () => {
  const first = matchmaking.claim(null, 'a', 'Ann', NOW);
  const later = matchmaking.claim(first.queue, 'b', 'Bob', NOW + matchmaking.STALE_MS + 1);
  assert.deepEqual(later.group, []);
  assert.deepEqual(Object.keys(later.queue), ['b']);
});

test('at most four players are matched and the rest keep waiting, longest first', () => {
  let queue = null;
  for (let i = 0; i < 5; i++) {
    const result = matchmaking.claim(queue, `p${i}`, `P${i}`, NOW + i);
    queue = result.queue;
    if (i >= 1 && i < 4) {
      // players 0 and 1 matched immediately, so restart the queue to build up a long line
    }
  }
  // Build a line of five without matching by inserting directly.
  const line = {};
  for (let i = 0; i < 5; i++) line[`p${i}`] = { name: `P${i}`, since: NOW + i, seen: NOW + 10 };
  const result = matchmaking.claim(line, 'p4', 'P4', NOW + 10);
  assert.deepEqual(result.group.map((p) => p.uid), ['p0', 'p1', 'p2', 'p3']);
  assert.deepEqual(Object.keys(result.queue), ['p4']);
});

test('removing a player leaves the others, and null when nobody is left', () => {
  assert.deepEqual(matchmaking.remove({ a: { seen: 1 }, b: { seen: 1 } }, 'a'), { b: { seen: 1 } });
  assert.equal(matchmaking.remove({ a: { seen: 1 } }, 'a'), null);
  assert.equal(matchmaking.remove(null, 'a'), null);
});

test('claim does not change the queue it is given', () => {
  const queue = { a: { name: 'Ann', since: NOW, seen: NOW } };
  const before = JSON.stringify(queue);
  matchmaking.claim(queue, 'b', 'Bob', NOW + 1);
  assert.equal(JSON.stringify(queue), before);
});

test('a matched room is already started with everyone seated and the first player as host', () => {
  const state = matchmaking.buildRoom('ABC123', [
    { uid: 'a', name: 'Ann' },
    { uid: 'b', name: 'Bob' },
    { uid: 'c', name: 'Cy' },
  ]);
  assert.equal(state.phase, 'play');
  assert.equal(state.round, 1);
  assert.equal(state.host, 'a');
  assert.equal(state.turn, 'a');
  assert.equal(state.matched, true);
  assert.deepEqual(state.players.map((p) => p.id), ['a', 'b', 'c']);
  assert.ok(state.players.every((p) => p.hand.length === 5));
});
