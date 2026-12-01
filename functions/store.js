'use strict';
/**
 * Realtime Database persistence. The full room (deck, every hand) lives at rooms/{code}/state
 * as a JSON string that no client can read. Each player gets a private copy of what they may
 * see at views/{code}/{uid}. Using JSON strings avoids the database dropping empty arrays.
 *
 * The stored state keeps each card as its short id (for example "♠5") instead of a full object,
 * because every move downloads the whole state. Cards are expanded again after loading, so the
 * game rules and the views players receive are unchanged.
 */
const { GameError } = require('./game');
const room = require('./room');

const MAX_CODE_ATTEMPTS = 10;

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

/** Entry point used by the callable function. */
function runAction(db, uid, data) {
  if (data.type === 'create') return createRoom(db, uid, data);
  if (data.type === 'join') return joinRoom(db, uid, data);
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

module.exports = { runAction, deleteStaleRooms, compact, expand };
