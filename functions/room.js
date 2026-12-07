'use strict';
/**
 * Room-level logic: joining, host actions and the per-player view. Pure functions, no Firebase.
 * The view a player receives never contains other players' hands or the deck contents.
 */
const crypto = require('node:crypto');
const game = require('./game');

const { GameError } = game;
const MAX_PLAYERS = 8;
const MIN_PLAYERS = 2;
const MAX_NAME_LENGTH = 24;
const ROOM_CODE_LENGTH = 6;

/** Six-character uppercase room code. */
const newCode = () => crypto.randomBytes(4).toString('hex').slice(0, ROOM_CODE_LENGTH).toUpperCase();

/** Trim a player name and fall back to "Player". */
const cleanName = (raw) => String(raw || '').trim().slice(0, MAX_NAME_LENGTH) || 'Player';

/** Create an empty lobby. Only the two documented options are accepted. */
function newRoom(code, options = {}) {
  return {
    code,
    players: [],
    phase: 'lobby',
    round: 0,
    host: '',
    settings: {
      scoreOthers: options.scoreOthers !== false,
      declareTiming: options.declareTiming === 'after' ? 'after' : 'before',
    },
  };
}

/** Add a player to the lobby, or return the existing seat for a returning player. */
function join(room, uid, name) {
  const existing = room.players.find((p) => p.id === uid);
  if (existing) return existing;
  if (room.phase !== 'lobby') throw new GameError('Game already started. Only returning players can join.');
  if (room.players.length >= MAX_PLAYERS) throw new GameError('Room is full.');
  const player = { id: uid, name: cleanName(name), score: 0, out: false, hand: [], turnsStarted: 0 };
  room.players.push(player);
  if (!room.host) room.host = uid;
  return player;
}

/** Apply one gameplay action sent by player [uid]. */
function handle(room, uid, data) {
  const player = room.players.find((p) => p.id === uid);
  if (!player) throw new GameError('Join a room first.');
  switch (data.type) {
    case 'start':
      if (uid !== room.host || room.phase !== 'lobby') throw new GameError('Only the host can start.');
      if (room.players.length < MIN_PLAYERS) throw new GameError('At least two players are required.');
      game.round(room);
      break;
    case 'play': game.play(room, player, data.ids); break;
    case 'draw': game.draw(room, player, data.source, data.id); break;
    case 'declare': game.declare(room, player); break;
    case 'end':
      if (room.phase !== 'play' || room.turn !== uid || room.stage !== 'declare') throw new GameError('Not your end-turn step.');
      game.next(room);
      break;
    case 'next':
      if (uid !== room.host || room.phase !== 'results') throw new GameError('Only the host can advance after a round.');
      game.round(room);
      break;
    default: throw new GameError('Unknown action.');
  }
}

/**
 * Hand the host role to the next surviving player when the host has not started the next round.
 * Only applies between rounds (the results screen) and only when the room has been idle for at least
 * [idleMs], so the players still in the room are not left waiting for a host who has gone. The next
 * player is the one after the current host in seating order, skipping eliminated players; if the host
 * has been eliminated, the first surviving player takes over. Returns true if the host changed.
 */
function handOverHost(room, now, idleMs) {
  if (room.phase !== 'results') return false;
  if (now - (room.updated || 0) < idleMs) return false;
  const active = room.players.filter((p) => !p.out);
  if (active.length < 2) return false;
  const index = active.findIndex((p) => p.id === room.host);
  const next = active[(index + 1) % active.length];
  if (!next || next.id === room.host) return false;
  room.host = next.id;
  return true;
}

/**
 * What [player] is allowed to see: their own hand, public cards, counts, scores and the last draw.
 * The previous round's result is only included while it is on screen (results and finished phases);
 * sending it during play would add every player's revealed hand to every move for nothing.
 */
function snapshot(room, player) {
  const showResult = room.phase === 'results' || room.phase === 'finished';
  return {
    code: room.code,
    host: room.host,
    me: player.id,
    phase: room.phase,
    stage: room.stage || '',
    round: room.round,
    turn: room.turn || '',
    message: room.message || '',
    settings: room.settings,
    deckCount: room.deck ? room.deck.length : 0,
    available: room.available || [],
    pending: room.pending || [],
    hand: player.hand,
    players: room.players.map((p) => ({
      id: p.id, name: p.name, score: p.score, out: p.out, connected: true, count: p.hand.length,
    })),
    lastDraw: room.lastDraw || null,
    result: showResult ? room.result || null : null,
    winner: room.winner || '',
  };
}

module.exports = { newCode, newRoom, join, handle, handOverHost, snapshot, cleanName };
