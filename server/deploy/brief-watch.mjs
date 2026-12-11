#!/usr/bin/env node
// Wakes the Player Claude listener when a player sends a request from the cosmetic brief page.
// A plain poller, no model calls: every BRIEF_POLL_MS (default 25 s) it asks Firestore for requests
// with status "pending" (one cheap query), claims and saves each one, and appends a "brief" event to
// the same hub-events.jsonl the Player Claude daemon writes. The listener's existing
// `player-claude.mjs wait` prints it as a BRIEF line, so the listener needs no polling of its own.
// docs/player-claude.md "Web requests" is the runbook.
//
// Usage: node server/deploy/brief-watch.mjs <subcommand>
//   daemon   poll forever (run it supervised, the watchdog starts it when the key file exists)
//   once     one poll, print what it did (for a manual check)
//   status   heartbeat and key file
// Needs the Firebase service-account key, see brief-firestore.mjs. State dir: as player-claude.mjs.

import { join, dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { daemonHealth, ensureStateDir, readJsonOrNull, writeJson, appendEvents } from "./player-claude-events.mjs";
import { clientFromKeyFile, hasCredentials, keyFilePath } from "./brief-firestore.mjs";
import { pollOnce } from "./brief-poll.mjs";

const REPO = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const STATE = process.env.PLAYER_CLAUDE_STATE ?? join(REPO, ".for_bepy", "player-claude");
const BEAT_FILE = join(STATE, "brief-watch.json");
const POLL_MS = Number(process.env.BRIEF_POLL_MS) || 25_000;
const BACKOFF_MAX_MS = 5 * 60_000;
// A Firestore outage or a revoked key is worth one note to the listener, not one per poll.
const ALERT_AFTER_MS = 10 * 60_000;

const log = (msg) => console.log(`${new Date().toISOString()} ${msg}`);
const sleep = (ms) => new Promise((done) => setTimeout(done, ms));
const isAlive = (pid) => {
  try {
    process.kill(pid, 0);
    return true;
  } catch {
    return false;
  }
};

async function daemon() {
  ensureStateDir(STATE);
  const running = readJsonOrNull(BEAT_FILE);
  if (running && running.pid !== process.pid && daemonHealth(running, Date.now()).ok && isAlive(running.pid)) {
    console.error(`brief watcher already running as pid ${running.pid}`);
    process.exit(1);
  }
  const client = clientFromKeyFile();
  const since = new Date().toISOString();
  const beat = (extra = {}) => writeJson(BEAT_FILE, { pid: process.pid, heartbeatAt: new Date().toISOString(), since, ...extra });
  beat();

  setInterval(() => {
    // A second copy (the watchdog racing a hung one) leaves as soon as it no longer owns the file.
    const owner = readJsonOrNull(BEAT_FILE);
    if (owner && owner.pid !== process.pid) {
      log(`brief watcher pid ${owner.pid} took over; exiting`);
      process.exit(0);
    }
    beat();
  }, 15_000);

  const ctx = { polls: 0 };
  let failingSince = null;
  let alerted = false;
  let delay = POLL_MS;
  for (;;) {
    try {
      const r = await pollOnce({ client, stateDir: STATE, ctx, log });
      if (r.delivered || r.skipped || r.failed) log(`poll: ${r.delivered} delivered, ${r.skipped} skipped, ${r.failed} failed`);
      failingSince = null;
      alerted = false;
      delay = POLL_MS;
    } catch (err) {
      failingSince ??= Date.now();
      log(`poll failed: ${err.message}`);
      delay = Math.min(Math.max(delay * 2, POLL_MS), BACKOFF_MAX_MS);
      if (!alerted && Date.now() - failingSince > ALERT_AFTER_MS) {
        alerted = true;
        appendEvents(STATE, [{ type: "daemon", text: `the brief poller has failed for 10+ minutes, web requests are not arriving (${err.message.slice(0, 200)})` }]);
      }
    }
    await sleep(delay);
  }
}

async function once() {
  ensureStateDir(STATE);
  const r = await pollOnce({ client: clientFromKeyFile(), stateDir: STATE, log });
  console.log(JSON.stringify(r));
}

function status() {
  ensureStateDir(STATE);
  const d = readJsonOrNull(BEAT_FILE);
  const health = daemonHealth(d, Date.now());
  console.log(`key file: ${keyFilePath()} (${hasCredentials() ? "found" : "MISSING"})`);
  console.log(health.ok && isAlive(d.pid) ? `brief watcher: pid ${d.pid}, up since ${d.since}` : `brief watcher: ${health.ok ? "pid gone" : health.reason}`);
}

const sub = process.argv[2];
try {
  if (sub === "daemon") await daemon();
  else if (sub === "once") await once();
  else if (sub === "status") status();
  else {
    console.error("usage: node server/deploy/brief-watch.mjs daemon|once|status");
    process.exit(1);
  }
} catch (err) {
  console.error(err.message);
  process.exit(1);
}
