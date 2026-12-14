#!/usr/bin/env node
// Keeps Player Claude on without anyone asking. Windows Task Scheduler runs this at logon and
// hourly (player-claude-autostart.ps1 installs the task; the interval is Joe's call, 2026-12-02):
// it restarts a dead or hung daemon and raises a Windows notification when that restart fails, or
// when no listener chat is armed. It cannot arm a chat itself (only Conductor can);
// docs/player-claude.md "Staying on" says what does.
//
// Usage: node server/deploy/player-claude-watchdog.mjs [--repo <checkout>]
// <state dir>/watchdog.off turns it off.

import { spawn, spawnSync } from "node:child_process";
import { appendFileSync, existsSync, openSync } from "node:fs";
import { homedir } from "node:os";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import {
  daemonHealth, ensureStateDir, listenerAlertStep, listenerHealth, readJsonOrNull, writeJson,
} from "./player-claude-events.mjs";
import { hasCredentials } from "./brief-firestore.mjs";

const HERE = dirname(fileURLToPath(import.meta.url));
const args = process.argv.slice(2);
const repoFlag = args.indexOf("--repo");
const REPO = repoFlag === -1 ? join(HERE, "..", "..") : resolve(args[repoFlag + 1]);
const STATE = process.env.PLAYER_CLAUDE_STATE ?? join(REPO, ".for_bepy", "player-claude");
const DAEMON_ARGS = ["server/deploy/player-claude.mjs", "daemon"];
const BRIEF_ARGS = ["server/deploy/brief-watch.mjs", "daemon"];
const SUPERVISOR = join(homedir(), ".claude", "skills", "supervised-run", "sv.ps1");
// The daemon writes its first heartbeat after one panel request.
const START_WAIT_MS = 45_000;

const MESSAGES = {
  daemon: ["Player Claude daemon is down", "Restarting it failed. /shenron and /claude go nowhere. Log: .for_bepy/player-claude/watchdog.log"],
  brief: ["Cosmetic brief poller is down", "Web requests from the cosmetic page are not arriving. Restarting it failed. Log: .for_bepy/player-claude/watchdog.log"],
  listener: ["Player Claude listener is not armed", "Nobody is answering /shenron or /claude. Open the listener chat in Conductor and send: arm the listener"],
};

const log = (msg) => appendFileSync(join(STATE, "watchdog.log"), `${new Date().toISOString()} ${msg}\n`);
const sleep = (ms) => new Promise((done) => setTimeout(done, ms));

function isAlive(pid) {
  try {
    process.kill(pid, 0);
    return true;
  } catch {
    return false;
  }
}

function daemonAlive() {
  const d = readJsonOrNull(join(STATE, "daemon.json"));
  return daemonHealth(d, Date.now()).ok && isAlive(d.pid);
}

function powershell(argv) {
  return spawnSync("powershell.exe", ["-NoProfile", "-ExecutionPolicy", "Bypass", ...argv], {
    encoding: "utf8", timeout: 60_000, windowsHide: true,
  });
}

const firstLine = (r) => (r.stderr || r.stdout || r.error?.message || "").trim().split("\n")[0];

/** Server Supervisor first, so the daemon shows in its dashboard with logs; a bare process if it is not there. */
function startDaemon(args = DAEMON_ARGS, label = "daemon") {
  if (existsSync(SUPERVISOR)) {
    const r = powershell(["-File", SUPERVISOR, "ensure", "-Project", "mc_plugins_tag", "-Root", REPO, "-Cmd", `node ${args.join(" ")}`, "-NoDynamicPort", "-Restart"]);
    if (r.status === 0) {
      log(`${label} started through Server Supervisor: ${r.stdout.trim()}`);
      return;
    }
    log(`Server Supervisor start failed: ${firstLine(r)}`);
  }
  const out = openSync(join(STATE, `${label}-fallback.log`), "a");
  const child = spawn(process.execPath, args, { cwd: REPO, detached: true, stdio: ["ignore", out, out], windowsHide: true });
  // Unhandled, a failed spawn would kill this pass before it could notify.
  child.on("error", (err) => log(`${label} spawn failed: ${err.message}`));
  child.unref();
  log(`${label} started without a supervisor, pid ${child.pid}`);
}

function notify(part) {
  const [title, body] = MESSAGES[part];
  const r = powershell(["-File", join(HERE, "player-claude-toast.ps1"), "-Title", title, "-Body", body]);
  log(r.status === 0 ? `notified: ${title}` : `notification failed (${title}): ${firstLine(r)}`);
}

async function checkDaemon() {
  if (daemonAlive()) return;
  log("daemon is not running; starting it");
  startDaemon();
  for (const end = Date.now() + START_WAIT_MS; Date.now() < end; ) {
    await sleep(1000);
    if (daemonAlive()) {
      log(`daemon is back, pid ${readJsonOrNull(join(STATE, "daemon.json")).pid}`);
      return;
    }
  }
  notify("daemon");
}

// The brief poller (web requests from the cosmetic page) runs only where its Firebase key file is.
// No key: nothing to restart and nothing to say.
async function checkBriefWatch() {
  if (!hasCredentials()) return;
  const alive = () => {
    const d = readJsonOrNull(join(STATE, "brief-watch.json"));
    return daemonHealth(d, Date.now()).ok && isAlive(d.pid);
  };
  if (alive()) return;
  log("brief watcher is not running; starting it");
  startDaemon(BRIEF_ARGS, "brief-watch");
  for (const end = Date.now() + START_WAIT_MS; Date.now() < end; ) {
    await sleep(1000);
    if (alive()) {
      log("brief watcher is back");
      return;
    }
  }
  notify("brief");
}

// The daily third-party plugin/mod version check. update-check.mjs --if-due does nothing unless 20h
// passed since its last notified run, so calling it on every hourly pass is cheap. A failure only
// gets logged: a missed day is caught by the next pass, and it is not worth a toast.
function checkUpdates() {
  if (existsSync(join(STATE, "update-check.off")) || !existsSync(join(REPO, "server", "secrets.properties"))) return;
  const r = spawnSync(process.execPath, ["server/deploy/update-check.mjs", "--notify", "--if-due"], {
    cwd: REPO, encoding: "utf8", timeout: 10 * 60_000, windowsHide: true,
  });
  if (r.status !== 0) log(`update check failed: ${firstLine(r)}`);
  else if (/told the hub chat/.test(r.stdout)) log(r.stdout.match(/told the hub chat.*/)[0]);
}

function checkListener() {
  const waiter = readJsonOrNull(join(STATE, "waiter.json"));
  const health = listenerHealth(waiter, Date.now());
  const memory = join(STATE, "watchdog.json");
  const { next, notify: due } = listenerAlertStep(readJsonOrNull(memory), Date.now(), waiter);
  writeJson(memory, next);
  if (!health.ok) log(`listener not armed: ${health.reason}`);
  if (due) notify("listener");
}

ensureStateDir(STATE);
if (!existsSync(join(STATE, "watchdog.off"))) {
  try {
    // A restart that throws is a failed restart, and must not hide the listener check either.
    await checkDaemon().catch((err) => {
      log(`daemon check failed: ${err.stack}`);
      notify("daemon");
    });
    await checkBriefWatch().catch((err) => {
      log(`brief watcher check failed: ${err.stack}`);
      notify("brief");
    });
    checkListener();
    checkUpdates();
  } catch (err) {
    log(`watchdog pass failed: ${err.stack}`);
    process.exit(1);
  }
}
