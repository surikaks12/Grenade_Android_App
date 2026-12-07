'use strict';
/**
 * Realtime Database persistence. The full room (deck, every hand) lives at rooms/{code}/state
 * as a JSON string that no client can read. Each player gets a private copy of what they may
 * see at views/{code}/{uid}. Using JSON strings avoids the database dropping empty arrays.
 *
 * The stored state keeps each card as its short id (for example "♠5") instead of a full object,
 * because every move downloads the whole state. Cards are expanded again after loading, so the
 * game rules and the views players receive are unchanged.
 *
 * Quick match uses two more nodes that clients cannot read or write: `queue` (players waiting
 * for a game) and `matches/{uid}` (the room code for a player who was matched while away).
 */
const { GameError } = require('./game');
const room = require('./room');
const matchmaking = require('./matchmaking');

const MAX_CODE_ATTEMPTS = 10;

/** How long a match announcement waits for its player to collect it. */
const MATCH_POINTER_TTL_MS = 10 * 60 * 1000;

/** A host who has not started the next round after this long loses the host role to the next player. */
const HANDOVER_AFTER_MS = 90 * 1000;

/**
 * Only rooms touched within this long are checked for a host handover, so rooms that were abandoned a long
 * time ago are not downloaded again and again by the scheduled check.
 */
const HANDOVER_WINDOW_MS = 15 * 60 * 1000;

const pack = (card) => (typeof card === 'string' ? card : card.id);
const unpack = (card) => (typeof card === 'string' ? { id: card, suit: card[0], rank: Number(card.slice(1)) } : card);

/** Copy of [state] with every card passed through [convert]. Does not change [state]. */
function convertCards(state, convert) {
  const list = (cards) => (Array.isArray(cards) ? cards.map(convert) : cards);
  const out = { ...state };
  for (const key of ['deck', 'discard', 'available', 'pending']) {
    if (key in state) out[key] = list(state[key]);
  }
  if (Array.isArray(state.players)) out.players = state.players.map((p) => ({ ...p, hand: list(p.hand) }));
  if (state.lastDraw) out.lastDraw = { ...state.lastDraw, card: state.lastDraw.card ? convert(state.lastDraw.card) : null };
  if (state.result) {
    out.result = { ...state.result, hands: (state.result.hands || []).map((h) => ({ ...h, hand: list(h.hand) })) };
  }
  return out;
}

/** The form written to the database: cards as ids. */
const compact = (state) => convertCards(state, pack);

/** Back to full card objects. Also accepts rooms that were stored with full cards. */
const expand = (state) => convertCards(state, unpack);

/** Write each player's private view and bump the room's last-updated time. */
async function publishViews(db, state) {
  const updates = { [`rooms/${state.code}/updated`]: state.updated };
  for (const player of state.players) {
    updates[`views/${state.code}/${player.id}`] = JSON.stringify(room.snapshot(state, player));
  }
  await db.ref().update(updates);
}

/** Atomically load a room, apply [change], save it and publish views. Returns change's result. */
async function mutate(db, code, change) {
  const ref = db.ref(`rooms/${code}/state`);
  let outcome;
  let failure;
  let stored;
  const result = await ref.transaction((current) => {
    failure = undefined;
    // The first attempt may see an empty local cache; return it unchanged so the server retries.
    if (current === null) return current;
    const state = expand(JSON.parse(current));
    try {
      outcome = change(state);
    } catch (error) {
      if (error instanceof GameError) { failure = error; return undefined; }
      throw error;
    }
    state.updated = Date.now();
    stored = state;
    return JSON.stringify(compact(state));
  });
  if (failure) throw failure;
  if (!result.committed || !stored) throw new GameError('Room not found.');
  await publishViews(db, stored);
  return outcome;
}

/** Create a room and seat the caller as host. */
async function createRoom(db, uid, data) {
  for (let attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt++) {
    const state = room.newRoom(room.newCode(), data);
    room.join(state, uid, data.name);
    state.updated = Date.now();
    const result = await db.ref(`rooms/${state.code}/state`).transaction((cur) => (cur === null ? JSON.stringify(compact(state)) : undefined));
    if (result.committed) {
      await db.ref(`userRooms/${uid}`).set(state.code);
      await publishViews(db, state);
      return { ok: true, code: state.code, token: uid };
    }
  }
  throw new GameError('Could not create a room. Please try again.');
}

/** Join (or rejoin) a room by code. */
async function joinRoom(db, uid, data) {
  const code = String(data.code || '').toUpperCase().trim();
  if (code.length !== 6) throw new GameError('Room not found.');
  await mutate(db, code, (state) => { room.join(state, uid, data.name); });
  await db.ref(`userRooms/${uid}`).set(code);
  return { ok: true, code, token: uid };
}

/** Run a gameplay action in the room the caller most recently joined. */
async function gameAction(db, uid, data) {
  const code = (await db.ref(`userRooms/${uid}`).once('value')).val();
  if (!code) throw new GameError('Join a room first.');
  await mutate(db, code, (state) => { room.handle(state, uid, data); });
  return { ok: true };
}

/**
 * If [uid] was matched while their app was waiting, return the room code and remove the announcement.
 * Returns null when there is nothing to collect.
 */
async function collectMatch(db, uid) {
  const ref = db.ref(`matches/${uid}`);
  const pointer = (await ref.once('value')).val();
  if (!pointer) return null;
  await ref.remove();
  const fresh = pointer && typeof pointer.t === 'number' && Date.now() - pointer.t <= MATCH_POINTER_TTL_MS;
  return fresh && typeof pointer.code === 'string' ? pointer.code : null;
}

/**
 * Create and start a room for a matched [group], point every member at it, and leave an announcement
 * for each member except [callerUid], who gets the code in the reply. Returns the room code.
 */
async function createMatchRoom(db, group, callerUid) {
  for (let attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt++) {
    const state = matchmaking.buildRoom(room.newCode(), group);
    const result = await db.ref(`rooms/${state.code}/state`).transaction((cur) => (cur === null ? JSON.stringify(compact(state)) : undefined));
    if (!result.committed) continue;
    await publishViews(db, state);
    const updates = {};
    for (const player of group) {
      updates[`userRooms/${player.uid}`] = state.code;
      if (player.uid !== callerUid) updates[`matches/${player.uid}`] = { code: state.code, t: Date.now() };
    }
    await db.ref().update(updates);
    return state.code;
  }
  throw new GameError('Could not start a match. Please try again.');
}

/**
 * Quick match. The app calls this every few seconds while it searches. Each call either finds an
 * announcement for a match that formed in the meantime, or joins the queue and, if enough players are
 * waiting, forms a match. Replies { ok, status: 'waiting' } or { ok, status: 'matched', code }.
 * A player who is dropped from the queue because the room could not be created simply re-joins it
 * on their next call.
 */
async function findMatch(db, uid, data) {
  const waiting = await collectMatch(db, uid);
  if (waiting) return { ok: true, status: 'matched', code: waiting, token: uid };
  const name = room.cleanName(data.name);
  let claimed = { group: [] };
  const result = await db.ref('queue').transaction((current) => {
    claimed = matchmaking.claim(current, uid, name, Date.now());
    return claimed.queue;
  });
  if (!result.committed || !claimed.group.some((p) => p.uid === uid)) return { ok: true, status: 'waiting' };
  const code = await createMatchRoom(db, claimed.group, uid);
  return { ok: true, status: 'matched', code, token: uid };
}

/** Stop searching. If a match formed at the same moment, the reply says so and the app joins it. */
async function cancelMatch(db, uid) {
  const code = await collectMatch(db, uid);
  if (code) return { ok: true, status: 'matched', code, token: uid };
  await db.ref('queue').transaction((current) => (current === null ? current : matchmaking.remove(current, uid)));
  return { ok: true, status: 'cancelled' };
}

/** Entry point used by the callable function. */
function runAction(db, uid, data) {
  if (data.type === 'create') return createRoom(db, uid, data);
  if (data.type === 'join') return joinRoom(db, uid, data);
  if (data.type === 'findMatch') return findMatch(db, uid, data);
  if (data.type === 'cancelMatch') return cancelMatch(db, uid);
  return gameAction(db, uid, data);
}

/**
 * Remove userRooms pointers that refer to any of [codes]. Each pointer is checked inside a transaction,
 * so a player who has joined a different room in the meantime keeps their new pointer.
 */
async function deletePointersTo(db, codes) {
  if (codes.size === 0) return 0;
  const snap = await db.ref('userRooms').once('value');
  const uids = [];
  snap.forEach((child) => {
    if (codes.has(child.val())) uids.push(child.key);
  });
  await Promise.all(uids.map((uid) => db.ref(`userRooms/${uid}`).transaction((cur) => (codes.has(cur) ? null : undefined))));
  return uids.length;
}

/**
 * Delete rooms and views not updated since [cutoff] (ms since epoch), plus the userRooms pointers
 * that referred to them. Returns the number of rooms deleted.
 */
async function deleteStaleRooms(db, cutoff) {
  const snap = await db.ref('rooms').orderByChild('updated').endAt(cutoff).once('value');
  const updates = {};
  const codes = new Set();
  snap.forEach((child) => {
    codes.add(child.key);
    updates[`rooms/${child.key}`] = null;
    updates[`views/${child.key}`] = null;
  });
  if (codes.size > 0) {
    await db.ref().update(updates);
    await deletePointersTo(db, codes);
  }
  return codes.size;
}

/** Delete match announcements that were never collected (older than [cutoff]). Returns how many. */
async function deleteStaleMatches(db, cutoff) {
  const snap = await db.ref('matches').once('value');
  const updates = {};
  snap.forEach((child) => {
    const value = child.val();
    if (!value || typeof value.t !== 'number' || value.t < cutoff) updates[`matches/${child.key}`] = null;
  });
  const count = Object.keys(updates).length;
  if (count > 0) await db.ref().update(updates);
  return count;
}

/** Drop players whose app stopped asking from the queue. */
async function pruneQueue(db, now) {
  await db.ref('queue').transaction((current) => {
    if (current === null) return current;
    const kept = matchmaking.fresh(current, now);
    return Object.keys(kept).length > 0 ? kept : null;
  });
}

/**
 * Host handover. Looks at rooms that were last touched between HANDOVER_WINDOW_MS and HANDOVER_AFTER_MS ago
 * and, for each one that is waiting on its host at the results screen, passes the host role to the next
 * surviving player. The views are republished, so the app shows that player the Next round button with no
 * app change. Returns the number of rooms whose host changed.
 */
async function handOverHosts(db, now) {
  const snap = await db.ref('rooms').orderByChild('updated')
    .startAt(now - HANDOVER_WINDOW_MS).endAt(now - HANDOVER_AFTER_MS).once('value');
  const codes = [];
  snap.forEach((child) => { codes.push(child.key); });
  let changed = 0;
  for (const code of codes) {
    try {
      await mutate(db, code, (state) => {
        if (!room.handOverHost(state, Date.now(), HANDOVER_AFTER_MS)) throw new GameError('No handover needed.');
      });
      changed += 1;
    } catch (error) {
      if (!(error instanceof GameError)) throw error;
    }
  }
  return changed;
}

module.exports = { runAction, deleteStaleRooms, deleteStaleMatches, pruneQueue, handOverHosts, compact, expand };
