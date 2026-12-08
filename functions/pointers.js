'use strict';
/**
 * Cleanup of userRooms pointers (userRooms/{uid} = the room code a player last joined).
 *
 * Firebase transactions first run the update function with the locally cached value, which is empty (null) on
 * the server side. A function that answers "no change" (undefined) to that first null aborts the transaction
 * for good, so every function here returns null unchanged when it sees null and lets the server retry with
 * the real value.
 */
const CODE_PATTERN = /^[A-Za-z0-9]{1,12}$/;

/** Clear userRooms/{uid} if its current value passes [matches]. A player who moved to another room keeps it. */
function clearPointer(db, uid, matches) {
  return db.ref(`userRooms/${uid}`).transaction((current) => {
    if (current === null) return current;
    return matches(current) ? null : undefined;
  });
}

/** Remove userRooms pointers that refer to any of [codes]. Returns how many pointers were checked. */
async function deletePointersTo(db, codes) {
  if (codes.size === 0) return 0;
  const snap = await db.ref('userRooms').once('value');
  const uids = [];
  snap.forEach((child) => {
    if (codes.has(child.val())) uids.push(child.key);
  });
  await Promise.all(uids.map((uid) => clearPointer(db, uid, (current) => codes.has(current))));
  return uids.length;
}

/**
 * Remove userRooms pointers whose room no longer exists, for example because the room was deleted by hand
 * or by an older cleanup. The room is looked up at rooms/{code}/state, which is written before any pointer is.
 * Returns how many pointers were checked for removal.
 */
async function deleteOrphanPointers(db) {
  const snap = await db.ref('userRooms').once('value');
  const byCode = new Map();
  snap.forEach((child) => {
    const code = child.val();
    if (typeof code !== 'string' || !CODE_PATTERN.test(code)) return;
    if (!byCode.has(code)) byCode.set(code, []);
    byCode.get(code).push(child.key);
  });
  const dead = [];
  await Promise.all([...byCode.keys()].map(async (code) => {
    const state = await db.ref(`rooms/${code}/state`).once('value');
    if (!state.exists()) dead.push(code);
  }));
  let checked = 0;
  for (const code of dead) {
    const uids = byCode.get(code);
    await Promise.all(uids.map((uid) => clearPointer(db, uid, (current) => current === code)));
    checked += uids.length;
  }
  return checked;
}

module.exports = { deletePointersTo, deleteOrphanPointers };
