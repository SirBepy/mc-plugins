#!/usr/bin/env node
// Checks every third-party plugin on the live Space-Node server, and the mods in the client
// modpack, for a newer release. It only reads: it never installs, uploads, deletes or restarts
// anything. Applying an update is a separate, deliberate step (see docs/update-check.md).
//
// Usage: node server/deploy/update-check.mjs [--notify] [--if-due] [--no-pack]
//   (no flags)  print the report and write .for_bepy/update-check/report.{md,json}
//   --notify    also tell the hub chat once per new version (a "updates" event for `wait`, which
//               becomes a message in Joe's feed) and remember it, so tomorrow's run stays quiet
//   --if-due    do nothing if a run finished in the last 20 hours (what the hourly watchdog passes)
//   --no-pack   skip the client modpack
//
// Reads the panel through kinetic.mjs (key from server/secrets.properties, or the file named by
// SPACENODE_SECRETS_FILE). Latest versions come from the Modrinth API; installed ones from the jar
// file name, or from the jar's own plugin.yml when the name carries none (cached per name+size, so a
// jar is downloaded once).

import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import { appendEvents, ensureStateDir } from "./player-claude-events.mjs";
import {
  compareVersions, formatReport, isOwnJar, jarPluginMeta, parseJarName, selectFresh, summarizeFresh, tidyVersion,
} from "./update-check-logic.mjs";

const HERE = dirname(fileURLToPath(import.meta.url));
const REPO = join(HERE, "..", "..");
const OUT = process.env.UPDATE_CHECK_STATE ?? join(REPO, ".for_bepy", "update-check");
const PLAYER_CLAUDE_STATE = process.env.PLAYER_CLAUDE_STATE ?? join(REPO, ".for_bepy", "player-claude");
const MRPACK_INDEX = join(REPO, "client", "mrpack", "modrinth.index.json");
const MC_VERSION = "26.3";
const DUE_AFTER_MS = 20 * 60 * 60_000;
const RETRY_AFTER_MS = 3 * 60 * 60_000;
const SERVER_LOADERS = ["paper", "spigot", "bukkit"];
// Not a secret and not personal: the API asks automated clients to identify themselves.
const USER_AGENT = "claude-smp-update-check/1.0 (github.com/SirBepy/mc-plugins)";

/**
 * Where each third-party jar's releases live. `jar` matches the file name in /plugins. A jar that
 * matches nothing here (and is not one of this repo's own) shows up as "no source configured".
 * `types` is which Modrinth release channels count as "latest": Geyser and Floodgate publish
 * nothing but beta builds.
 */
export const SOURCES = [
  { label: "ViaVersion", jar: /^viaversion-/i, modrinth: "viaversion" },
  { label: "ViaBackwards", jar: /^viabackwards-/i, modrinth: "viabackwards" },
  { label: "AuraSkills", jar: /^auraskills-/i, modrinth: "auraskills" },
  { label: "Bolt", jar: /^bolt-/i, modrinth: "bolt" },
  { label: "Chunky", jar: /^chunky-/i, modrinth: "chunky" },
  { label: "EssentialsX", jar: /^essentialsx-/i, modrinth: "essentialsx" },
  { label: "Geyser", jar: /^geyser/i, modrinth: "geyser", types: ["release", "beta"], snapshotBuilds: true },
  // Modrinth only lists Floodgate for fabric/neoforge, so its own download API is the source.
  { label: "Floodgate", jar: /^floodgate/i, geysermc: "floodgate", snapshotBuilds: true },
  { label: "HuskHomes", jar: /^huskhomes-/i, modrinth: "huskhomes" },
  { label: "QuickShop-Hikari", jar: /^quickshop-hikari-/i, modrinth: "quickshop-hikari" },
  { label: "Towny", jar: /^towny-/i, modrinth: "towny" },
  { label: "VaultUnlocked", jar: /^vaultunlocked-/i, modrinth: "vaultunlocked" },
  { label: "PacketEvents", jar: /^packetevents-/i, modrinth: "packetevents" },
  { label: "Simple Voice Chat", jar: /^voicechat-/i, modrinth: "simple-voice-chat" },
  { label: "PvPManager", jar: /^pvpmanager/i, modrinth: "pvpmanager" },
  { label: "LuckPerms", jar: /^luckperms-/i, modrinth: "luckperms" },
];

const args = new Set(process.argv.slice(2));
const problems = [];

async function modrinth(path, init = {}) {
  const res = await fetch(`https://api.modrinth.com/v2${path}`, {
    ...init,
    headers: { "User-Agent": USER_AGENT, Accept: "application/json", ...(init.body ? { "Content-Type": "application/json" } : {}) },
    signal: AbortSignal.timeout(30_000),
  });
  if (!res.ok) throw new Error(`Modrinth ${path.split("?")[0]} -> ${res.status}`);
  return res.json();
}

const newest = (versions) => versions.sort((a, b) => b.date_published.localeCompare(a.date_published))[0];

/** GeyserMC's download API redirects "latest" to /versions/<version>/builds/<build>. */
async function latestFromGeyserMc(project) {
  const res = await fetch(`https://download.geysermc.org/v2/projects/${project}/versions/latest/builds/latest`, {
    headers: { "User-Agent": USER_AGENT },
    signal: AbortSignal.timeout(30_000),
  });
  if (!res.ok) throw new Error(`download.geysermc.org ${project} -> ${res.status}`);
  const build = await res.json();
  return { version: `${build.version} (b${build.build})`, link: `https://geysermc.org/download?project=${project}`, note: null };
}

/** The newest allowed release for a plugin's source, preferring Modrinth builds tagged for MC_VERSION. */
async function latestForPlugin(source) {
  if (source.geysermc) return latestFromGeyserMc(source.geysermc);
  const types = source.types ?? ["release"];
  const base = `/project/${source.modrinth}/version?loaders=${encodeURIComponent(JSON.stringify(SERVER_LOADERS))}`;
  for (const pinned of [true, false]) {
    const list = await modrinth(pinned ? `${base}&game_versions=${encodeURIComponent(JSON.stringify([MC_VERSION]))}` : base);
    const best = newest(list.filter((v) => types.includes(v.version_type)));
    if (best) {
      return {
        version: best.version_number,
        link: `https://modrinth.com/plugin/${source.modrinth}/version/${best.id}`,
        note: pinned ? null : `newest release is not tagged ${MC_VERSION}`,
      };
    }
  }
  throw new Error(`no ${types.join("/")} version found on Modrinth for ${source.modrinth}`);
}

async function installedVersion(kinetic, id, file, size, cache) {
  const named = parseJarName(file).version;
  if (named) return named;
  const key = `${file}|${size}`;
  if (cache[key] === undefined) {
    const signed = await kinetic.api(`/servers/${id}/files/download?file=${encodeURIComponent(`/plugins/${file}`)}`);
    const res = await fetch(signed.attributes.url, { signal: AbortSignal.timeout(300_000) });
    if (!res.ok) throw new Error(`download ${file} -> ${res.status}`);
    const meta = jarPluginMeta(Buffer.from(await res.arrayBuffer()));
    // A build that never substituted ${version} tells nothing.
    cache[key] = meta?.version && !meta.version.includes("${") ? meta.version : null;
  }
  return cache[key];
}

async function pluginRows(state) {
  const kinetic = await import("./kinetic.mjs");
  const id = await kinetic.serverIdentifier();
  const list = await kinetic.api(`/servers/${id}/files/list?directory=${encodeURIComponent("/plugins")}`);
  const jars = (list.data ?? []).map((e) => e.attributes).filter((a) => a.is_file && /\.jar$/i.test(a.name));
  const rows = [];
  for (const { name: file, size } of jars) {
    if (isOwnJar(file)) continue;
    const source = SOURCES.find((s) => s.jar.test(file));
    const label = source?.label ?? parseJarName(file).name;
    const row = { label, group: "plugin", key: `plugin:${label}`, status: "unknown", current: null, latest: null, link: null, note: null };
    rows.push(row);
    try {
      row.current = await installedVersion(kinetic, id, file, size, state.jars);
      if (!source) {
        row.note = "no update source configured (add it to SOURCES in server/deploy/update-check.mjs)";
        continue;
      }
      const latest = await latestForPlugin(source);
      Object.assign(row, { latest: tidyVersion(latest.version), link: latest.link, note: latest.note });
      const cmp = compareVersions(row.current, latest.version, { ignorePre: source.snapshotBuilds });
      if (cmp === null) row.note = [`could not compare "${row.current}" with "${latest.version}"`, row.note].filter(Boolean).join("; ");
      else row.status = cmp < 0 ? "outdated" : "current";
    } catch (err) {
      row.note = err.message;
      problems.push(`${label}: ${err.message}`);
    }
  }
  return rows;
}

/** The mods in the committed .mrpack index, matched on Modrinth by file hash. Mods that are not on Modrinth (our own) are skipped. */
async function packRows() {
  if (!existsSync(MRPACK_INDEX)) return [];
  const files = JSON.parse(readFileSync(MRPACK_INDEX, "utf8")).files.filter((f) => f.path.startsWith("mods/") && f.hashes?.sha1);
  const hashes = files.map((f) => f.hashes.sha1);
  const body = (extra) => ({ method: "POST", body: JSON.stringify({ hashes, algorithm: "sha1", ...extra }) });
  const installed = await modrinth("/version_files", body({}));
  const latest = await modrinth("/version_files/update", body({ loaders: ["fabric"], game_versions: [MC_VERSION], version_types: ["release"] }));
  const projectIds = [...new Set(Object.values(installed).map((v) => v.project_id))];
  const titles = Object.fromEntries((await modrinth(`/projects?ids=${encodeURIComponent(JSON.stringify(projectIds))}`)).map((p) => [p.id, p]));
  const rows = [];
  for (const hash of hashes) {
    const cur = installed[hash];
    if (!cur) continue;
    const project = titles[cur.project_id];
    const label = project?.title ?? cur.project_id;
    const up = latest[hash];
    const row = { label, group: "pack", key: `pack:${cur.project_id}`, status: "current", current: cur.version_number, latest: up?.version_number ?? cur.version_number, link: null, note: null };
    // Release-only: a hash lookup can still hand back a beta, and a pack pinned to a beta is the author's call.
    if (up && up.id !== cur.id && up.date_published > cur.date_published && up.version_type === "release") {
      row.status = "outdated";
      row.link = `https://modrinth.com/${project?.project_type ?? "mod"}/${project?.slug ?? cur.project_id}/version/${up.id}`;
    }
    rows.push(row);
  }
  return rows;
}

function readJson(file, fallback) {
  try {
    return JSON.parse(readFileSync(file, "utf8"));
  } catch {
    return fallback;
  }
}

async function main() {
  mkdirSync(OUT, { recursive: true });
  const stateFile = join(OUT, "state.json");
  const state = { lastRun: null, notified: {}, jars: {}, ...readJson(stateFile, {}) };
  const since = (iso) => (iso ? Date.now() - Date.parse(iso) : Infinity);
  if (args.has("--if-due") && (since(state.lastRun) < DUE_AFTER_MS || since(state.lastAttempt) < RETRY_AFTER_MS)) return;
  if (args.has("--notify")) {
    // Written before the work, so a run that throws (panel down) backs off instead of retrying every hour.
    state.lastAttempt = new Date().toISOString();
    writeFileSync(stateFile, JSON.stringify(state, null, 2));
  }

  const rows = await pluginRows(state);
  if (!args.has("--no-pack")) {
    try {
      rows.push(...(await packRows()));
    } catch (err) {
      problems.push(`client modpack: ${err.message}`);
    }
  }

  const outdated = rows.filter((r) => r.status === "outdated");
  const { fresh, next } = selectFresh(outdated, state.notified, rows.filter((r) => r.status === "current").map((r) => r.key));
  const freshKeys = new Set(fresh.map((r) => r.key));
  for (const r of rows) r.isNew = freshKeys.has(r.key);

  const checkedAt = new Date().toISOString();
  const report = formatReport(rows, { checkedAt, problems });
  writeFileSync(join(OUT, "report.md"), report);
  writeFileSync(join(OUT, "report.json"), JSON.stringify({ checkedAt, rows, problems }, null, 2));
  console.log(report);

  if (args.has("--notify")) {
    if (fresh.length) {
      ensureStateDir(PLAYER_CLAUDE_STATE);
      appendEvents(PLAYER_CLAUDE_STATE, [{
        type: "updates",
        summary: summarizeFresh(fresh),
        file: join(OUT, "report.md"),
        items: fresh.map((r) => ({ name: r.label, group: r.group, current: r.current, latest: r.latest, link: r.link })),
      }]);
      console.log(`told the hub chat about ${fresh.length} new update${fresh.length === 1 ? "" : "s"}`);
    }
    // Saved only after the event is written, so a crash in between announces again instead of never.
    state.notified = next;
    // Only the scheduled (--notify) path counts as the day's run; a manual look must not delay it.
    state.lastRun = checkedAt;
  }
  writeFileSync(stateFile, JSON.stringify(state, null, 2));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  main().catch((err) => {
    console.error(err.message);
    process.exit(1);
  });
}
