// node --test server/deploy/update-check.test.mjs
// Version compare, jar names, plugin.yml reading and the notify-once dedupe; no panel, no network.
import { test } from "node:test";
import assert from "node:assert/strict";
import { deflateRawSync } from "node:zlib";
import {
  compareVersions, formatReport, isOwnJar, jarPluginMeta, parseJarName, parsePluginYml, parseVersion,
  readZipEntry, selectFresh, summarizeFresh, tidyVersion,
} from "./update-check-logic.mjs";

test("versions compare numerically, not as text", () => {
  assert.equal(compareVersions("5.12.0", "5.13.0"), -1);
  assert.equal(compareVersions("1.5.3", "1.5.120"), -1);
  assert.equal(compareVersions("2.4.1", "2.4.0"), 1);
  assert.equal(compareVersions("2.22.0", "2.22.0"), 0);
});

test("missing trailing parts count as zero", () => {
  assert.equal(compareVersions("4.11", "4.11.2"), -1);
  assert.equal(compareVersions("4.11", "4.11.0"), 0);
});

test("a hash suffix is ignored, a loader decoration never matters", () => {
  assert.equal(compareVersions("4.11-9ed80cc", "4.11.2"), -1);
  assert.equal(compareVersions("5.5.71", "v5.5.95-bukkit"), -1);
  assert.equal(compareVersions("2.14.0", "2.15.1+spigot"), -1);
  assert.equal(compareVersions("2.6.24", "bukkit-2.6.25"), -1);
  assert.equal(compareVersions("2.6.24", "fabric-2.6.24+26.4"), 0);
});

test("a snapshot is older than the release of the same number, unless snapshots are all there is", () => {
  assert.equal(compareVersions("5.13.1-SNAPSHOT+1161", "5.13.1"), -1);
  assert.equal(compareVersions("5.13.1-SNAPSHOT+1161", "5.13.0"), 1);
  assert.equal(compareVersions("2.12.2-SNAPSHOT", "2.12.2 (b1335)"), -1);
  assert.equal(compareVersions("2.12.2-SNAPSHOT", "2.12.2 (b1335)", { ignorePre: true }), 0);
});

test("build numbers order equal versions only when both have one", () => {
  assert.deepEqual(parseVersion("2.2.5-SNAPSHOT (b141-81b65cc)").build, 141);
  assert.equal(compareVersions("2.2.5-SNAPSHOT (b141-81b65cc)", "2.2.5 (b141)", { ignorePre: true }), 0);
  assert.equal(compareVersions("2.2.5-SNAPSHOT (b141-81b65cc)", "2.2.5 (b150)", { ignorePre: true }), -1);
  assert.equal(compareVersions("2.12.2", "2.12.2-b1335"), 0);
  assert.equal(parseVersion("4.11-9ed80cc").build, null);
});

test("a version with no number cannot be compared", () => {
  assert.equal(compareVersions(null, "1.0"), null);
  assert.equal(compareVersions("unknown", "1.0"), null);
});

test("loader decoration is dropped for display", () => {
  assert.equal(tidyVersion("v5.5.95-bukkit"), "5.5.95");
  assert.equal(tidyVersion("bukkit-2.6.25"), "2.6.25");
  assert.equal(tidyVersion("2.15.1+spigot"), "2.15.1");
  assert.equal(tidyVersion("5.13.0"), "5.13.0");
});

test("jar names split into plugin and version", () => {
  assert.deepEqual(parseJarName("ViaVersion-5.12.0.jar"), { name: "ViaVersion", version: "5.12.0" });
  assert.deepEqual(parseJarName("HuskHomes-Paper-4.11-9ed80cc.jar"), { name: "HuskHomes-Paper", version: "4.11-9ed80cc" });
  assert.deepEqual(parseJarName("QuickShop-Hikari-6.3.0.3.jar"), { name: "QuickShop-Hikari", version: "6.3.0.3" });
  assert.deepEqual(parseJarName("Geyser-Spigot.jar"), { name: "Geyser-Spigot", version: null });
  assert.deepEqual(parseJarName("floodgate-spigot.jar"), { name: "floodgate-spigot", version: null });
});

test("this repo's own jars are told apart from third-party ones", () => {
  assert.equal(isOwnJar("tweaks-0.1.0.jar"), true);
  assert.equal(isOwnJar("discordbot-0.1.0.jar"), true);
  assert.equal(isOwnJar("ViaVersion-5.12.0.jar"), false);
  assert.equal(isOwnJar("Geyser-Spigot.jar"), false);
});

test("plugin.yml fields are read, quoted or not", () => {
  const yml = "name: Geyser-Spigot\nversion: '2.12.1-SNAPSHOT'\nmain: org.geysermc.geyser.platform.spigot.GeyserSpigotPlugin\napi-version: 1.13\n";
  assert.deepEqual(parsePluginYml(yml), { name: "Geyser-Spigot", version: "2.12.1-SNAPSHOT", main: "org.geysermc.geyser.platform.spigot.GeyserSpigotPlugin" });
  assert.equal(parsePluginYml('version: "1.0"\r\nname: X').version, "1.0");
});

// A minimal zip writer: one deflated and one stored entry, then a central directory.
function makeZip(entries) {
  const locals = [];
  const central = [];
  let offset = 0;
  for (const { name, data, method } of entries) {
    const raw = Buffer.from(data);
    const body = method === 8 ? deflateRawSync(raw) : raw;
    const nameBuf = Buffer.from(name);
    const local = Buffer.alloc(30);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(method, 8);
    local.writeUInt32LE(body.length, 18);
    local.writeUInt32LE(raw.length, 22);
    local.writeUInt16LE(nameBuf.length, 26);
    locals.push(local, nameBuf, body);
    const cd = Buffer.alloc(46);
    cd.writeUInt32LE(0x02014b50, 0);
    cd.writeUInt16LE(method, 10);
    cd.writeUInt32LE(body.length, 20);
    cd.writeUInt32LE(raw.length, 24);
    cd.writeUInt16LE(nameBuf.length, 28);
    cd.writeUInt32LE(offset, 42);
    central.push(cd, nameBuf);
    offset += 30 + nameBuf.length + body.length;
  }
  const cdBuf = Buffer.concat(central);
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(entries.length, 10);
  eocd.writeUInt32LE(cdBuf.length, 12);
  eocd.writeUInt32LE(offset, 16);
  return Buffer.concat([...locals, cdBuf, eocd]);
}

test("plugin.yml is read out of a jar, deflated or stored", () => {
  const yml = "name: PvPManager\nversion: 4.0.22\nmain: me.chancesd.pvpmanager.PvPManager\n";
  for (const method of [8, 0]) {
    const zip = makeZip([{ name: "META-INF/MANIFEST.MF", data: "x", method: 0 }, { name: "plugin.yml", data: yml, method }]);
    assert.equal(jarPluginMeta(zip).version, "4.0.22");
  }
  assert.equal(readZipEntry(makeZip([{ name: "a.txt", data: "hi", method: 0 }]), "plugin.yml"), null);
  assert.equal(jarPluginMeta(makeZip([{ name: "a.txt", data: "hi", method: 0 }])), null);
  assert.throws(() => readZipEntry(Buffer.from("not a zip"), "plugin.yml"), /not a zip/);
});

test("paper-plugin.yml is the fallback", () => {
  const zip = makeZip([{ name: "paper-plugin.yml", data: "name: A\nversion: 1.2\n", method: 8 }]);
  assert.equal(jarPluginMeta(zip).version, "1.2");
});

const out = (key, latest) => ({ key, latest, label: key, current: "1.0" });

test("a new version is announced once and then stays quiet", () => {
  let memory = {};
  let r = selectFresh([out("plugin:ViaVersion", "5.13.0")], memory);
  assert.deepEqual(r.fresh.map((x) => x.key), ["plugin:ViaVersion"]);
  memory = r.next;
  r = selectFresh([out("plugin:ViaVersion", "5.13.0")], memory);
  assert.deepEqual(r.fresh, []);
});

test("a still newer version of the same plugin is announced again", () => {
  const first = selectFresh([out("plugin:ViaVersion", "5.13.0")], {});
  const r = selectFresh([out("plugin:ViaVersion", "5.13.1")], first.next);
  assert.deepEqual(r.fresh.map((x) => x.latest), ["5.13.1"]);
});

test("only the plugins that are new are announced, and an updated one is forgotten", () => {
  const memory = { "plugin:ViaVersion": "5.13.0", "plugin:Bolt": "1.2.37" };
  const r = selectFresh([out("plugin:ViaVersion", "5.13.0"), out("plugin:Towny", "0.103.3.0")], memory, ["plugin:Bolt"]);
  assert.deepEqual(r.fresh.map((x) => x.key), ["plugin:Towny"]);
  // Bolt was seen up to date, so it is gone from memory and would be announced again if it fell behind later.
  assert.deepEqual(r.next, { "plugin:ViaVersion": "5.13.0", "plugin:Towny": "0.103.3.0" });
  assert.deepEqual(selectFresh([], memory).fresh, []);
});

test("a failed lookup or a skipped group never makes an announced version come back", () => {
  const memory = { "plugin:ViaVersion": "5.13.0", "pack:sodium": "0.9.4" };
  // Neither key is outdated or positively current this run (lookup failed, pack skipped).
  const r = selectFresh([], memory, []);
  assert.deepEqual(r.next, memory);
  assert.deepEqual(selectFresh([out("plugin:ViaVersion", "5.13.0")], r.next, []).fresh, []);
});

test("a hash suffix containing dev or pre is not a pre-release marker", () => {
  assert.equal(parseVersion("4.11-xdevx").pre, false);
  assert.equal(parseVersion("4.11-9ed80cc").pre, false);
  assert.equal(parseVersion("2.0.0-rc1").pre, true);
  assert.equal(parseVersion("2.0.0-dev").pre, true);
  assert.equal(compareVersions("4.11-xdevx", "4.11"), 0);
});

test("the hub summary and the report read cleanly", () => {
  const fresh = [
    { label: "ViaVersion", current: "5.12.0", latest: "5.13.0" },
    { label: "AuraSkills", current: "2.4.0", latest: "2.4.1" },
  ];
  assert.equal(summarizeFresh(fresh), "2 new updates for the live server: ViaVersion: 5.12.0 -> 5.13.0, AuraSkills: 2.4.0 -> 2.4.1");
  assert.match(summarizeFresh(fresh.slice(0, 1)), /^1 new update for/);
  const rows = [
    { label: "ViaVersion", group: "plugin", status: "outdated", current: "5.12.0", latest: "5.13.0", link: "https://modrinth.com/x", isNew: true },
    { label: "Bolt", group: "plugin", status: "current", current: "1.2.37", latest: "1.2.37" },
    { label: "Mystery", group: "plugin", status: "unknown", current: "1.0", note: "no update source configured" },
  ];
  const md = formatReport(rows, { checkedAt: "2026-12-14T00:00:00Z", problems: ["Floodgate: boom"] });
  assert.match(md, /\| ViaVersion \| 5\.12\.0 \| 5\.13\.0 \| https:\/\/modrinth\.com\/x \| new \|/);
  assert.match(md, /Up to date: Bolt 1\.2\.37/);
  assert.match(md, /- Mystery \(installed 1\.0\): no update source configured/);
  assert.match(md, /- Floodgate: boom/);
});
