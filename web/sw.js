const CACHE_NAME = "callsync-studio-pwa-v24";
const OFFLINE_URL = "/offline.html";
const NOTIF_DB_NAME = "callsync_sw_notifications_v1";
const NOTIF_DB_VERSION = 1;
const MAX_NOTIFIED_ENTRIES = 1200;

const CORE_PRECACHE_ASSETS = [
  "/",
  "/index.html",
  "/offline.html",
  "/styles.css",
  "/app.js",
  "/duration-chart.js",
  "/manifest.webmanifest",
  "/icons/icon-192.png",
];

function openNotifDb() {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === "undefined") {
      reject(new Error("IndexedDB unavailable"));
      return;
    }
    const req = indexedDB.open(NOTIF_DB_NAME, NOTIF_DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains("meta")) {
        db.createObjectStore("meta", { keyPath: "key" });
      }
      if (!db.objectStoreNames.contains("notified")) {
        db.createObjectStore("notified", { keyPath: "id" });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error || new Error("IDB open failed"));
  });
}

async function getMeta(key) {
  try {
    const db = await openNotifDb();
    return await new Promise((resolve) => {
      const tx = db.transaction("meta", "readonly");
      const req = tx.objectStore("meta").get(key);
      req.onsuccess = () => resolve(req.result ? req.result.value : null);
      req.onerror = () => resolve(null);
    });
  } catch {
    return null;
  }
}

async function setMeta(key, value) {
  try {
    const db = await openNotifDb();
    await new Promise((resolve) => {
      const tx = db.transaction("meta", "readwrite");
      tx.objectStore("meta").put({ key, value, updatedAt: Date.now() });
      tx.oncomplete = () => resolve(true);
      tx.onerror = () => resolve(false);
    });
  } catch {
    // Ignore IDB errors silently
  }
}

async function hasBeenNotified(id) {
  if (!id) return false;
  try {
    const db = await openNotifDb();
    return await new Promise((resolve) => {
      const tx = db.transaction("notified", "readonly");
      const req = tx.objectStore("notified").get(String(id));
      req.onsuccess = () => resolve(Boolean(req.result));
      req.onerror = () => resolve(false);
    });
  } catch {
    return false;
  }
}

async function markIdsNotified(ids) {
  const cleanIds = (Array.isArray(ids) ? ids : [ids])
    .map((v) => String(v || "").trim())
    .filter(Boolean);
  if (cleanIds.length === 0) return;
  try {
    const db = await openNotifDb();
    await new Promise((resolve) => {
      const tx = db.transaction("notified", "readwrite");
      const store = tx.objectStore("notified");
      const now = Date.now();
      for (const id of cleanIds) {
        store.put({ id, ts: now });
      }
      tx.oncomplete = () => resolve(true);
      tx.onerror = () => resolve(false);
    });
    const countReq = await new Promise((resolve) => {
      const tx = db.transaction("notified", "readonly");
      const req = tx.objectStore("notified").count();
      req.onsuccess = () => resolve(Number(req.result || 0));
      req.onerror = () => resolve(0);
    });
    if (countReq > MAX_NOTIFIED_ENTRIES) {
      const all = await new Promise((resolve) => {
        const tx = db.transaction("notified", "readonly");
        const req = tx.objectStore("notified").getAll();
        req.onsuccess = () => resolve(req.result || []);
        req.onerror = () => resolve([]);
      });
      all.sort((a, b) => Number(a.ts || 0) - Number(b.ts || 0));
      const toDelete = all.slice(0, all.length - MAX_NOTIFIED_ENTRIES);
      const delTx = db.transaction("notified", "readwrite");
      const delStore = delTx.objectStore("notified");
      for (const item of toDelete) {
        delStore.delete(item.id);
      }
    }
  } catch {
    // Ignore IDB prune failures
  }
}

function formatDurationBn(seconds) {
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

function readFirestoreValue(field) {
  if (!field || typeof field !== "object") return null;
  if ("stringValue" in field) return field.stringValue;
  if ("integerValue" in field) return Number(field.integerValue);
  if ("doubleValue" in field) return Number(field.doubleValue);
  if ("booleanValue" in field) return Boolean(field.booleanValue);
  if ("timestampValue" in field) return field.timestampValue;
  if ("arrayValue" in field) {
    const vals = field.arrayValue?.values;
    return Array.isArray(vals)
      ? vals.map((v) => readFirestoreValue(v)).filter((x) => x !== null)
      : [];
  }
  return null;
}

function parseFirestoreDoc(docObj) {
  const name = String(docObj?.name || "");
  const id = name.split("/").pop() || "";
  const f = docObj?.fields || {};
  return {
    id,
    phoneNumber: readFirestoreValue(f.phoneNumber) || "",
    contactName: readFirestoreValue(f.contactName) || "",
    callDirection: readFirestoreValue(f.callDirection) || "MANUAL",
    durationSeconds: Number(readFirestoreValue(f.durationSeconds) || 0),
    deviceName: readFirestoreValue(f.deviceName) || "",
    uploadStatus: readFirestoreValue(f.uploadStatus) || "PENDING",
    audioUrl: readFirestoreValue(f.audioUrl) || "",
    audioChunkCount: Number(readFirestoreValue(f.audioChunkCount) || 0),
    createdAt: readFirestoreValue(f.createdAt) || docObj?.createTime || "",
    updatedAt: readFirestoreValue(f.updatedAt) || docObj?.updateTime || "",
  };
}

function parseFirestoreBatchDoc(docObj) {
  const name = String(docObj?.name || "");
  const id = name.split("/").pop() || "";
  const f = docObj?.fields || {};
  const recIds = readFirestoreValue(f.recordingIds);
  return {
    id,
    batchId: readFirestoreValue(f.batchId) || id,
    sourceDeviceId: readFirestoreValue(f.sourceDeviceId) || "",
    sourceDeviceName: readFirestoreValue(f.sourceDeviceName) || "",
    recordingIds: Array.isArray(recIds) ? recIds : [],
    recordingCount: Number(readFirestoreValue(f.recordingCount) || 0),
    totalDurationSeconds: Number(readFirestoreValue(f.totalDurationSeconds) || 0),
    latestCallerLabel: readFirestoreValue(f.latestCallerLabel) || "",
    viaWebhook: Boolean(readFirestoreValue(f.viaWebhook)),
    isTest: Boolean(readFirestoreValue(f.isTest)),
    createdAt: readFirestoreValue(f.createdAt) || docObj?.createTime || "",
  };
}

async function showCallSyncNotification({
  dedupeId = "",
  extraMarkIds = [],
  force = false,
  title = "নতুন কল রেকর্ডিং ওয়েবসাইটে এসেছে",
  body = "নতুন কল রেকর্ডিং ক্লাউড ভল্টে পৌঁছেছে",
  recordingId = "",
  batchId = "",
  url = "/#cloud-vault",
  tag = "",
}) {
  if (dedupeId && !force) {
    const seen = await hasBeenNotified(dedupeId);
    if (seen) return false;
    await markIdsNotified([dedupeId, ...(Array.isArray(extraMarkIds) ? extraMarkIds : [])]);
  } else if (!force && Array.isArray(extraMarkIds) && extraMarkIds.length > 0) {
    await markIdsNotified(extraMarkIds);
  }

  const resolvedUrl = batchId
    ? `/?batch=${encodeURIComponent(batchId)}#cloud-vault`
    : recordingId && !url.includes("play=")
    ? `/?play=${encodeURIComponent(recordingId)}#cloud-vault`
    : url;

  const actions = recordingId
    ? [
        { action: "play", title: "▶ শুনুন" },
        { action: "open", title: "ভল্ট খুলুন" },
      ]
    : [{ action: "open", title: "ভল্ট খুলুন" }];

  await self.registration.showNotification(title, {
    body,
    icon: "/icons/icon-192.png",
    badge: "/icons/icon-192.png",
    tag:
      tag ||
      (batchId
        ? `callsync-batch-${batchId}`
        : recordingId
        ? `callsync-rec-${recordingId}`
        : `callsync-${Date.now()}`),
    renotify: true,
    vibrate: [160, 80, 220],
    data: {
      url: resolvedUrl,
      recordingId: recordingId || "",
      batchId: batchId || "",
    },
    actions,
  });
  return true;
}

async function refreshFirebaseIdToken(syncState) {
  if (!syncState?.refreshToken || !syncState?.apiKey) return null;
  try {
    const resp = await fetch(
      `https://securetoken.googleapis.com/v1/token?key=${encodeURIComponent(syncState.apiKey)}`,
      {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: `grant_type=refresh_token&refresh_token=${encodeURIComponent(
          syncState.refreshToken
        )}`,
      }
    );
    if (!resp.ok) return null;
    const data = await resp.json();
    if (!data?.id_token) return null;
    const nextState = {
      ...syncState,
      idToken: data.id_token,
      refreshToken: data.refresh_token || syncState.refreshToken,
      updatedAt: Date.now(),
    };
    await setMeta("syncState", nextState);
    return nextState;
  } catch {
    return null;
  }
}

async function checkBackgroundRecordingUpdates() {
  const syncState = await getMeta("syncState");
  if (syncState && syncState.notifyEnabled === false) {
    return;
  }

  // 1. Check Firestore sync_batches first so multi-recording syncs fire one consolidated alert
  let activeState = syncState;
  const hasFirestoreAuth = Boolean(
    activeState?.uid &&
      activeState?.projectId &&
      activeState?.databaseId &&
      (activeState?.idToken || activeState?.refreshToken)
  );

  async function fetchFirestoreWithRefresh(url) {
    let resp = await fetch(url, {
      headers: { Authorization: `Bearer ${activeState.idToken}` },
    });
    if (resp.status === 401) {
      const refreshed = await refreshFirebaseIdToken(activeState);
      if (refreshed?.idToken) {
        activeState = refreshed;
        resp = await fetch(url, {
          headers: { Authorization: `Bearer ${activeState.idToken}` },
        });
      }
    }
    return resp;
  }

  if (hasFirestoreAuth) {
    try {
      const batchUrl = `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(
        activeState.projectId
      )}/databases/${encodeURIComponent(activeState.databaseId)}/documents/users/${encodeURIComponent(
        activeState.uid
      )}/sync_batches?pageSize=15`;
      const batchResp = await fetchFirestoreWithRefresh(batchUrl);
      if (batchResp.ok) {
        const batchJson = await batchResp.json();
        const batches = Array.isArray(batchJson?.documents)
          ? batchJson.documents.map(parseFirestoreBatchDoc)
          : [];
        const seededBatchUid = await getMeta("seededBatchUid");
        if (seededBatchUid !== activeState.uid) {
          const seedKeys = [];
          for (const b of batches) {
            if (b.batchId) seedKeys.push(`batch_${b.batchId}`);
            if (Array.isArray(b.recordingIds)) seedKeys.push(...b.recordingIds);
          }
          await markIdsNotified(seedKeys);
          await setMeta("seededBatchUid", activeState.uid);
        } else {
          for (const b of batches) {
            if (!b.batchId) continue;
            const ageMs = b.createdAt ? Date.now() - new Date(b.createdAt).getTime() : 0;
            if (ageMs > 12 * 60 * 60 * 1000) {
              await markIdsNotified([`batch_${b.batchId}`, ...b.recordingIds]);
              continue;
            }
            const count = Math.max(b.recordingCount, b.recordingIds.length, b.isTest ? 2 : 1);
            const parts = [];
            if (b.latestCallerLabel) parts.push(`সর্বশেষ: ${b.latestCallerLabel}`);
            parts.push(`মোট সময়: ${formatDurationBn(b.totalDurationSeconds)}`);
            if (b.sourceDeviceName) parts.push(b.sourceDeviceName);
            await showCallSyncNotification({
              dedupeId: b.isTest ? "" : `batch_${b.batchId}`,
              extraMarkIds: b.isTest ? [] : b.recordingIds,
              force: b.isTest,
              title: b.isTest
                ? `CallSync Vault • ব্যাচ পুশ টেস্ট (${count}টি রেকর্ডিং)`
                : `${count}টি কল রেকর্ডিং ওয়েবসাইটে সিঙ্ক হয়েছে ✓`,
              body: parts.join(" • "),
              batchId: b.batchId,
              url: `/?batch=${encodeURIComponent(b.batchId)}#cloud-vault`,
              tag: `callsync-batch-${b.batchId}`,
            });
          }
        }
      }
    } catch {
      // Ignore batch REST polling error
    }
  }

  // 2. Check live webhook receiver for recently uploaded single events
  try {
    const apiResp = await fetch("/api/call-recordings", { cache: "no-store" });
    if (apiResp.ok) {
      const json = await apiResp.json();
      const events = Array.isArray(json?.events) ? json.events : [];
      const uid = activeState?.uid || "";
      for (const ev of events) {
        if (!ev || ev.type !== "recording") continue;
        if (ev.suppressIndividualPush) continue;
        if (uid && ev.userId && ev.userId !== uid) continue;
        const recId = ev.recordingId || ev.id;
        if (!recId) continue;
        if (ev.batchId && (await hasBeenNotified(`batch_${ev.batchId}`))) continue;
        const ageMs = ev.receivedAt ? Date.now() - new Date(ev.receivedAt).getTime() : 0;
        if (ageMs > 24 * 60 * 60 * 1000) continue;

        const caller = ev.contactName || ev.phoneNumber || "অজানা নম্বর";
        const bodyParts = [
          caller,
          directionTextBn(ev.callDirection),
          `সময়: ${formatDurationBn(ev.durationSeconds)}`,
        ];
        if (ev.deviceName || ev.deviceModel) {
          bodyParts.push(ev.deviceName || ev.deviceModel);
        }
        await showCallSyncNotification({
          dedupeId: recId,
          title: "নতুন কল রেকর্ডিং ওয়েবসাইটে এসেছে",
          body: bodyParts.join(" • "),
          recordingId: recId,
          url: `/?play=${encodeURIComponent(recId)}#cloud-vault`,
        });
      }
    }
  } catch {
    // Offline or network error
  }

  // 3. Check signed-in user's Firestore recordings directly via REST API (closed-app fallback)
  if (hasFirestoreAuth) {
    const recUrl = `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(
      activeState.projectId
    )}/databases/${encodeURIComponent(activeState.databaseId)}/documents/users/${encodeURIComponent(
      activeState.uid
    )}/recordings?pageSize=25`;

    try {
      const fsResp = await fetchFirestoreWithRefresh(recUrl);
      if (!fsResp.ok) return;

      const fsData = await fsResp.json();
      const docs = Array.isArray(fsData?.documents) ? fsData.documents.map(parseFirestoreDoc) : [];
      if (docs.length === 0) return;

      const seededUid = await getMeta("seededUid");
      if (seededUid !== activeState.uid) {
        await markIdsNotified(docs.map((d) => d.id));
        await setMeta("seededUid", activeState.uid);
        return;
      }

      for (const rec of docs) {
        const isReady =
          rec.uploadStatus === "UPLOADED" ||
          Boolean(rec.audioUrl) ||
          Number(rec.audioChunkCount || 0) > 0;
        if (!isReady) continue;

        const caller = rec.contactName || rec.phoneNumber || "অজানা নম্বর";
        const bodyParts = [
          caller,
          directionTextBn(rec.callDirection),
          `সময়: ${formatDurationBn(rec.durationSeconds)}`,
        ];
        if (rec.deviceName) bodyParts.push(rec.deviceName);

        await showCallSyncNotification({
          dedupeId: rec.id,
          title: "নতুন কল রেকর্ডিং ওয়েবসাইটে এসেছে",
          body: bodyParts.join(" • "),
          recordingId: rec.id,
          url: `/?play=${encodeURIComponent(rec.id)}#cloud-vault`,
        });
      }
    } catch {
      // Ignore background REST polling error
    }
  }
}

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches
      .open(CACHE_NAME)
      .then((cache) => cache.addAll(CORE_PRECACHE_ASSETS))
      .then(() => self.skipWaiting())
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) =>
        Promise.all(keys.filter((key) => key !== CACHE_NAME).map((key) => caches.delete(key)))
      )
      .then(() => self.clients.claim())
  );
});

self.addEventListener("message", (event) => {
  const data = event.data || {};
  if (data.type === "CALLSYNC_SYNC_STATE") {
    event.waitUntil(
      (async () => {
        if (data.state) {
          await setMeta("syncState", data.state);
          if (data.state.uid) {
            await setMeta("seededUid", data.state.uid);
            await setMeta("seededBatchUid", data.state.uid);
          }
        }
        const toSeed = [
          ...(Array.isArray(data.seedIds) ? data.seedIds : []),
          ...(Array.isArray(data.seedBatchIds)
            ? data.seedBatchIds.map((b) => `batch_${b}`)
            : []),
        ];
        if (toSeed.length > 0) {
          await markIdsNotified(toSeed);
        }
      })()
    );
  } else if (data.type === "CALLSYNC_MARK_NOTIFIED") {
    event.waitUntil(markIdsNotified(data.ids || []));
  } else if (data.type === "CALLSYNC_CHECK_NOW") {
    event.waitUntil(checkBackgroundRecordingUpdates());
  }
});

self.addEventListener("fetch", (event) => {
  const { request } = event;
  if (request.method !== "GET") {
    return;
  }

  const url = new URL(request.url);

  if (url.pathname.startsWith("/api/")) {
    event.respondWith(
      fetch(request).catch(
        () =>
          new Response(
            JSON.stringify({ ok: false, offline: true, error: "ইন্টারনেট সংযোগ নেই" }),
            {
              status: 503,
              headers: { "Content-Type": "application/json; charset=utf-8" },
            }
          )
      )
    );
    return;
  }

  if (request.mode === "navigate") {
    event.respondWith(
      fetch(request)
        .then((response) => {
          const clone = response.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(request, clone));
          return response;
        })
        .catch(async () => {
          const cached = await caches.match(request);
          return cached || caches.match(OFFLINE_URL);
        })
    );
    return;
  }

  event.respondWith(
    caches.match(request).then((cached) => {
      const networkFetch = fetch(request)
        .then((response) => {
          if (response && response.status === 200 && url.origin === self.location.origin) {
            const clone = response.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(request, clone));
          }
          return response;
        })
        .catch(() => cached);

      return cached || networkFetch;
    })
  );
});

// Background Sync: check & alert when connectivity returns even if app was closed
self.addEventListener("sync", (event) => {
  if (event.tag === "callsync-webhook-sync") {
    event.waitUntil(checkBackgroundRecordingUpdates());
  }
});

// Periodic Background Sync: keep CallSync API status & notifications fresh in background
self.addEventListener("periodicsync", (event) => {
  if (event.tag === "callsync-periodic-refresh") {
    event.waitUntil(
      Promise.allSettled([
        fetch("/api/health")
          .then((resp) => {
            if (resp.ok) {
              return caches.open(CACHE_NAME).then((cache) => cache.put("/api/health", resp));
            }
            return null;
          })
          .catch(() => null),
        checkBackgroundRecordingUpdates(),
      ])
    );
  }
});

// Web Push Notifications: fire rich notification immediately when app/website is closed
self.addEventListener("push", (event) => {
  let payload = {
    type: "recording_synced",
    title: "নতুন কল রেকর্ডিং ওয়েবসাইটে এসেছে",
    body: "নতুন কল রেকর্ডিং ক্লাউড ভল্টে সিঙ্ক হয়েছে",
    recordingId: "",
    batchId: "",
    recordingIds: [],
    isTest: false,
    url: "/#cloud-vault",
    tag: "",
  };

  if (event.data) {
    try {
      const parsed = event.data.json();
      payload = {
        type: parsed.type || payload.type,
        title: parsed.title || payload.title,
        body: parsed.body || payload.body,
        recordingId: parsed.recordingId || "",
        batchId: parsed.batchId || "",
        recordingIds: Array.isArray(parsed.recordingIds) ? parsed.recordingIds : [],
        isTest: Boolean(parsed.isTest),
        url: parsed.url || payload.url,
        tag: parsed.tag || "",
      };
    } catch {
      payload.body = event.data.text() || payload.body;
    }
  }

  const isTestPush = payload.type === "recording_test" || payload.isTest;
  const dedupeId = isTestPush
    ? ""
    : payload.batchId
    ? `batch_${payload.batchId}`
    : payload.recordingId;

  event.waitUntil(
    showCallSyncNotification({
      dedupeId,
      extraMarkIds: isTestPush ? [] : payload.recordingIds,
      force: isTestPush,
      title: payload.title,
      body: payload.body,
      recordingId: payload.recordingId,
      batchId: payload.batchId,
      url: payload.url,
      tag: payload.tag,
    })
  );
});

self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  const notifData = event.notification.data || {};
  const recordingId = String(notifData.recordingId || "").trim();
  const batchId = String(notifData.batchId || "").trim();
  const action = event.action || "open";
  const targetUrl = batchId
    ? `/?batch=${encodeURIComponent(batchId)}#cloud-vault`
    : recordingId
    ? `/?play=${encodeURIComponent(recordingId)}#cloud-vault`
    : notifData.url || "/#cloud-vault";

  event.waitUntil(
    self.clients
      .matchAll({ type: "window", includeUncontrolled: true })
      .then(async (clientsArr) => {
        for (const client of clientsArr) {
          if ("focus" in client) {
            await client.focus();
            if (batchId) {
              client.postMessage({
                type: "CALLSYNC_OPEN_BATCH",
                batchId,
              });
            } else {
              client.postMessage({
                type: "CALLSYNC_OPEN_RECORDING",
                recordingId,
                autoPlay: action === "play" || Boolean(recordingId),
              });
            }
            return client;
          }
        }
        return self.clients.openWindow(targetUrl);
      })
  );
});
