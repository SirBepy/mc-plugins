// The pure half of update-check.mjs: version parsing and comparison, jar file names, reading
// plugin.yml out of a jar, and the once-per-new-version dedupe. No panel or network access, so
// update-check.test.mjs runs anywhere without server/secrets.properties.

import { inflateRawSync } from "node:zlib";

/**
 * "5.13.1-SNAPSHOT+1161" -> {nums:[5,13,1], pre:true, build:1161}. Takes the first dotted number, so
 * loader decoration on either side ("v5.5.95-bukkit", "fabric-2.6.28+26.4", "2.15.1+spigot") never
 * matters. A trailing "-b1335" or "+1161" is the build number; a hash suffix ("4.11-9ed80cc") is not.
 */
export function parseVersion(raw) {
  const s = String(raw ?? "").trim();
  const m = /(\d+(?:\.\d+)*)/.exec(s);
  if (!m) return null;
  const rest = s.slice(m.index + m[1].length);
  // "-b1335" and "(b141-81b65cc)" are builds, as is a "+1161" ending the string; a bare hash ("-9ed80cc") is not.
  const build = /\bb(\d+)\b/.exec(rest) ?? /\+(\d+)$/.exec(rest);
  return {
    nums: m[1].split(".").map(Number),
    // Whole words only, so a hash suffix like "-xdevx" is not a pre-release marker.
    pre: /(?:^|[^a-z])(?:snapshot|alpha|beta|rc\d*|dev|pre(?:release)?)(?![a-z])/i.test(rest),
    build: build ? Number(build[1]) : null,
  };
}

/**
 * -1 when `a` is older than `b`, 1 when newer, 0 when equal; null when either has no number.
 * `ignorePre` is for projects whose every published build is a "-SNAPSHOT" (Geyser, Floodgate), where
 * the suffix says nothing about stability.
 */
export function compareVersions(a, b, { ignorePre = false } = {}) {
  const x = parseVersion(a);
  const y = parseVersion(b);
  if (!x || !y) return null;
  const len = Math.max(x.nums.length, y.nums.length);
  for (let i = 0; i < len; i++) {
    const d = (x.nums[i] ?? 0) - (y.nums[i] ?? 0);
    if (d !== 0) return d < 0 ? -1 : 1;
  }
  if (!ignorePre && x.pre !== y.pre) return x.pre ? -1 : 1;
  // A build number only orders two versions that both carry one: a bare "2.12.2" says nothing about its build.
  if (x.build !== null && y.build !== null && x.build !== y.build) return x.build < y.build ? -1 : 1;
  return 0;
}

/** Drops loader decoration for display: "v5.5.95-bukkit" -> "5.5.95", "bukkit-2.6.25" -> "2.6.25", "2.15.1+spigot" -> "2.15.1". */
export function tidyVersion(raw) {
  return String(raw)
    .replace(/^(?:v|bukkit-|spigot-|paper-|folia-)/i, "")
    .replace(/[-+](?:bukkit|spigot|paper|folia)$/i, "");
}

/** "HuskHomes-Paper-4.11-9ed80cc.jar" -> {name:"HuskHomes-Paper", version:"4.11-9ed80cc"}; no version in the name -> version null. */
export function parseJarName(file) {
  const base = file.replace(/\.jar$/i, "");
  const m = /^(.*?)[-_]v?(\d+(?:\.\d+)+.*)$/.exec(base);
  return m ? { name: m[1], version: m[2] } : { name: base, version: null };
}

// This repo's own plugin modules all build to "<module>-0.1.0.jar" (lowercase); nothing third-party does.
export function isOwnJar(file) {
  return /^[a-z0-9]+-0\.1\.0\.jar$/.test(file);
}

/** The name/version/main lines of a plugin.yml or paper-plugin.yml. */
export function parsePluginYml(text) {
  const field = (key) => {
    const m = new RegExp(`^${key}:\\s*['"]?([^'"\\r\\n#]+?)['"]?\\s*$`, "m").exec(text);
    return m ? m[1].trim() : null;
  };
  return { name: field("name"), version: field("version"), main: field("main") };
}

/**
 * One entry of a zip held in memory, or null when absent. Reads the central directory at the end of
 * the file, so it needs the whole jar (the panel's download URL ignores Range requests).
 */
export function readZipEntry(buf, entryName) {
  let eocd = -1;
  for (let i = buf.length - 22; i >= Math.max(0, buf.length - 22 - 0xffff); i--) {
    if (buf.readUInt32LE(i) === 0x06054b50) {
      eocd = i;
      break;
    }
  }
  if (eocd === -1) throw new Error("not a zip file (no end-of-central-directory record)");
  const cdSize = buf.readUInt32LE(eocd + 12);
  let pos = buf.readUInt32LE(eocd + 16);
  if (pos === 0xffffffff || cdSize === 0xffffffff) throw new Error("zip64 archives are not supported");
  const end = pos + cdSize;
  while (pos < end) {
    if (buf.readUInt32LE(pos) !== 0x02014b50) throw new Error("corrupt zip central directory");
    const method = buf.readUInt16LE(pos + 10);
    const compSize = buf.readUInt32LE(pos + 20);
    const nameLen = buf.readUInt16LE(pos + 28);
    const extraLen = buf.readUInt16LE(pos + 30);
    const commentLen = buf.readUInt16LE(pos + 32);
    const localOffset = buf.readUInt32LE(pos + 42);
    const name = buf.toString("utf8", pos + 46, pos + 46 + nameLen);
    pos += 46 + nameLen + extraLen + commentLen;
    if (name !== entryName) continue;
    const dataStart = localOffset + 30 + buf.readUInt16LE(localOffset + 26) + buf.readUInt16LE(localOffset + 28);
    const data = buf.subarray(dataStart, dataStart + compSize);
    if (method === 0) return Buffer.from(data);
    if (method === 8) return inflateRawSync(data);
    throw new Error(`unsupported zip compression method ${method}`);
  }
  return null;
}

/** plugin.yml (or paper-plugin.yml) of a jar buffer, parsed; null when the jar has neither. */
export function jarPluginMeta(buf) {
  for (const name of ["plugin.yml", "paper-plugin.yml"]) {
    const entry = readZipEntry(buf, name);
    if (entry) return parsePluginYml(entry.toString("utf8"));
  }
  return null;
}

/**
 * Splits the currently outdated entries into those never announced at this latest version and the
 * memory to store once they have been announced. `outdated` is [{key, latest}], `notified` is
 * {key: latest announced}, `currentKeys` the keys positively seen up to date this run. Only those are
 * forgotten (so a plugin that is updated and later falls behind again is announced again); a key whose
 * lookup failed, or whose group was skipped, keeps its entry, so a flaky API never re-announces.
 */
export function selectFresh(outdated, notified, currentKeys = []) {
  const fresh = outdated.filter((o) => notified?.[o.key] !== o.latest);
  const next = { ...notified };
  for (const key of currentKeys) delete next[key];
  for (const o of outdated) next[o.key] = o.latest;
  return { fresh, next };
}

const row = (r) => `${r.label}: ${r.current} -> ${r.latest}`;

/** The one-line summary the hub reads in its `wait` output. */
export function summarizeFresh(fresh) {
  return `${fresh.length} new update${fresh.length === 1 ? "" : "s"} for the live server: ${fresh.map(row).join(", ")}`;
}

/**
 * The markdown report. `rows` are {label, group ("plugin"|"pack"), status ("outdated"|"current"|
 * "unknown"), current, latest, link, note, isNew}.
 */
export function formatReport(rows, { checkedAt, problems = [] }) {
  const out = [`# Update check ${checkedAt}`, ""];
  const section = (title, group) => {
    const mine = rows.filter((r) => r.group === group);
    if (!mine.length) return;
    const outdated = mine.filter((r) => r.status === "outdated");
    out.push(`## ${title}`, "");
    if (outdated.length) {
      out.push("| Name | Installed | Latest | Changelog | |", "| --- | --- | --- | --- | --- |");
      for (const r of outdated) out.push(`| ${r.label} | ${r.current} | ${r.latest} | ${r.link ?? ""} | ${[r.isNew ? "new" : "", r.note ?? ""].filter(Boolean).join("; ")} |`);
    } else {
      out.push("Everything is up to date.");
    }
    const unknown = mine.filter((r) => r.status === "unknown");
    if (unknown.length) {
      out.push("", "Could not compare:");
      for (const r of unknown) out.push(`- ${r.label} (installed ${r.current ?? "unknown"}): ${r.note ?? "no result"}`);
    }
    out.push("", `Up to date: ${mine.filter((r) => r.status === "current").map((r) => `${r.label} ${r.current}`).join(", ") || "none"}`, "");
  };
  section("Server plugins", "plugin");
  section("Client modpack mods", "pack");
  if (problems.length) out.push("## Problems", "", ...problems.map((p) => `- ${p}`), "");
  return out.join("\n");
}
