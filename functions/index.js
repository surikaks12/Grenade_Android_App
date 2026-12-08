'use strict';
const { onCall, HttpsError } = require('firebase-functions/v2/https');
const { onSchedule } = require('firebase-functions/v2/scheduler');
const admin = require('firebase-admin');
const { GameError } = require('./game');
const store = require('./store');

admin.initializeApp();
const db = admin.database();

// A room with no activity for this long is deleted. The cleanup runs every 30 minutes,
// so a room is actually removed between 2 and 2.5 hours after its last move.
const ROOM_TTL_MS = 2 * 60 * 60 * 1000;

/**
 * Single callable endpoint for every game action. The caller must be signed in (anonymously
 * is fine); their Firebase uid is their seat. Clients never write game data themselves.
 * Besides gameplay, it handles create, join, findMatch and cancelMatch.
 */
exports.action = onCall({ maxInstances: 20 }, async (request) => {
  const uid = request.auth && request.auth.uid;
  if (!uid) throw new HttpsError('unauthenticated', 'Sign in first.');
  const data = request.data;
  if (!data || typeof data !== 'object' || typeof data.type !== 'string') {
    throw new HttpsError('invalid-argument', 'Invalid request.');
  }
  try {
    return await store.runAction(db, uid, data);
  } catch (error) {
    if (error instanceof GameError) throw new HttpsError('failed-precondition', error.message);
    console.error('Unexpected error', error);
    throw new HttpsError('internal', 'Something went wrong. Please try again.');
  }
});

/**
 * Remove rooms (and their private views) that nobody has touched for 2 hours, room pointers whose room no
 * longer exists, match announcements that were never collected, and players who stopped searching without
 * cancelling.
 */
exports.cleanup = onSchedule('every 30 minutes', async () => {
  const now = Date.now();
  await store.deleteStaleRooms(db, now - ROOM_TTL_MS);
  await store.deleteOrphanPointers(db);
  await store.deleteStaleMatches(db, now - ROOM_TTL_MS);
  await store.pruneQueue(db, now);
});

/**
 * Every minute, pass the host role to the next player in any room whose host has not started the next
 * round for 90 seconds, so the other players are not left waiting for a host who has gone.
 */
exports.handover = onSchedule('every 1 minutes', async () => {
  await store.handOverHosts(db, Date.now());
});
