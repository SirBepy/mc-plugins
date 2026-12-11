// An in-memory stand-in for the Firestore REST endpoints the brief code uses, shared by the brief
// tests. It keeps the behaviors the exactly-once logic leans on: per-document updateTime, commit
// preconditions (updateTime / exists) that make the whole batch fail, collection-group queries that
// can be switched to "index missing", and update masks that touch only the masked fields.

import { createClient, decodeFields, encodeFields } from "./brief-firestore.mjs";

const PROJECT = "test-project";
const ROOT = `projects/${PROJECT}/databases/(default)/documents`;

function reply(status, body) {
  return { ok: status < 300, status, text: async () => JSON.stringify(body), json: async () => body };
}

const failure = (httpStatus, status, message) => reply(httpStatus, { error: { code: httpStatus, status, message } });

export function createFakeFirestore() {
  const docs = new Map(); // path -> {fields, updateTime}
  let clock = 0;
  const fake = {
    docs,
    groupIndex: true, // false: collection-group queries answer FAILED_PRECONDITION "requires an index"
    commits: 0,
    /** Runs once, right before the next commit is applied (a player editing mid-claim, a crash, a rival). */
    beforeCommit: null,
    /** Paths whose commit should fail with a 500, to model one request going wrong. */
    failCommitFor: new Set(),
    queries: [],
    seed(path, data) {
      docs.set(path, { fields: encodeFields(data), updateTime: nextTime() });
    },
    /** A player's browser touching a document: same data, new updateTime. */
    touch(path) {
      docs.get(path).updateTime = nextTime();
    },
    get(path) {
      const d = docs.get(path);
      return d ? decodeFields(d.fields) : undefined;
    },
    fetch,
  };
  const nextTime = () => `2026-12-11T00:00:00.${String(++clock).padStart(6, "0")}Z`;
  const wire = (path, d) => ({ name: `${ROOT}/${path}`, fields: d.fields, updateTime: d.updateTime, createTime: d.updateTime });

  async function fetch(url, init = {}) {
    const rel = decodeURIComponent(url.slice(url.indexOf(ROOT) + ROOT.length));
    const [pathPart] = rel.split("?");
    const path = pathPart.replace(/^\//, "");
    const method = init.method ?? "GET";

    if (method === "POST" && pathPart === ":commit") return commit(JSON.parse(init.body).writes);
    if (method === "POST" && pathPart.endsWith(":runQuery")) return runQuery(pathPart.slice(1, -":runQuery".length), JSON.parse(init.body).structuredQuery);
    if (method === "GET") {
      if (docs.has(path)) return reply(200, wire(path, docs.get(path)));
      // An odd number of segments names a collection; an even one names a document that is not there.
      if (path.split("/").length % 2 === 0) return failure(404, "NOT_FOUND", `Document "${ROOT}/${path}" not found.`);
      const prefix = `${path}/`;
      const children = [...docs.keys()].filter((p) => p.startsWith(prefix) && !p.slice(prefix.length).includes("/"));
      return reply(200, { documents: children.map((p) => wire(p, docs.get(p))) });
    }
    return failure(400, "INVALID_ARGUMENT", `fake does not handle ${method} ${rel}`);
  }

  function runQuery(parent, q) {
    fake.queries.push({ parent, q });
    const collection = q.from[0].collectionId;
    const allDescendants = q.from[0].allDescendants === true;
    if (allDescendants && !fake.groupIndex) return failure(400, "FAILED_PRECONDITION", "The query requires an index. You can create it here: https://console.firebase.google.com/...");
    const f = q.where.fieldFilter;
    const out = [];
    for (const [path, d] of docs) {
      const segs = path.split("/");
      const inCollection = allDescendants ? segs.length % 2 === 0 && segs.at(-2) === collection : path.startsWith(`${parent}/${collection}/`) && segs.length === parent.split("/").length + 2;
      if (!inCollection) continue;
      const value = decodeFields(d.fields)[f.field.fieldPath];
      if (value === f.value.stringValue) out.push({ document: wire(path, d), readTime: d.updateTime });
    }
    return reply(200, out.length ? out.slice(0, q.limit ?? out.length) : [{ readTime: nextTime() }]);
  }

  function commit(writes) {
    fake.commits++;
    if (fake.beforeCommit) {
      const hook = fake.beforeCommit;
      fake.beforeCommit = null;
      hook();
    }
    const pending = [];
    for (const w of writes) {
      const path = w.update.name.slice(ROOT.length + 1);
      if (fake.failCommitFor.has(path)) return failure(500, "INTERNAL", "boom");
      const existing = docs.get(path);
      const pre = w.currentDocument;
      if (pre?.exists === false && existing) return failure(409, "ALREADY_EXISTS", "Document already exists");
      if (pre?.exists === true && !existing) return failure(404, "NOT_FOUND", "Document not found");
      if (pre?.updateTime && (!existing || existing.updateTime !== pre.updateTime)) return failure(400, "FAILED_PRECONDITION", "the stored version does not match the required base version");
      pending.push({ path, w, existing });
    }
    for (const { path, w, existing } of pending) {
      const fields = { ...(existing?.fields ?? {}) };
      for (const name of w.updateMask.fieldPaths) fields[name] = w.update.fields[name];
      docs.set(path, { fields, updateTime: nextTime() });
    }
    return reply(200, { writeResults: pending.map(() => ({})), commitTime: nextTime() });
  }

  fake.client = createClient({ projectId: PROJECT, getToken: async () => "test-token", fetchImpl: fetch });
  return fake;
}
