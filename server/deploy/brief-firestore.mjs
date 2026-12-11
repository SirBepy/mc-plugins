// Firestore REST client for the cosmetic brief (docs/player-claude.md "Web requests"). Admin access
// only, through a service-account key that lives in an untracked file (never in the repo): the
// players' browsers write requests and tweaks, this side reads requests and writes versions.
// No dependency: the OAuth JWT is signed with node:crypto, and every call takes an injectable fetch
// so brief-firestore.test.mjs runs without a network.
//
// Key file: BRIEF_FIREBASE_KEY, default server/brief-firebase-key.json (gitignored).

import { createSign } from "node:crypto";
import { existsSync, readFileSync } from "node:fs";
import { setDefaultAutoSelectFamilyAttemptTimeout } from "node:net";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

// Node's default 250 ms per-address connect attempt (IPv4 then IPv6) intermittently ends in ETIMEDOUT
// to Google on this PC even though curl connects; 5 s makes one poll reliable (seen 2026-12-11).
setDefaultAutoSelectFamilyAttemptTimeout(5000);

const HERE = dirname(fileURLToPath(import.meta.url));
export const DEFAULT_KEY_FILE = join(HERE, "..", "brief-firebase-key.json");
export const keyFilePath = () => process.env.BRIEF_FIREBASE_KEY || DEFAULT_KEY_FILE;
export const hasCredentials = () => existsSync(keyFilePath());

const SCOPE = "https://www.googleapis.com/auth/datastore";
const API = "https://firestore.googleapis.com/v1";

/** A Firestore value (the REST wire shape) -> a plain JS value. Timestamps become ISO strings. */
export function decodeValue(v) {
  if (v === null || v === undefined) return null;
  if ("stringValue" in v) return v.stringValue;
  if ("booleanValue" in v) return v.booleanValue;
  if ("integerValue" in v) return Number(v.integerValue);
  if ("doubleValue" in v) return v.doubleValue;
  if ("timestampValue" in v) return v.timestampValue;
  if ("nullValue" in v) return null;
  if ("arrayValue" in v) return (v.arrayValue.values ?? []).map(decodeValue);
  if ("mapValue" in v) return decodeFields(v.mapValue.fields ?? {});
  return null;
}

export function decodeFields(fields) {
  const out = {};
  for (const [k, v] of Object.entries(fields ?? {})) out[k] = decodeValue(v);
  return out;
}

/** A plain JS value -> a Firestore value. A Date becomes a timestamp; undefined fields are dropped by encodeFields. */
export function encodeValue(v) {
  if (v === null || v === undefined) return { nullValue: null };
  if (v instanceof Date) return { timestampValue: v.toISOString() };
  if (typeof v === "string") return { stringValue: v };
  if (typeof v === "boolean") return { booleanValue: v };
  if (typeof v === "number") return Number.isInteger(v) ? { integerValue: String(v) } : { doubleValue: v };
  if (Array.isArray(v)) return { arrayValue: { values: v.map(encodeValue) } };
  if (typeof v === "object") return { mapValue: { fields: encodeFields(v) } };
  throw new Error(`cannot encode ${typeof v} for Firestore`);
}

export function encodeFields(obj) {
  const out = {};
  for (const [k, v] of Object.entries(obj)) if (v !== undefined) out[k] = encodeValue(v);
  return out;
}

export class FirestoreError extends Error {
  constructor(httpStatus, status, message) {
    super(`Firestore ${httpStatus} ${status}: ${message}`);
    this.httpStatus = httpStatus;
    this.status = status;
  }
  /** The write lost a race: a precondition (updateTime or exists) no longer holds. */
  get isPrecondition() {
    return ["FAILED_PRECONDITION", "ABORTED", "ALREADY_EXISTS", "NOT_FOUND"].includes(this.status) && !this.isMissingIndex;
  }
  get isMissingIndex() {
    return this.status === "FAILED_PRECONDITION" && /index/i.test(this.message);
  }
}

/** Reads a service-account key file into {projectId, clientEmail, privateKey, tokenUri}. */
export function loadKey(file = keyFilePath()) {
  if (!existsSync(file)) throw new Error(`no Firebase key at ${file}: set BRIEF_FIREBASE_KEY or put the service-account JSON at server/brief-firebase-key.json (gitignored)`);
  const k = JSON.parse(readFileSync(file, "utf8"));
  if (!k.project_id || !k.client_email || !k.private_key) throw new Error(`${file} is not a service-account key (needs project_id, client_email, private_key)`);
  return { projectId: k.project_id, clientEmail: k.client_email, privateKey: k.private_key, tokenUri: k.token_uri || "https://oauth2.googleapis.com/token" };
}

const b64url = (buf) => Buffer.from(buf).toString("base64url");

/** The signed JWT Google exchanges for an access token (RS256, 1 hour). */
export function signAssertion(key, nowSec) {
  const head = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = b64url(JSON.stringify({ iss: key.clientEmail, scope: SCOPE, aud: key.tokenUri, iat: nowSec, exp: nowSec + 3600 }));
  const sig = createSign("RSA-SHA256").update(`${head}.${claim}`).sign(key.privateKey);
  return `${head}.${claim}.${b64url(sig)}`;
}

/** An access-token getter that caches until a few minutes before expiry. */
export function tokenSource(key, fetchImpl = fetch, now = () => Date.now()) {
  let token = null;
  let expiresAt = 0;
  return async () => {
    if (token && now() < expiresAt - 5 * 60_000) return token;
    const res = await fetchImpl(key.tokenUri, {
      method: "POST",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: signAssertion(key, Math.floor(now() / 1000)) }),
    });
    const body = await res.json().catch(() => ({}));
    if (!res.ok || !body.access_token) throw new Error(`token request failed (${res.status}): ${body.error_description ?? body.error ?? "no access_token"}`);
    token = body.access_token;
    expiresAt = now() + (body.expires_in ?? 3600) * 1000;
    return token;
  };
}

/** A document as the rest of the code sees it: {path: "items/k/requests/id", id, updateTime, data}. */
export function decodeDoc(doc, projectId) {
  const prefix = `projects/${projectId}/databases/(default)/documents/`;
  const path = doc.name.startsWith(prefix) ? doc.name.slice(prefix.length) : doc.name;
  return { path, id: path.split("/").pop(), updateTime: doc.updateTime, data: decodeFields(doc.fields) };
}

/**
 * @param {{projectId: string, getToken: () => Promise<string>, fetchImpl?: typeof fetch}} opts
 */
export function createClient({ projectId, getToken, fetchImpl = fetch }) {
  const docs = `projects/${projectId}/databases/(default)/documents`;

  async function call(url, init = {}) {
    const res = await fetchImpl(url, {
      ...init,
      headers: { authorization: `Bearer ${await getToken()}`, "content-type": "application/json", ...init.headers },
    });
    const text = await res.text();
    let body = null;
    try {
      body = text ? JSON.parse(text) : null;
    } catch {
      /* non-JSON error page */
    }
    if (!res.ok) {
      const e = body?.error ?? (Array.isArray(body) ? body[0]?.error : null) ?? {};
      throw new FirestoreError(res.status, e.status ?? "UNKNOWN", e.message ?? text.slice(0, 200));
    }
    return body;
  }

  return {
    projectId,
    /** One document, or null when it does not exist. */
    async getDoc(path) {
      try {
        return decodeDoc(await call(`${API}/${docs}/${path}`), projectId);
      } catch (err) {
        if (err instanceof FirestoreError && err.httpStatus === 404) return null;
        throw err;
      }
    },
    /** All documents of one collection (one page; the brief has a handful of items). */
    async listDocs(collectionPath, { pageSize = 300, fields = [] } = {}) {
      const qs = new URLSearchParams({ pageSize: String(pageSize) });
      for (const f of fields) qs.append("mask.fieldPaths", f);
      const body = await call(`${API}/${docs}/${collectionPath}?${qs}`);
      return (body?.documents ?? []).map((d) => decodeDoc(d, projectId));
    },
    /** runQuery under `parentPath` ("" for the database root). Returns the matching documents. */
    async runQuery(parentPath, structuredQuery) {
      const url = `${API}/${docs}${parentPath ? `/${parentPath}` : ""}:runQuery`;
      const body = await call(url, { method: "POST", body: JSON.stringify({ structuredQuery }) });
      return (body ?? []).filter((r) => r.document).map((r) => decodeDoc(r.document, projectId));
    },
    /** Atomic batch of writes built with updateWrite(). */
    async commit(writes) {
      return call(`${API}/${docs}:commit`, { method: "POST", body: JSON.stringify({ writes }) });
    },
    /** Builds one update write. `data` keys are the fields set (and masked); the precondition is
     * `{updateTime}` (doc unchanged since read) or `{exists: boolean}`. */
    updateWrite(path, data, precondition) {
      const write = {
        update: { name: `${docs}/${path}`, fields: encodeFields(data) },
        updateMask: { fieldPaths: Object.keys(data).filter((k) => data[k] !== undefined).map((k) => (/^[A-Za-z_][A-Za-z0-9_]*$/.test(k) ? k : `\`${k}\``)) },
      };
      if (precondition) write.currentDocument = precondition.updateTime ? { updateTime: precondition.updateTime } : { exists: precondition.exists };
      return write;
    },
  };
}

/** The real client from the key file. */
export function clientFromKeyFile(file = keyFilePath()) {
  const key = loadKey(file);
  return createClient({ projectId: key.projectId, getToken: tokenSource(key) });
}
