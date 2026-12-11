// What the listener writes back to the cosmetic brief: new items, versions, request results, approval.
// Every function takes the Firestore client from brief-firestore.mjs so brief-ops.test.mjs runs on a
// fake. The round cap (ROUND_CAP) lives here, not on the page, so a page bug cannot grant an extra round.
//
// Rounds: v1 is Claude's first build and is free. Every later version must answer a picked request
// (it records builtVersion on that request, so one request makes one version) and counts one round
// (`rounds` on the item); at ROUND_CAP the next one is refused.

import { randomBytes } from "node:crypto";
import { ROUND_CAP, isSafeId } from "./brief-requests.mjs";
import { FirestoreError } from "./brief-firestore.mjs";

export const LINK_BASE = process.env.BRIEF_LINK_BASE || "https://mc.sirbepy.dev/cosmetics/";
export const itemLink = (k) => `${LINK_BASE}?k=${k}`;

const SPEC_KEYS = ["size", "h", "t", "main", "trim"];
// Optional colours (the dark seams between plates, the silk cord, the mask teeth); firestore.rules allows them.
const OPTIONAL_COLORS = ["seam", "cord", "teeth"];
// The page's Approve is checked by firestore.rules against the stored tweaks, so a spec outside these
// ranges (size is a percent: 100, not 1) would make Approve fail with a 403 the player cannot explain.
const SPEC_RANGES = { size: [50, 150], h: [-20, 20], t: [-30, 30] };

/**
 * Which 3D model the page draws for a version (the ids in the site's cosmetics/models/, e.g.
 * samurai-kabuto, samurai-chestplate-shogun). Optional: the page guesses from the item name.
 */
function checkModel(model) {
  need(model === undefined || (typeof model === "string" && /^[a-z0-9-]{1,40}$/.test(model)), "model must be a model id like samurai-kabuto");
}

/** Throws on a spec the page and its rules would reject. Missing keys are allowed (partial specs). */
export function checkSpec(spec) {
  need(spec && typeof spec === "object" && !Array.isArray(spec), "spec must be an object");
  // The rules allow exactly these five keys on tweaks, so an extra one would 403 the player's Approve.
  const allowed = [...SPEC_KEYS, ...OPTIONAL_COLORS];
  for (const key of Object.keys(spec)) need(allowed.includes(key), `spec.${key} is not a spec key (allowed: ${allowed.join(", ")})`);
  for (const [key, [lo, hi]] of Object.entries(SPEC_RANGES)) {
    if (spec[key] === undefined) continue;
    need(Number.isFinite(spec[key]) && spec[key] >= lo && spec[key] <= hi, `spec.${key} must be a number from ${lo} to ${hi} (size is a percent: 100 is normal)`);
  }
  for (const key of ["main", "trim", ...OPTIONAL_COLORS]) {
    if (spec[key] === undefined) continue;
    need(typeof spec[key] === "string" && /^#[0-9a-fA-F]{6}$/.test(spec[key]), `spec.${key} must be a #rrggbb colour`);
  }
}

export class BriefError extends Error {}

/**
 * The id of a player's public lookup doc (players/<key>): lowercase, so any capitalization finds it,
 * and only [a-z0-9_] so a Bedrock ".Name" or "Name With Space" is still a safe document id. The
 * site's find/logic.js has the same function; keep them identical.
 */
export function playerKey(name) {
  return String(name ?? "").trim().toLowerCase().replace(/^\./, "").replace(/[^a-z0-9_]+/g, "_").replace(/^_+|_+$/g, "");
}

/**
 * Rebuilds the public doc players/<key> that mc.sirbepy.dev/cosmetics/find/ reads: one entry per item
 * of that player (name, status, latest version, its preview). It must NEVER carry the item key k or
 * anything derived from it: the doc is readable by anyone who types the name, and k is the only secret
 * guarding an item's edit page. Fields are copied one by one for that reason, not spread.
 * A failure here never fails the write that triggered it (the item already exists; a thrown error
 * would make the listener retry and lose the new key), so it only warns.
 */
export async function syncPlayer(client, player, now = new Date()) {
  const key = playerKey(player);
  if (!key) return { synced: false };
  // Two syncs for one player can overlap (new-item then version); the loser's precondition fails, and
  // a re-run reads the winner's data, so one retry leaves the doc current.
  for (let attempt = 1; attempt <= 2; attempt++) {
    try {
      const mine = (await client.listDocs("items")).filter((d) => playerKey(d.data.player) === key);
      const items = [];
      for (const d of mine) {
        const current = Number.isFinite(d.data.currentVersion) ? d.data.currentVersion : 0;
        const v = current > 0 ? await client.getDoc(`items/${d.id}/versions/${current}`) : null;
        items.push({
          name: String(d.data.name ?? ""), status: d.data.status === "approved" ? "approved" : "active",
          version: current, previewUrl: publicPreviewUrl(v?.data.previewUrl), building: v?.data.building === true,
        });
      }
      items.sort((a, b) => a.name.localeCompare(b.name));
      const existing = await client.getDoc(`players/${key}`);
      await client.commit([client.updateWrite(`players/${key}`, { player: String(player).trim(), items, updatedAt: now }, existing ? { updateTime: existing.updateTime } : { exists: false })]);
      return { synced: true, items: items.length };
    } catch (err) {
      if (attempt === 1 && err instanceof FirestoreError && err.isPrecondition) continue;
      console.error(`warning: public player list for ${player} not updated: ${err.message}`);
      return { synced: false };
    }
  }
}

/**
 * A stored previewUrl is safe to publish only if it cannot carry an edit link: the link is
 * LINK_BASE?k=<secret>, so anything with a k= query or pointing at the builder page is dropped.
 * Different spellings that share a key (".Bob", "Bob", "bob_") share one public list; names are not
 * secret, so that is accepted.
 */
export function publicPreviewUrl(url) {
  if (typeof url !== "string") return "";
  if (/[?&]k=/i.test(url) || url.startsWith(LINK_BASE) || /\/cosmetics\/?(\?|$)/i.test(url)) return "";
  return url;
}

/** syncPlayer for the player who owns item k. Never throws, like syncPlayer. */
async function syncPlayerOfItem(client, k) {
  let player;
  try {
    player = (await client.getDoc(`items/${k}`))?.data.player;
  } catch (err) {
    console.error(`warning: public player list for item ${k} not updated: ${err.message}`);
    return { synced: false };
  }
  return syncPlayer(client, player);
}

/** Rebuilds every player's public doc (first run after the feature shipped, or after a manual fix). */
export async function syncAllPlayers(client) {
  const players = new Map();
  for (const d of await client.listDocs("items")) if (playerKey(d.data.player)) players.set(playerKey(d.data.player), d.data.player);
  const out = [];
  for (const name of players.values()) out.push({ player: name, ...(await syncPlayer(client, name)) });
  return out;
}

const need = (cond, msg) => {
  if (!cond) throw new BriefError(msg);
};

const requireKey = (k) => need(isSafeId(k), `item key ${JSON.stringify(k)} is not a valid key`);

async function loadItem(client, k) {
  requireKey(k);
  const doc = await client.getDoc(`items/${k}`);
  need(doc, `no item ${k}`);
  return doc;
}

/** A new item for a player, with a secret random key. Returns {k, link}. */
export async function newItem(client, { player, name, spec = {}, now = new Date() }) {
  need(typeof player === "string" && player.trim(), "player is required");
  need(typeof name === "string" && name.trim(), "name is required");
  checkSpec(spec);
  // Stored tweaks must be a full spec or empty: the rules validate the stored copy on Approve, and the
  // first full `version --spec` seeds an empty one (see addVersion).
  const stored = SPEC_KEYS.every((key) => spec[key] !== undefined) ? spec : {};
  const k = randomBytes(16).toString("base64url");
  await client.commit([
    client.updateWrite(`items/${k}`, {
      name: name.trim(), player: player.trim(), status: "active", rounds: 0,
      claudeSpec: stored, tweaks: stored, currentVersion: 0, createdAt: now,
    }, { exists: false }),
  ]);
  await syncPlayer(client, player, now);
  return { k, link: itemLink(k) };
}

/**
 * The next version of an item. `requestId` marks it as a round (counts toward the cap); without it
 * the version is a free build such as v1. The version and the item's currentVersion/rounds are one
 * atomic commit, so two builds racing cannot both take the same number.
 * `spec` also becomes the item's claudeSpec: the page shows what Claude's build looks like.
 */
export async function addVersion(client, k, { note = "", previewUrl = "", spec = {}, building = false, requestId = null, model, now = new Date() }) {
  checkSpec(spec);
  checkModel(model);
  const item = await loadItem(client, k);
  need(item.data.status !== "approved", `item ${k} is approved; no more versions`);
  const rounds = Number.isFinite(item.data.rounds) ? item.data.rounds : 0;
  const current = Number.isFinite(item.data.currentVersion) ? item.data.currentVersion : 0;
  const counts = requestId !== null;
  // Only the first build is free. Every later version answers a request, so the cap cannot be skipped
  // by leaving the flag off; a fix to an existing version goes through updateVersion.
  need(counts || current === 0, `version ${current + 1} must answer a player request: pass --request <id> (a fix to an existing version is update-version)`);
  const writes = [];
  if (counts) {
    need(isSafeId(requestId), `request id ${JSON.stringify(requestId)} is not valid`);
    need(rounds < ROUND_CAP, `round cap reached (${rounds}/${ROUND_CAP}): tell the player this item is out of rounds`);
    const req = await client.getDoc(`items/${k}/requests/${requestId}`);
    need(req, `no request ${requestId} on item ${k}`);
    need(req.data.status === "picked", `request is ${req.data.status}, expected picked`);
    need(!Number.isFinite(req.data.builtVersion), `request ${requestId} already produced version ${req.data.builtVersion}`);
    writes.push({ path: `items/${k}/requests/${requestId}`, data: { builtVersion: current + 1 }, pre: { updateTime: req.updateTime } });
  }
  const n = current + 1;
  // The page's rules read the item's stored tweaks on every Approve (it patches status only), so an
  // item made without --spec (tweaks {}) could never be approved: 403 at the last step. The first
  // full spec seeds them; a player's own tweaks are never overwritten.
  const seedTweaks = !SPEC_KEYS.every((key) => item.data.tweaks?.[key] !== undefined) && SPEC_KEYS.every((key) => spec[key] !== undefined);
  await client.commit([
    client.updateWrite(`items/${k}/versions/${n}`, { n, note, previewUrl, spec, building, ...(model ? { model } : {}), createdAt: now }, { exists: false }),
    client.updateWrite(`items/${k}`, { currentVersion: n, claudeSpec: spec, ...(seedTweaks ? { tweaks: spec } : {}), ...(counts ? { rounds: rounds + 1 } : {}) }, { updateTime: item.updateTime }),
    ...writes.map((w) => client.updateWrite(w.path, w.data, w.pre)),
  ]);
  await syncPlayer(client, item.data.player, now);
  return { n, rounds: counts ? rounds + 1 : rounds };
}

/** Patches an existing version, typically previewUrl + building:false once the preview is pushed. */
export async function updateVersion(client, k, n, fields) {
  requireKey(k);
  need(Number.isInteger(n) && n > 0, "version number must be a positive integer");
  const allowed = ["note", "previewUrl", "spec", "building", "model"];
  const patch = Object.fromEntries(Object.entries(fields).filter(([key, v]) => allowed.includes(key) && v !== undefined));
  need(Object.keys(patch).length > 0, `nothing to update (allowed: ${allowed.join(", ")})`);
  if (patch.spec !== undefined) checkSpec(patch.spec);
  need(patch.building === undefined || typeof patch.building === "boolean", "building must be true or false");
  checkModel(patch.model);
  const version = await client.getDoc(`items/${k}/versions/${n}`);
  need(version, `no version ${n} on item ${k}`);
  await client.commit([client.updateWrite(`items/${k}/versions/${n}`, patch, { updateTime: version.updateTime })]);
  await syncPlayerOfItem(client, k);
  return patch;
}

/**
 * Marks a picked request done. A request still pending (never picked) is refused: nobody saw it.
 * The version it produced stops building in the same commit: the page shows "Claude is building" for
 * as long as the flag is set, and a build that is done must never leave it on (a stale flag on v1 made
 * the page say "still building" for finished work).
 */
export async function markDone(client, k, requestId, now = new Date()) {
  requireKey(k);
  need(isSafeId(requestId), `request id ${JSON.stringify(requestId)} is not valid`);
  const req = await client.getDoc(`items/${k}/requests/${requestId}`);
  need(req, `no request ${requestId} on item ${k}`);
  need(req.data.status === "picked", `request is ${req.data.status}, expected picked`);
  const writes = [client.updateWrite(`items/${k}/requests/${requestId}`, { status: "done", doneAt: now }, { updateTime: req.updateTime })];
  if (Number.isInteger(req.data.builtVersion)) {
    const version = await client.getDoc(`items/${k}/versions/${req.data.builtVersion}`);
    if (version?.data.building) writes.push(client.updateWrite(`items/${k}/versions/${req.data.builtVersion}`, { building: false }, { updateTime: version.updateTime }));
  }
  await client.commit(writes);
  if (writes.length > 1) await syncPlayerOfItem(client, k);
}

/** The player approved the look: the item stops taking versions. */
export async function approveItem(client, k) {
  const item = await loadItem(client, k);
  await client.commit([client.updateWrite(`items/${k}`, { status: "approved" }, { updateTime: item.updateTime })]);
  await syncPlayer(client, item.data.player);
}

/** The item with its versions, for the listener to read before building. */
export async function showItem(client, k) {
  const item = await loadItem(client, k);
  const versions = (await client.listDocs(`items/${k}/versions`)).map((v) => v.data).sort((a, b) => a.n - b.n);
  return { k, link: itemLink(k), ...item.data, versions };
}
