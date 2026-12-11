// One poll of the brief's Firestore: find pending requests, claim each, save it, hand it to the hub.
// Network goes through the injected client, state through the state dir, so brief-poll.test.mjs
// drives it with a fake Firestore.
//
// Order per request (exactly once, also across crashes):
//   1. save to disk (same revision = no-op)  -> a crash here leaves the request pending in Firestore; next poll redoes it
//   2. "claiming" marker, then flip to "picked" with an updateTime precondition -> only one poller wins a request
//   3. mark the disk copy picked, append the hub event, mark emitted
//      -> a crash between 2 and the picked marker is settled by asking Firestore (claimingRecords);
//         a crash after the marker is repaired by recoverUnemitted(); both run at the start of every poll

import { appendEvents } from "./player-claude-events.mjs";
import {
  claimingRecords, clearClaiming, emitRequest, markClaiming, markPicked, parseRequest, recoverUnemitted, saveRequest, sortPending,
} from "./brief-requests.mjs";

const PENDING = (parentPath) => ({
  from: [{ collectionId: "requests", ...(parentPath ? {} : { allDescendants: true }) }],
  where: { fieldFilter: { field: { fieldPath: "status" }, op: "EQUAL", value: { stringValue: "pending" } } },
  limit: 50,
});

/**
 * Pending requests, oldest first. One collection-group query when Firestore has the index for it
 * (1 read per poll while quiet); otherwise one query per item, which costs a read per item per poll.
 * `ctx.groupQuery` remembers which one works so the fallback does not retry the group query every poll.
 */
export async function findPending(client, ctx, log = () => {}) {
  if (ctx.groupQuery !== false || ctx.polls % 40 === 0) {
    try {
      const docs = await client.runQuery("", PENDING(""));
      if (ctx.groupQuery === false) log("collection-group query works again");
      ctx.groupQuery = true;
      return sortPending(docs);
    } catch (err) {
      if (!err.isMissingIndex) throw err;
      if (ctx.groupQuery !== false) log(`collection-group query needs an index, falling back to one query per item (costs more reads): ${err.message}`);
      ctx.groupQuery = false;
    }
  }
  const items = await client.listDocs("items", { fields: ["status"] });
  const docs = [];
  for (const item of items) {
    if (item.data.status === "approved") continue;
    docs.push(...(await client.runQuery(`items/${item.id}`, PENDING(`items/${item.id}`))));
  }
  return sortPending(docs);
}

/**
 * @param {{client: object, stateDir: string, log?: (msg: string) => void}} deps
 * @returns {Promise<{delivered: number, skipped: number, failed: number}>}
 */
export async function pollOnce({ client, stateDir, ctx = { polls: 0 }, log = () => {} }) {
  const result = { delivered: 0, skipped: 0, failed: 0 };
  ctx.polls++;

  // A claim that may have landed right before a crash: Firestore decides. Picked there means it is ours
  // and no poll will ever return it; still pending means the claim never happened and the poll below redoes it.
  for (const record of claimingRecords(stateDir)) {
    try {
      const doc = await client.getDoc(`items/${record.itemKey}/requests/${record.requestId}`);
      if (doc && doc.data.status !== "pending" && doc.data.pickedAt) markPicked(record);
      clearClaiming(record);
    } catch (err) {
      log(`could not check claim of ${record.itemKey}/${record.requestId}, will retry: ${err.message}`);
    }
  }

  for (const record of recoverUnemitted(stateDir)) {
    if (emitRequest(stateDir, record)) {
      result.delivered++;
      log(`recovered request ${record.itemKey}/${record.requestId} left by an earlier run`);
    }
  }

  for (const doc of await findPending(client, ctx, log)) {
    try {
      await handleRequest(client, stateDir, doc, result, log);
    } catch (err) {
      // One bad request must not hold up the ones behind it; it stays pending and is retried next poll.
      result.failed++;
      log(`request ${doc.path} failed, will retry: ${err.message}`);
    }
  }
  return result;
}

async function handleRequest(client, stateDir, doc, result, log) {
  const pick = () => client.updateWrite(doc.path, { status: "picked", pickedAt: new Date() }, { updateTime: doc.updateTime });
  const parsed = parseRequest(doc);

  if (!parsed.ok) {
    // Nothing usable to save. Claim it anyway so it is not retried forever, and tell the hub it existed.
    if (!(await claim(client, pick))) return void result.skipped++;
    appendEvents(stateDir, [{ type: "daemon", text: `a web request could not be read and was marked picked (${parsed.reason}); look at ${JSON.stringify(doc.path).slice(0, 120)} in Firestore` }]);
    result.delivered++;
    return;
  }

  const { itemKey, requestId } = parsed.request;
  const item = (await client.getDoc(`items/${itemKey}`))?.data ?? null;
  const record = saveRequest(stateDir, item, parsed.request);
  markClaiming(record);
  if (!(await claim(client, pick))) {
    clearClaiming(record);
    // Another poller got it, or the player edited it meanwhile (then it is pending again with a new updateTime).
    result.skipped++;
    log(`request ${itemKey}/${requestId} was claimed elsewhere or changed; skipping`);
    return;
  }
  markPicked(record);
  clearClaiming(record);
  if (emitRequest(stateDir, record)) result.delivered++;
  log(`request ${itemKey}/${requestId} from ${record.player} handed to the hub`);
}

async function claim(client, buildWrite) {
  try {
    await client.commit([buildWrite()]);
    return true;
  } catch (err) {
    if (err.isPrecondition) return false;
    throw err;
  }
}
