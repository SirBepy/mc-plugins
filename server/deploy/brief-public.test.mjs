// node --test server/deploy/brief-public.test.mjs
// The public per-player list (players/<key>) that mc.sirbepy.dev/cosmetics/find/ reads. Its one hard
// rule: it never holds an item key, because anyone can type any player name.
import { test } from "node:test";
import assert from "node:assert/strict";
import { createFakeFirestore } from "./brief-fake-firestore.mjs";
import { addVersion, approveItem, newItem, playerKey, syncAllPlayers, updateVersion } from "./brief-ops.mjs";

const spec = { size: 100, h: 0, t: 0, main: "#aa0000", trim: "#ffd700" };

const publicDocs = (fake) => JSON.stringify([...fake.docs.entries()].filter(([p]) => p.startsWith("players/")));

test("playerKey ignores case, a Bedrock dot and spaces", () => {
  assert.equal(playerKey(" ImMijo "), "immijo");
  assert.equal(playerKey(".Bedrock Guy"), "bedrock_guy");
  assert.equal(playerKey(""), "");
  assert.equal(playerKey(undefined), "");
});

test("a new item shows up in its player's public list, and the list never holds the key", async () => {
  const fake = createFakeFirestore();
  const { k } = await newItem(fake.client, { player: "ImMijo", name: "Red helm", spec });
  const pub = fake.get("players/immijo");
  assert.equal(pub.player, "ImMijo");
  assert.deepEqual(pub.items, [{ name: "Red helm", status: "active", version: 0, previewUrl: "", building: false }]);
  assert.ok(!publicDocs(fake).includes(k), "the item key must not be in the public doc");
});

test("the public list follows versions, preview updates and approval, and groups one player's items", async () => {
  const fake = createFakeFirestore();
  const a = await newItem(fake.client, { player: "ImMijo", name: "Helm", spec });
  await newItem(fake.client, { player: "immijo", name: "Chestplate", spec });
  await newItem(fake.client, { player: "Other", name: "Sword", spec });
  await addVersion(fake.client, a.k, { note: "first", previewUrl: "https://x/v1.png", building: true });
  let pub = fake.get("players/immijo");
  assert.deepEqual(pub.items.map((i) => i.name), ["Chestplate", "Helm"]);
  assert.deepEqual(pub.items[1], { name: "Helm", status: "active", version: 1, previewUrl: "https://x/v1.png", building: true });
  await updateVersion(fake.client, a.k, 1, { previewUrl: "https://x/final.png", building: false });
  await approveItem(fake.client, a.k);
  pub = fake.get("players/immijo");
  assert.deepEqual(pub.items[1], { name: "Helm", status: "approved", version: 1, previewUrl: "https://x/final.png", building: false });
  assert.deepEqual(fake.get("players/other").items.map((i) => i.name), ["Sword"]);
  assert.ok(!publicDocs(fake).includes(a.k));
});

test("a failing public-list sync never fails the real write", async () => {
  const fake = createFakeFirestore();
  fake.failCommitFor.add("players/immijo");
  const { k } = await newItem(fake.client, { player: "ImMijo", name: "Red helm", spec });
  assert.ok(fake.get(`items/${k}`));
  assert.equal(fake.get("players/immijo"), undefined);
});

test("syncAllPlayers backfills every player from existing items", async () => {
  const fake = createFakeFirestore();
  fake.seed("items/k1", { name: "Helm", player: "ImMijo", status: "active", currentVersion: 1 });
  fake.seed("items/k1/versions/1", { n: 1, previewUrl: "https://x/a.png", building: false });
  fake.seed("items/k2", { name: "Scythe", player: "CoffieBagSupreme", status: "approved", currentVersion: 0 });
  const out = await syncAllPlayers(fake.client);
  assert.equal(out.length, 2);
  assert.equal(fake.get("players/immijo").items[0].previewUrl, "https://x/a.png");
  assert.equal(fake.get("players/coffiebagsupreme").items[0].status, "approved");
  assert.ok(!publicDocs(fake).includes("k1"));
});
