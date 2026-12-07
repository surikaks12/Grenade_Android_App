'use strict';
/**
 * Pure matchmaking logic: no Firebase, so it can be unit-tested with plain Node.
 *
 * Waiting players live in the database node `queue` as { [uid]: { name, since, seen } }.
 * `since` is when the player first joined the queue and `seen` is the last time their app asked,
 * so a player whose app was closed drops out of the queue after STALE_MS.
 */
const room = require('./room');
const game = require('./game');

const MIN_GROUP = 2;
const MAX_GROUP = 4;
const STALE_MS = 45 * 1000;

/** The queue entries that are still fresh. Does not change [queue]. */
function fresh(queue, now) {
  const kept = {};
  const source = queue && typeof queue === 'object' ? queue : {};
  for (const [id, entry] of Object.entries(source)) {
    if (entry && typeof entry.seen === 'number' && now - entry.seen <= STALE_MS) kept[id] = entry;
  }
  return kept;
}

/**
 * Put player [uid] in the queue (or refresh their entry) and, if enough players are waiting, take a
 * group out of it. Players who have waited longest are matched first.
 * Returns { queue, group }: the queue to store (null when empty) and the players who were matched
 * (an empty list when nobody was matched yet). The group may not include [uid] when more than
 * MAX_GROUP players were waiting.
 */
function claim(queue, uid, name, now) {
  const waiting = fresh(queue, now);
  const previous = waiting[uid];
  waiting[uid] = { name, since: previous && typeof previous.since === 'number' ? previous.since : now, seen: now };
  const ordered = Object.entries(waiting).sort((a, b) => a[1].since - b[1].since || a[0].localeCompare(b[0]));
  if (ordered.length < MIN_GROUP) return { queue: waiting, group: [] };
  const group = ordered.slice(0, MAX_GROUP).map(([id, entry]) => ({ uid: id, name: entry.name }));
  const remaining = Object.fromEntries(ordered.slice(MAX_GROUP));
  return { queue: Object.keys(remaining).length > 0 ? remaining : null, group };
}

/** Take player [uid] out of the queue. Returns the queue to store (null when empty). */
function remove(queue, uid) {
  const source = queue && typeof queue === 'object' ? { ...queue } : {};
  delete source[uid];
  return Object.keys(source).length > 0 ? source : null;
}

/**
 * A started room for a matched group: everyone is seated, the first player is host, and the first
 * round has already begun, so nobody has to press Start. Default room options apply.
 */
function buildRoom(code, group) {
  const state = room.newRoom(code, {});
  for (const player of group) room.join(state, player.uid, player.name);
  state.matched = true;
  game.round(state);
  state.updated = Date.now();
  return state;
}

module.exports = { MIN_GROUP, MAX_GROUP, STALE_MS, fresh, claim, remove, buildRoom };
