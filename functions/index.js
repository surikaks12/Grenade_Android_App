'use strict';
const { onCall, HttpsError } = require('firebase-functions/v2/https');
const { onSchedule } = require('firebase-functions/v2/scheduler');
const admin = require('firebase-admin');
const { GameError } = require('./game');
const store = require('./store');

admin.initializeApp();
const db = admin.database();

const ROOM_TTL_MS = 24 * 60 * 60 * 1000;

/**
 * Single callable endpoint for every game action. The caller must be signed in (anonymously
 * is fine); their Firebase uid is their seat. Clients never write game data themselves.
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

/** Remove rooms nobody has touched for 24 hours. */
exports.cleanup = onSchedule('every 24 hours', async () => {
  await store.deleteStaleRooms(db, Date.now() - ROOM_TTL_MS);
});
