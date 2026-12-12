const crypto = require("crypto");

const BLOB_SUBS_PATH = "callsync/_system/push_subscriptions.json";
const MAX_SUBSCRIPTIONS = 200;

const memoryStore = globalThis.__callSyncPushSubs || {
  items: new Map(),
  blobLoadedAt: 0,
  blobUrl: "",
};
globalThis.__callSyncPushSubs = memoryStore;

function getVapidConfig() {
  const publicKey = String(process.env.VAPID_PUBLIC_KEY || "").trim();
  const privateKey = String(process.env.VAPID_PRIVATE_KEY || "").trim();
  const subject = String(
    process.env.VAPID_SUBJECT || "mailto:support@callsync-ten.vercel.app"
  ).trim();
  const configured = Boolean(publicKey && privateKey);
  return { configured, publicKey, privateKey, subject };
}

function base64UrlEncode(buf) {
  return Buffer.from(buf)
    .toString("base64")
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/g, "");
}

function base64UrlDecode(str) {
  const clean = String(str || "")
    .trim()
    .replace(/-/g, "+")
    .replace(/_/g, "/");
  const pad = clean.length % 4 === 0 ? "" : "=".repeat(4 - (clean.length % 4));
  return Buffer.from(clean + pad, "base64");
}

function importVapidPrivateKey(publicKeyB64Url, privateKeyRaw) {
  if (privateKeyRaw.includes("BEGIN ")) {
    return crypto.createPrivateKey(privateKeyRaw);
  }
  const pubBuf = base64UrlDecode(publicKeyB64Url);
  if (pubBuf.length !== 65 || pubBuf[0] !== 0x04) {
    throw new Error("Invalid VAPID_PUBLIC_KEY: expected 65-byte uncompressed P-256 key");
  }
  let privBuf = base64UrlDecode(privateKeyRaw);
  if (privBuf.length > 32) {
    privBuf = privBuf.subarray(privBuf.length - 32);
  } else if (privBuf.length < 32) {
    const padded = Buffer.alloc(32);
    privBuf.copy(padded, 32 - privBuf.length);
    privBuf = padded;
  }
  const jwk = {
    kty: "EC",
    crv: "P-256",
    x: base64UrlEncode(pubBuf.subarray(1, 33)),
    y: base64UrlEncode(pubBuf.subarray(33, 65)),
    d: base64UrlEncode(privBuf),
  };
  return crypto.createPrivateKey({ key: jwk, format: "jwk" });
}

function createVapidAuthHeader(endpoint, publicKeyB64Url, privateKeyRaw, subject) {
  const parsed = new URL(endpoint);
  const audience = parsed.origin;
  const headerB64 = base64UrlEncode(JSON.stringify({ typ: "JWT", alg: "ES256" }));
  const payloadB64 = base64UrlEncode(
    JSON.stringify({
      aud: audience,
      exp: Math.floor(Date.now() / 1000) + 12 * 3600,
      sub: subject,
    })
  );
  const unsignedToken = `${headerB64}.${payloadB64}`;
  const keyObj = importVapidPrivateKey(publicKeyB64Url, privateKeyRaw);
  const signature = crypto.sign("sha256", Buffer.from(unsignedToken, "utf8"), {
    key: keyObj,
    dsaEncoding: "ieee-p1363",
  });
  const jwt = `${unsignedToken}.${base64UrlEncode(signature)}`;
  return `vapid t=${jwt}, k=${publicKeyB64Url}`;
}

function hkdfExtract(salt, ikm) {
  return crypto.createHmac("sha256", salt).update(ikm).digest();
}

function hkdfExpand(prk, info, length) {
  const blocks = [];
  let prev = Buffer.alloc(0);
  let counter = 1;
  while (Buffer.concat(blocks).length < length) {
    prev = crypto
      .createHmac("sha256", prk)
      .update(Buffer.concat([prev, info, Buffer.from([counter])]))
      .digest();
    blocks.push(prev);
    counter += 1;
  }
  return Buffer.concat(blocks).subarray(0, length);
}

function encryptWebPushPayload(subscription, payloadObject) {
  const p256dh = subscription?.keys?.p256dh;
  const auth = subscription?.keys?.auth;
  if (!p256dh || !auth) {
    throw new Error("Push subscription missing encryption keys (p256dh/auth)");
  }

  const uaPublic = base64UrlDecode(p256dh);
  const authSecret = base64UrlDecode(auth);
  if (uaPublic.length !== 65 || authSecret.length < 16) {
    throw new Error("Invalid subscription key format");
  }

  const ecdh = crypto.createECDH("prime256v1");
  ecdh.generateKeys();
  const asPublic = ecdh.getPublicKey();
  const sharedSecret = ecdh.computeSecret(uaPublic);

  const prkKey = hkdfExtract(authSecret, sharedSecret);
  const keyInfo = Buffer.concat([
    Buffer.from("WebPush: info\0", "utf8"),
    uaPublic,
    asPublic,
  ]);
  const ikm = hkdfExpand(prkKey, keyInfo, 32);

  const salt = crypto.randomBytes(16);
  const prk = hkdfExtract(salt, ikm);
  const cek = hkdfExpand(prk, Buffer.from("Content-Encoding: aes128gcm\0", "utf8"), 16);
  const nonce = hkdfExpand(prk, Buffer.from("Content-Encoding: nonce\0", "utf8"), 12);

  const payloadJson = JSON.stringify(payloadObject);
  const paddedPlaintext = Buffer.concat([
    Buffer.from(payloadJson, "utf8"),
    Buffer.from([0x02]),
  ]);

  const cipher = crypto.createCipheriv("aes-128-gcm", cek, nonce);
  const encrypted = Buffer.concat([
    cipher.update(paddedPlaintext),
    cipher.final(),
    cipher.getAuthTag(),
  ]);

  const recordSizeBuf = Buffer.alloc(4);
  recordSizeBuf.writeUInt32BE(4096, 0);
  const idLenBuf = Buffer.from([asPublic.length]);
  const header = Buffer.concat([salt, recordSizeBuf, idLenBuf, asPublic]);

  return Buffer.concat([header, encrypted]);
}

async function hydrateSubscriptionsFromBlob() {
  const token = process.env.BLOB_READ_WRITE_TOKEN;
  if (!token) return;
  if (Date.now() - memoryStore.blobLoadedAt < 15000 && memoryStore.items.size > 0) {
    return;
  }
  try {
    const listUrl = `https://blob.vercel-storage.com?prefix=${encodeURIComponent(
      BLOB_SUBS_PATH
    )}&limit=1`;
    const listResp = await fetch(listUrl, {
      headers: { Authorization: `Bearer ${token}` },
    });
    if (!listResp.ok) return;
    const listData = await listResp.json();
    const blob = Array.isArray(listData?.blobs) ? listData.blobs[0] : null;
    if (!blob?.url) {
      memoryStore.blobLoadedAt = Date.now();
      return;
    }
    memoryStore.blobUrl = blob.url;
    const dataResp = await fetch(blob.url);
    if (!dataResp.ok) return;
    const arr = await dataResp.json();
    if (Array.isArray(arr)) {
      for (const item of arr) {
        if (item?.endpoint && item?.keys?.p256dh && item?.keys?.auth) {
          memoryStore.items.set(item.endpoint, item);
        }
      }
    }
    memoryStore.blobLoadedAt = Date.now();
  } catch {
    // Ignore blob hydration errors; continue with warm memory store
  }
}

async function persistSubscriptionsToBlob() {
  const token = process.env.BLOB_READ_WRITE_TOKEN;
  if (!token) return;
  try {
    const list = Array.from(memoryStore.items.values()).slice(0, MAX_SUBSCRIPTIONS);
    const resp = await fetch(`https://blob.vercel-storage.com/${BLOB_SUBS_PATH}`, {
      method: "PUT",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json; charset=utf-8",
        "x-content-type": "application/json; charset=utf-8",
        "x-add-random-suffix": "0",
      },
      body: JSON.stringify(list),
    });
    if (resp.ok) {
      const json = await resp.json().catch(() => null);
      if (json?.url) memoryStore.blobUrl = json.url;
      memoryStore.blobLoadedAt = Date.now();
    }
  } catch {
    // Ignore blob write failures silently
  }
}

function trimSubscriptionStore() {
  if (memoryStore.items.size <= MAX_SUBSCRIPTIONS) return;
  const sorted = Array.from(memoryStore.items.values()).sort(
    (a, b) => Number(b.updatedAt || 0) - Number(a.updatedAt || 0)
  );
  memoryStore.items.clear();
  for (const item of sorted.slice(0, MAX_SUBSCRIPTIONS)) {
    memoryStore.items.set(item.endpoint, item);
  }
}

async function upsertSubscription({
  subscription,
  userId = "",
  deviceId = "",
  deviceName = "",
  platform = "WEB",
}) {
  if (!subscription?.endpoint || !subscription?.keys?.p256dh || !subscription?.keys?.auth) {
    throw new Error("Invalid push subscription payload");
  }
  await hydrateSubscriptionsFromBlob();
  const now = Date.now();
  const existing = memoryStore.items.get(subscription.endpoint);
  const record = {
    endpoint: String(subscription.endpoint),
    keys: {
      p256dh: String(subscription.keys.p256dh),
      auth: String(subscription.keys.auth),
    },
    userId: String(userId || existing?.userId || "").trim().slice(0, 128),
    deviceId: String(deviceId || existing?.deviceId || "").trim().slice(0, 128),
    deviceName: String(deviceName || existing?.deviceName || "").trim().slice(0, 80),
    platform: String(platform || existing?.platform || "WEB").trim().slice(0, 24),
    createdAt: existing?.createdAt || now,
    updatedAt: now,
  };
  memoryStore.items.set(record.endpoint, record);
  trimSubscriptionStore();
  await persistSubscriptionsToBlob();
  return record;
}

async function removeSubscription(endpoint) {
  if (!endpoint) return false;
  await hydrateSubscriptionsFromBlob();
  const existed = memoryStore.items.delete(String(endpoint));
  if (existed) {
    await persistSubscriptionsToBlob();
  }
  return existed;
}

async function getSubscriptionDetails(userId = "") {
  await hydrateSubscriptionsFromBlob();
  const cleanUid = String(userId || "").trim();
  const matched = [];
  for (const sub of memoryStore.items.values()) {
    if (!cleanUid || sub.userId === cleanUid) {
      matched.push(sub);
    }
  }
  return {
    count: matched.length,
    devices: matched.map((s) => ({
      deviceId: s.deviceId || "",
      deviceName: s.deviceName || "",
      platform: s.platform || "WEB",
      updatedAt: Number(s.updatedAt || 0),
    })),
  };
}

async function getSubscriptionCount(userId = "") {
  const details = await getSubscriptionDetails(userId);
  return details.count;
}

function formatDurationLabel(seconds) {
  const sec = Math.max(0, Math.floor(Number(seconds || 0)));
  const m = Math.floor(sec / 60);
  const s = sec % 60;
  return `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
}

function directionTextBn(dir) {
  if (dir === "INCOMING") return "ইনকামিং কল";
  if (dir === "OUTGOING") return "আউটগোয়িং কল";
  return "ম্যানুয়াল রেকর্ড";
}

async function sendSinglePush(sub, payload) {
  const { configured, publicKey, privateKey, subject } = getVapidConfig();
  if (!configured) {
    return { ok: false, skipped: true, reason: "vapid_not_configured" };
  }
  const encryptedBody = encryptWebPushPayload(sub, payload);
  const authHeader = createVapidAuthHeader(sub.endpoint, publicKey, privateKey, subject);

  const resp = await fetch(sub.endpoint, {
    method: "POST",
    headers: {
      Authorization: authHeader,
      "Content-Type": "application/octet-stream",
      "Content-Encoding": "aes128gcm",
      TTL: "86400",
      Urgency: "high",
      "Content-Length": String(encryptedBody.length),
    },
    body: encryptedBody,
  });

  if (resp.status === 404 || resp.status === 410) {
    return { ok: false, expired: true, status: resp.status };
  }
  if (!resp.ok) {
    const errText = await resp.text().catch(() => "");
    return { ok: false, status: resp.status, error: errText.slice(0, 140) };
  }
  return { ok: true, status: resp.status };
}

async function dispatchWebPush({ payload, userId = "", endpoint = "" }) {
  const { configured } = getVapidConfig();
  if (!configured) {
    return { pushConfigured: false, sent: 0, failed: 0, expired: 0 };
  }
  await hydrateSubscriptionsFromBlob();

  let targets = Array.from(memoryStore.items.values());
  if (endpoint) {
    targets = targets.filter((s) => s.endpoint === endpoint);
  } else if (userId) {
    targets = targets.filter((s) => s.userId === userId);
  }

  if (targets.length === 0) {
    return { pushConfigured: true, sent: 0, failed: 0, expired: 0 };
  }

  let sent = 0;
  let failed = 0;
  let expired = 0;
  let storeChanged = false;

  await Promise.all(
    targets.map(async (sub) => {
      try {
        const res = await sendSinglePush(sub, payload);
        if (res.ok) {
          sent += 1;
        } else if (res.expired) {
          expired += 1;
          memoryStore.items.delete(sub.endpoint);
          storeChanged = true;
        } else {
          failed += 1;
        }
      } catch {
        failed += 1;
      }
    })
  );

  if (storeChanged) {
    await persistSubscriptionsToBlob();
  }

  return { pushConfigured: true, sent, failed, expired };
}

async function dispatchRecordingPushNotifications(entry) {
  if (!entry || entry.type !== "recording") {
    return { pushConfigured: getVapidConfig().configured, sent: 0 };
  }
  const caller = entry.contactName || entry.phoneNumber || "অজানা নম্বর";
  const dir = directionTextBn(entry.callDirection);
  const dur = formatDurationLabel(entry.durationSeconds);
  const recId = entry.recordingId || entry.id || "";
  const devLabel = entry.deviceName || entry.deviceModel || "";

  const bodyParts = [caller, dir, `সময়: ${dur}`];
  if (devLabel) bodyParts.push(devLabel);

  const payload = {
    type: "recording_synced",
    title: "নতুন কল রেকর্ডিং ওয়েবসাইটে এসেছে",
    body: bodyParts.join(" • "),
    recordingId: recId,
    phoneNumber: entry.phoneNumber || "",
    contactName: entry.contactName || "",
    callDirection: entry.callDirection || "MANUAL",
    durationSeconds: Number(entry.durationSeconds || 0),
    deviceName: devLabel,
    url: recId ? `/#cloud-vault?play=${encodeURIComponent(recId)}` : "/#cloud-vault",
    tag: recId ? `callsync-rec-${recId}` : `callsync-rec-${Date.now()}`,
    sentAt: Date.now(),
  };

  return dispatchWebPush({
    payload,
    userId: entry.userId || "",
  });
}

async function dispatchBatchRecordingPushNotifications({
  userId = "",
  batchId = "",
  recordingIds = [],
  recordingCount = 0,
  totalDurationSeconds = 0,
  latestCallerLabel = "",
  sourceDeviceId = "",
  sourceDeviceName = "",
  viaWebhook = true,
  isTest = false,
}) {
  const cleanIds = (Array.isArray(recordingIds) ? recordingIds : [])
    .map((v) => String(v || "").trim().slice(0, 128))
    .filter(Boolean)
    .slice(0, 100);
  const count = Math.max(Number(recordingCount || 0), cleanIds.length, isTest ? 2 : 0);
  if (count <= 0 && !isTest) {
    return { pushConfigured: getVapidConfig().configured, sent: 0, failed: 0, expired: 0 };
  }

  const cleanBatchId = String(batchId || `batch_${Date.now()}`).trim().slice(0, 128);
  const dur = formatDurationLabel(totalDurationSeconds);
  const caller = String(latestCallerLabel || "").trim();
  const devLabel = String(sourceDeviceName || "").trim();

  const bodyParts = [];
  if (caller) bodyParts.push(`সর্বশেষ: ${caller}`);
  bodyParts.push(`মোট সময়: ${dur}`);
  if (devLabel) bodyParts.push(devLabel);

  const payload = {
    type: "batch_recording_synced",
    title: isTest
      ? `CallSync Vault • ব্যাচ পুশ টেস্ট (${count}টি রেকর্ডিং)`
      : `${count}টি কল রেকর্ডিং ওয়েবসাইটে সিঙ্ক হয়েছে ✓`,
    body:
      bodyParts.join(" • ") ||
      "ক্লাউড ভল্টের সব সংযুক্ত ডিভাইসে নতুন রেকর্ডিং পৌঁছেছে",
    batchId: cleanBatchId,
    recordingIds: cleanIds,
    recordingCount: count,
    totalDurationSeconds: Number(totalDurationSeconds || 0),
    latestCallerLabel: caller,
    sourceDeviceId: String(sourceDeviceId || "").trim().slice(0, 128),
    deviceName: devLabel,
    viaWebhook: Boolean(viaWebhook),
    isTest: Boolean(isTest),
    url: `/?batch=${encodeURIComponent(cleanBatchId)}#cloud-vault`,
    tag: `callsync-batch-${cleanBatchId}`,
    sentAt: Date.now(),
  };

  return dispatchWebPush({
    payload,
    userId: String(userId || "").trim(),
  });
}

module.exports = {
  getVapidConfig,
  upsertSubscription,
  removeSubscription,
  getSubscriptionDetails,
  getSubscriptionCount,
  dispatchWebPush,
  dispatchRecordingPushNotifications,
  dispatchBatchRecordingPushNotifications,
};
