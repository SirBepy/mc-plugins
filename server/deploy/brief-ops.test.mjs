// node --test server/deploy/brief-ops.test.mjs
// The listener's write-back helpers and the Firestore client's wire handling, on the in-memory fake.
import { test } from "node:test";
import assert from "node:assert/strict";
import { createVerify, generateKeyPairSync } from "node:crypto";
import { createFakeFirestore } from "./brief-fake-firestore.mjs";
import { BriefError, addVersion, approveItem, markDone, newItem, showItem, updateVersion } from "./brief-ops.mjs";
import { ROUND_CAP } from "./brief-requests.mjs";
import { FirestoreError, createClient, signAssertion, tokenSource } from "./brief-firestore.mjs";

const spec = { size: 100, h: 0, t: 0, main: "#aa0000", trim: "#ffd700" };

async function withItem(over = {}) {
  const fake = createFakeFirestore();
  fake.seed("items/k1", { name: "Helm", player: "ImMijo", status: "active", rounds: 0, currentVersion: 0, ...over });
  return fake;
}

test("a new item gets a secret key, the starting spec and a link", async () => {
  const fake = createFakeFirestore();
  const { k, link } = await newItem(fake.client, { player: "ImMijo", name: "Red helm", spec });
  assert.match(k, /^[A-Za-z0-9_-]{22}$/);
  assert.equal(link, `https://mc.sirbepy.dev/cosmetics/?k=${k}`);
  const item = fake.get(`items/${k}`);
  assert.deepEqual([item.player, item.name, item.status, item.rounds, item.currentVersion], ["ImMijo", "Red helm", "active", 0, 0]);
  assert.deepEqual(item.claudeSpec, spec);
  assert.deepEqual(item.tweaks, spec);
  assert.ok(item.createdAt);
  await assert.rejects(newItem(fake.client, { player: "", name: "x" }), BriefError);
});

const seedPicked = (fake, id, extra = {}) => fake.seed(`items/k1/requests/${id}`, { text: "t", status: "picked", pickedAt: new Date(), ...extra });

test("the first version is free; a version built from a request counts one round", async () => {
  const fake = await withItem();
  seedPicked(fake, "r1");
  assert.deepEqual(await addVersion(fake.client, "k1", { note: "first", previewUrl: "https://x/1", spec }), { n: 1, rounds: 0 });
  assert.deepEqual(await addVersion(fake.client, "k1", { note: "bigger", spec: { ...spec, size: 120 }, building: true, requestId: "r1" }), { n: 2, rounds: 1 });
  const item = fake.get("items/k1");
  assert.deepEqual([item.currentVersion, item.rounds, item.claudeSpec.size], [2, 1, 120]);
  const v2 = fake.get("items/k1/versions/2");
  assert.deepEqual([v2.n, v2.note, v2.building, v2.previewUrl], [2, "bigger", true, ""]);
  assert.equal(fake.get("items/k1/requests/r1").builtVersion, 2);
});

test("an item made without a spec gets its tweaks from the first full spec, so Approve passes the page rules", async () => {
  const fake = await withItem({ tweaks: {}, claudeSpec: {} });
  await addVersion(fake.client, "k1", { note: "first", spec });
  assert.deepEqual(fake.get("items/k1").tweaks, spec);
  // A player's own tweaks are never overwritten by a later build.
  const mine = { ...spec, size: 140 };
  const kept = await withItem({ tweaks: mine, currentVersion: 1 });
  seedPicked(kept, "r1");
  await addVersion(kept.client, "k1", { note: "next", spec, requestId: "r1" });
  assert.deepEqual(kept.get("items/k1").tweaks, mine);
  // A partial spec cannot seed tweaks the rules would reject anyway.
  const partial = await withItem({ tweaks: {} });
  await addVersion(partial.client, "k1", { note: "first", spec: { size: 100 } });
  assert.deepEqual(partial.get("items/k1").tweaks, {});
});

test("a round past the cap is refused and nothing is written", async () => {
  const fake = await withItem({ rounds: ROUND_CAP, currentVersion: ROUND_CAP + 1 });
  seedPicked(fake, "r9");
  await assert.rejects(addVersion(fake.client, "k1", { note: "more", requestId: "r9" }), /round cap reached/);
  assert.equal(fake.get(`items/k1/versions/${ROUND_CAP + 2}`), undefined);
  assert.equal(fake.get("items/k1").currentVersion, ROUND_CAP + 1);
  assert.equal(fake.get("items/k1/requests/r9").builtVersion, undefined);
});

test("the cap cannot be skipped by leaving the request off, or by reusing or faking a request", async () => {
  const fake = await withItem({ rounds: ROUND_CAP, currentVersion: ROUND_CAP + 1 });
  await assert.rejects(addVersion(fake.client, "k1", { note: "free" }), /must answer a player request/);
  await assert.rejects(addVersion(fake.client, "k1", { note: "x", requestId: "ghost" }), /round cap reached|no request/);
  const open = await withItem({ rounds: 1, currentVersion: 2 });
  seedPicked(open, "r1");
  seedPicked(open, "pend", { status: "pending" });
  await addVersion(open.client, "k1", { note: "a", requestId: "r1" });
  await assert.rejects(addVersion(open.client, "k1", { note: "b", requestId: "r1" }), /already produced version 3/);
  await assert.rejects(addVersion(open.client, "k1", { note: "c", requestId: "pend" }), /expected picked/);
  await assert.rejects(addVersion(open.client, "k1", { note: "d", requestId: "nope" }), /no request nope/);
  assert.equal(open.get("items/k1").currentVersion, 3);
  assert.equal(open.get("items/k1").rounds, 2);
});

test("an approved item takes no more versions", async () => {
  const fake = await withItem();
  await approveItem(fake.client, "k1");
  assert.equal(fake.get("items/k1").status, "approved");
  await assert.rejects(addVersion(fake.client, "k1", { note: "x" }), /approved/);
});

test("two builds racing for the same version number: one wins, the other fails and writes nothing", async () => {
  const fake = await withItem();
  seedPicked(fake, "r1");
  seedPicked(fake, "r2");
  const results = await Promise.allSettled([
    addVersion(fake.client, "k1", { note: "a", requestId: "r1" }),
    addVersion(fake.client, "k1", { note: "b", requestId: "r2" }),
  ]);
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1);
  const lost = results.find((r) => r.status === "rejected");
  assert.ok(lost.reason instanceof FirestoreError && lost.reason.isPrecondition);
  assert.deepEqual([fake.get("items/k1").currentVersion, fake.get("items/k1").rounds], [1, 1]);
});

test("update-version patches only what it is given", async () => {
  const fake = await withItem();
  await addVersion(fake.client, "k1", { note: "n", building: true });
  await updateVersion(fake.client, "k1", 1, { previewUrl: "https://x/p.png", building: false });
  const v = fake.get("items/k1/versions/1");
  assert.deepEqual([v.note, v.previewUrl, v.building], ["n", "https://x/p.png", false]);
  await assert.rejects(updateVersion(fake.client, "k1", 1, {}), /nothing to update/);
  await assert.rejects(updateVersion(fake.client, "k1", 9, { note: "x" }), /no version 9/);
});

test("done only closes a request that was picked", async () => {
  const fake = await withItem();
  fake.seed("items/k1/requests/r1", { text: "t", status: "pending" });
  await assert.rejects(markDone(fake.client, "k1", "r1"), /expected picked/);
  fake.seed("items/k1/requests/r1", { text: "t", status: "picked" });
  await markDone(fake.client, "k1", "r1");
  assert.equal(fake.get("items/k1/requests/r1").status, "done");
  assert.equal(fake.get("items/k1/requests/r1").text, "t");
});

test("done also clears the building flag of the version the request produced", async () => {
  const fake = await withItem({ currentVersion: 2 });
  fake.seed("items/k1/versions/2", { n: 2, building: true });
  fake.seed("items/k1/requests/r1", { text: "t", status: "picked", builtVersion: 2 });
  await markDone(fake.client, "k1", "r1");
  assert.equal(fake.get("items/k1/versions/2").building, false);
  assert.equal(fake.get("items/k1/requests/r1").status, "done");
});

test("a spec outside the page's ranges is refused before anything is written", async () => {
  const fake = await withItem();
  for (const bad of [{ ...spec, size: 1 }, { ...spec, size: 200 }, { ...spec, h: 50 }, { ...spec, t: -40 }, { ...spec, main: "red" }, { ...spec, trim: "#fff" }]) {
    await assert.rejects(addVersion(fake.client, "k1", { note: "x", spec: bad }), /spec\./);
    await assert.rejects(newItem(fake.client, { player: "ImMijo", name: "x", spec: bad }), /spec\./);
  }
  assert.equal(fake.get("items/k1/versions/1"), undefined);
  await assert.rejects(updateVersion(fake.client, "k1", 1, { spec: { size: 1 } }), /spec\.size/);
});

test("unknown spec keys and a partial item spec cannot strand the page's Approve", async () => {
  const fake = await withItem();
  await assert.rejects(addVersion(fake.client, "k1", { note: "x", spec: { ...spec, foo: 1 } }), /spec\.foo/);
  await assert.rejects(addVersion(fake.client, "k1", { note: "x", spec: { ...spec, cord: "red" } }), /spec\.cord/);
  await addVersion(fake.client, "k1", { note: "ok", spec: { ...spec, seam: "#101010", cord: "#aa0000", teeth: "#ffffff" } });
  await assert.rejects(updateVersion(fake.client, "k1", 1, { building: "false" }), /building must be/);
  const made = await newItem(fake.client, { player: "ImMijo", name: "Helm", spec: { size: 100 } });
  assert.deepEqual(fake.get(`items/${made.k}`).tweaks, {});
  assert.deepEqual(fake.get(`items/${made.k}`).claudeSpec, {});
});

test("a version can name its 3D model, and a junk model id is refused", async () => {
  const fake = await withItem();
  await addVersion(fake.client, "k1", { note: "first", spec, model: "samurai-chestplate-lacing" });
  assert.equal(fake.get("items/k1/versions/1").model, "samurai-chestplate-lacing");
  await updateVersion(fake.client, "k1", 1, { model: "samurai-kabuto" });
  assert.equal(fake.get("items/k1/versions/1").model, "samurai-kabuto");
  await assert.rejects(updateVersion(fake.client, "k1", 1, { model: "../x" }), /model must be/);
});

test("keys that could escape the item path are refused", async () => {
  const fake = await withItem();
  await assert.rejects(showItem(fake.client, "k1/../x"), BriefError);
  await assert.rejects(markDone(fake.client, "k1", "a/b"), BriefError);
});

test("show lists versions in order", async () => {
  const fake = await withItem();
  seedPicked(fake, "r1");
  await addVersion(fake.client, "k1", { note: "one" });
  await addVersion(fake.client, "k1", { note: "two", requestId: "r1" });
  const item = await showItem(fake.client, "k1");
  assert.deepEqual(item.versions.map((v) => v.n), [1, 2]);
  assert.match(item.link, /\?k=k1$/);
});

test("the OAuth assertion is an RS256 JWT the key's public half verifies", () => {
  const { privateKey, publicKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
  const endpoint = "https://oauth2.googleapis.com/" + "token";
  const key = { clientEmail: "svc@p.iam.gserviceaccount.com", tokenUri: endpoint, privateKey: privateKey.export({ type: "pkcs8", format: "pem" }) };
  const jwt = signAssertion(key, 1_000);
  const [h, c, s] = jwt.split(".");
  assert.deepEqual(JSON.parse(Buffer.from(h, "base64url")), { alg: "RS256", typ: "JWT" });
  const claim = JSON.parse(Buffer.from(c, "base64url"));
  assert.deepEqual([claim.iss, claim.iat, claim.exp, claim.aud], [key.clientEmail, 1_000, 4_600, key.tokenUri]);
  assert.match(claim.scope, /datastore/);
  assert.ok(createVerify("RSA-SHA256").update(`${h}.${c}`).verify(publicKey, Buffer.from(s, "base64url")));
});

test("the access token is cached until shortly before it expires", async () => {
  const { privateKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
  const endpoint = "https://example.test/oauth";
  const key = { clientEmail: "e", tokenUri: endpoint, privateKey: privateKey.export({ type: "pkcs8", format: "pem" }) };
  let calls = 0;
  const fetchImpl = async () => {
    calls++;
    return { ok: true, status: 200, json: async () => ({ access_token: `tok${calls}`, expires_in: 3600 }) };
  };
  let now = 0;
  const get = tokenSource(key, fetchImpl, () => now);
  assert.equal(await get(), "tok1");
  now = 50 * 60_000;
  assert.equal(await get(), "tok1");
  now = 56 * 60_000;
  assert.equal(await get(), "tok2");
});

test("Firestore errors say whether the write lost a race or the index is missing", async () => {
  const mk = (httpStatus, status, message) => createClient({
    projectId: "p", getToken: async () => "t",
    fetchImpl: async () => ({ ok: false, status: httpStatus, text: async () => JSON.stringify({ error: { status, message } }) }),
  });
  await assert.rejects(mk(400, "FAILED_PRECONDITION", "the stored version does not match").commit([]), (e) => e.isPrecondition && !e.isMissingIndex);
  await assert.rejects(mk(400, "FAILED_PRECONDITION", "The query requires an index").runQuery("", {}), (e) => e.isMissingIndex && !e.isPrecondition);
  await assert.rejects(mk(500, "INTERNAL", "boom").commit([]), (e) => !e.isPrecondition && !e.isMissingIndex);
});
