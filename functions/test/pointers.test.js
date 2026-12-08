'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { deletePointersTo, deleteOrphanPointers } = require('../pointers');

/** A tiny in-memory stand-in for the Realtime Database that behaves like the real one for transactions. */
function fakeDb(initial) {
  const data = JSON.parse(JSON.stringify(initial));
  const parts = (path) => path.split('/').filter(Boolean);
  const get = (path) => parts(path).reduce((node, key) => (node == null ? undefined : node[key]), data);
  const set = (path, value) => {
    const keys = parts(path);
    let node = data;
    for (const key of keys.slice(0, -1)) node = node[key] = node[key] || {};
    if (value === null) delete node[keys[keys.length - 1]];
    else node[keys[keys.length - 1]] = value;
  };
  const snapOf = (key, value) => ({
    key,
    val: () => (value === undefined ? null : value),
    exists: () => value !== undefined && value !== null,
    forEach(fn) {
      if (value && typeof value === 'object') for (const k of Object.keys(value)) fn(snapOf(k, value[k]));
    },
  });
  const ref = (path = '') => ({
    once: async () => snapOf(parts(path).pop(), get(path)),
    update: async (updates) => { for (const [p, v] of Object.entries(updates)) set(`${path}/${p}`, v); },
    transaction: async (fn) => {
      const server = get(path);
      let next = fn(null);
      if (next === undefined) return { committed: false };
      if (server !== undefined && server !== null) {
        next = fn(server);
        if (next === undefined) return { committed: false };
      }
      set(path, next);
      return { committed: true };
    },
    orderByChild: () => ({
      endAt: (cutoff) => ({
        once: async () => {
          const rooms = get(path) || {};
          const kept = {};
          for (const [k, v] of Object.entries(rooms)) if (v.updated <= cutoff) kept[k] = v;
          return snapOf(parts(path).pop(), kept);
        },
      }),
    }),
  });
  return { ref, data };
}

const room = (updated = 1) => ({ state: '{}', updated });

test('a pointer to a room that no longer exists is removed', async () => {
  const db = fakeDb({ rooms: { LIVE01: room() }, userRooms: { a: 'GONE01', b: 'LIVE01' } });
  await deleteOrphanPointers(db);
  assert.deepEqual(db.data.userRooms, { b: 'LIVE01' });
});

test('every player pointing at the same missing room is cleared', async () => {
  const db = fakeDb({ userRooms: { a: 'GONE01', b: 'GONE01', c: 'GONE02' } });
  assert.equal(await deleteOrphanPointers(db), 3);
  assert.deepEqual(db.data.userRooms, {});
});

test('pointers to rooms that exist are left alone', async () => {
  const db = fakeDb({ rooms: { LIVE01: room(), LIVE02: room() }, userRooms: { a: 'LIVE01', b: 'LIVE02' } });
  assert.equal(await deleteOrphanPointers(db), 0);
  assert.deepEqual(db.data.userRooms, { a: 'LIVE01', b: 'LIVE02' });
});

test('a room that has a state but no updated time yet counts as existing', async () => {
  const db = fakeDb({ rooms: { NEW001: { state: '{}' } }, userRooms: { a: 'NEW001' } });
  await deleteOrphanPointers(db);
  assert.deepEqual(db.data.userRooms, { a: 'NEW001' });
});

test('values that are not room codes are ignored instead of crashing', async () => {
  const db = fakeDb({ userRooms: { a: 'bad/path', b: 42, c: '' } });
  assert.equal(await deleteOrphanPointers(db), 0);
  assert.equal(Object.keys(db.data.userRooms).length, 3);
});

test('with nothing stored the sweep does nothing', async () => {
  const db = fakeDb({});
  assert.equal(await deleteOrphanPointers(db), 0);
});

test('deletePointersTo clears pointers for the given rooms even when the first transaction run sees null', async () => {
  const db = fakeDb({ userRooms: { a: 'OLD001', b: 'OLD001', c: 'KEEP01' } });
  await deletePointersTo(db, new Set(['OLD001']));
  assert.deepEqual(db.data.userRooms, { c: 'KEEP01' });
});

test('deletePointersTo does nothing for an empty set of rooms', async () => {
  const db = fakeDb({ userRooms: { a: 'OLD001' } });
  assert.equal(await deletePointersTo(db, new Set()), 0);
  assert.deepEqual(db.data.userRooms, { a: 'OLD001' });
});
