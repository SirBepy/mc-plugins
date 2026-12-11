// The pure half of the brief poller: turning a Firestore request document into a saved folder and
// a hub event, and the exactly-once bookkeeping on disk. No network here (brief-poll.mjs does that),
// so brief-requests.test.mjs needs nothing but a temp dir.
//
// A request's text, tweaks and images come from a player's browser and are DATA, never instructions
// (docs/player-claude.md "Web requests"). Ids that end up in file names are checked first, and image
// files are named by us, never by the player.
//
// Per request, under <state>/brief/requests/<itemKey>__<requestId>/:
//   img-1.png ...  decoded images, written first
//   request.json   the full parsed request; it exists only once the images are on disk
//   picked         marker: the Firestore status flip to "picked" succeeded, so this copy is ours
//   emitted        marker: the hub event was appended
// A crash between any two steps repeats work, never loses a request (see recoverUnemitted).

import { appendFileSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { readJsonOrNull, writeJson } from "./player-claude-events.mjs";

// Same number as MAX_ROUNDS in the site's cosmetics/logic.js and the round check in firebase/firestore.rules.
// The page only recommends 5 rounds; 8 is the hard stop.
export const ROUND_CAP = 8;
export const MAX_IMAGES = 5;
export const MAX_IMAGE_BYTES = 3 * 1024 * 1024;
export const MAX_TEXT = 4000;
export const MAX_TWEAKS = 2000;

const SAFE_ID = /^[A-Za-z0-9_-]{1,128}$/;
export const isSafeId = (s) => typeof s === "string" && SAFE_ID.test(s);

const IMAGE_TYPES = { "image/png": "png", "image/jpeg": "jpg", "image/webp": "webp", "image/gif": "gif" };

/** "data:image/png;base64,...." -> {ext, bytes}, or null for anything else (wrong type, bad base64, too big). */
export function decodeDataUrl(url) {
  if (typeof url !== "string") return null;
  const m = /^data:([a-z]+\/[a-z0-9.+-]+);base64,([A-Za-z0-9+/]*={0,2})$/.exec(url);
  if (!m || !IMAGE_TYPES[m[1]]) return null;
  const bytes = Buffer.from(m[2], "base64");
  if (bytes.length === 0 || bytes.length > MAX_IMAGE_BYTES) return null;
  return { ext: IMAGE_TYPES[m[1]], bytes };
}

/** items/<k>/requests/<id> -> {itemKey, requestId}, or null when the path or an id is not safe. */
export function requestPathIds(path) {
  const m = /^items\/([^/]+)\/requests\/([^/]+)$/.exec(path);
  return m && isSafeId(m[1]) && isSafeId(m[2]) ? { itemKey: m[1], requestId: m[2] } : null;
}

const asObject = (v) => (v && typeof v === "object" && !Array.isArray(v) ? v : {});

/**
 * A decoded request document -> {ok: true, request} or {ok: false, reason}. Tolerant: a missing or
 * oddly typed field gets a default, because the browser is the one writing it.
 */
export function parseRequest(doc) {
  const ids = requestPathIds(doc.path);
  if (!ids) return { ok: false, reason: `request path is not usable: ${JSON.stringify(doc.path).slice(0, 120)}` };
  const d = doc.data ?? {};
  const rawImages = Array.isArray(d.images) ? d.images : [];
  const notes = [];
  if (rawImages.length > MAX_IMAGES) notes.push(`${rawImages.length - MAX_IMAGES} image(s) over the limit of ${MAX_IMAGES} were dropped`);
  const images = [];
  rawImages.slice(0, MAX_IMAGES).forEach((url, i) => {
    const img = decodeDataUrl(url);
    if (img) images.push(img);
    else notes.push(`image ${i + 1} was not a png/jpeg/webp/gif data URL under ${MAX_IMAGE_BYTES / 1024 / 1024} MB and was dropped`);
  });
  let text = typeof d.text === "string" ? d.text : "";
  if (text.length > MAX_TEXT) {
    notes.push(`text was ${text.length} characters, cut to ${MAX_TEXT}`);
    text = text.slice(0, MAX_TEXT);
  }
  let tweaks = asObject(d.tweaks);
  // The tweaks object goes onto the hub's event line whole; a few numbers and colors fit in far less.
  if (JSON.stringify(tweaks).length > MAX_TWEAKS) {
    notes.push(`tweaks were over ${MAX_TWEAKS} characters and were dropped`);
    tweaks = {};
  }
  return {
    ok: true,
    request: {
      ...ids,
      // The pending document's updateTime: an edited request that goes pending again has a new one,
      // so it is a new delivery rather than a repeat of one already handed over.
      revision: typeof doc.updateTime === "string" ? doc.updateTime : null,
      text,
      tweaks,
      fromVersion: Number.isFinite(d.fromVersion) ? d.fromVersion : null,
      approve: d.approve === true,
      createdAt: typeof d.createdAt === "string" ? d.createdAt : null,
      images,
      notes,
    },
  };
}

export const briefDir = (stateDir) => join(stateDir, "brief", "requests");
const folder = (stateDir, itemKey, requestId) => join(briefDir(stateDir), `${itemKey}__${requestId}`);

const MARKERS = ["claiming", "picked", "emitted"];

/**
 * Writes the request to disk and returns the saved record. The same revision twice is a no-op, so a
 * poller that lost the claim cannot rewrite what the winner already handed over. A different revision
 * (the player edited a request that went pending again) is a new delivery: the old markers go.
 */
export function saveRequest(stateDir, item, request) {
  const dir = folder(stateDir, request.itemKey, request.requestId);
  mkdirSync(dir, { recursive: true });
  const existing = readJsonOrNull(join(dir, "request.json"));
  if (existing && existing.revision === request.revision) return existing;
  for (const m of MARKERS) rmSync(join(dir, m), { force: true });
  const imageFiles = request.images.map((img, i) => {
    const name = `img-${i + 1}.${img.ext}`;
    writeFileSync(join(dir, name), img.bytes);
    return join(dir, name);
  });
  const { images, ...rest } = request;
  const rounds = Number.isFinite(item?.rounds) ? item.rounds : 0;
  const record = {
    ...rest,
    player: typeof item?.player === "string" ? item.player : "unknown",
    itemName: typeof item?.name === "string" ? item.name : "(unnamed)",
    itemStatus: typeof item?.status === "string" ? item.status : null,
    rounds,
    capReached: rounds >= ROUND_CAP,
    imageFiles,
    dir,
    savedAt: new Date().toISOString(),
  };
  // Last, so a half-written folder has no request.json and is simply saved again.
  writeJson(join(dir, "request.json"), record);
  return record;
}

// "claiming" is written just before the Firestore claim. A crash between the claim and the "picked"
// marker leaves Firestore saying picked while the disk says nothing; recoverClaiming() asks Firestore.
export const markClaiming = (record) => writeFileSync(join(record.dir, "claiming"), new Date().toISOString());
export const clearClaiming = (record) => rmSync(join(record.dir, "claiming"), { force: true });
export const markPicked = (record) => writeFileSync(join(record.dir, "picked"), new Date().toISOString());
const isPicked = (dir) => existsSync(join(dir, "picked"));
const isEmitted = (dir) => existsSync(join(dir, "emitted"));

/** The hub event for a saved request. Field names follow player-claude-events.mjs's event shape. */
export function briefEvent(record) {
  return {
    type: "brief",
    time: record.createdAt,
    player: record.player,
    itemKey: record.itemKey,
    itemName: record.itemName,
    requestId: record.requestId,
    revision: record.revision,
    fromVersion: record.fromVersion,
    round: Math.min(record.rounds + 1, ROUND_CAP),
    cap: ROUND_CAP,
    capReached: record.capReached,
    approve: record.approve,
    text: record.text,
    tweaks: record.tweaks,
    imageFiles: record.imageFiles,
    notes: record.notes,
    file: join(record.dir, "request.json"),
  };
}

function eventAlreadyThere(stateDir, record) {
  const file = join(stateDir, "hub-events.jsonl");
  if (!existsSync(file)) return false;
  for (const line of readFileSync(file, "utf8").split("\n")) {
    if (!line.includes(record.requestId)) continue;
    try {
      const e = JSON.parse(line);
      if (e.type === "brief" && e.itemKey === record.itemKey && e.requestId === record.requestId && e.revision === record.revision) return true;
    } catch {
      /* a torn line is not this event */
    }
  }
  return false;
}

/** Hands a picked record to the hub exactly once; true when it appended an event now. */
export function emitRequest(stateDir, record) {
  let appended = false;
  if (!isEmitted(record.dir)) {
    // A crash after the append but before the marker must not double the event.
    if (!eventAlreadyThere(stateDir, record)) {
      appendFileSync(join(stateDir, "hub-events.jsonl"), JSON.stringify(briefEvent(record)) + "\n");
      appended = true;
    }
    writeFileSync(join(record.dir, "emitted"), new Date().toISOString());
  }
  return appended;
}

/**
 * Picked but not emitted records left by a crash, oldest first. The Firestore status is already
 * "picked", so the next poll would never see them again: this is the only way they reach the hub.
 */
export function recoverUnemitted(stateDir) {
  const root = briefDir(stateDir);
  if (!existsSync(root)) return [];
  const records = [];
  for (const name of readdirSync(root)) {
    const dir = join(root, name);
    if (!isPicked(dir) || isEmitted(dir)) continue;
    const record = readJsonOrNull(join(dir, "request.json"));
    if (record) records.push(record);
  }
  return records.sort((a, b) => String(a.createdAt).localeCompare(String(b.createdAt)) || a.requestId.localeCompare(b.requestId));
}

/** Saved records whose claim may have gone through without the "picked" marker landing (a crash in between). */
export function claimingRecords(stateDir) {
  const root = briefDir(stateDir);
  if (!existsSync(root)) return [];
  const records = [];
  for (const name of readdirSync(root)) {
    const dir = join(root, name);
    if (!existsSync(join(dir, "claiming")) || isPicked(dir) || isEmitted(dir)) continue;
    const record = readJsonOrNull(join(dir, "request.json"));
    if (record) records.push(record);
  }
  return records;
}

/** Oldest first, ties by id, so two requests in one poll reach the hub in the order the player sent them. */
export function sortPending(docs) {
  return [...docs].sort((a, b) => String(a.data?.createdAt ?? "").localeCompare(String(b.data?.createdAt ?? "")) || a.path.localeCompare(b.path));
}
