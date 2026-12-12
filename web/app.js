import { initializeApp } from "https://www.gstatic.com/firebasejs/11.6.0/firebase-app.js";
import {
  getAuth,
  GoogleAuthProvider,
  signInWithPopup,
  signInWithRedirect,
  getRedirectResult,
  signInWithEmailAndPassword,
  createUserWithEmailAndPassword,
  signOut,
  onAuthStateChanged,
} from "https://www.gstatic.com/firebasejs/11.6.0/firebase-auth.js";
import {
  initializeFirestore,
  getFirestore,
  persistentLocalCache,
  persistentMultipleTabManager,
  collection,
  getDoc,
  getDocs,
  onSnapshot,
  doc,
  setDoc,
  updateDoc,
  deleteDoc,
  writeBatch,
  serverTimestamp,
} from "https://www.gstatic.com/firebasejs/11.6.0/firebase-firestore.js";
import { renderVaultDurationChart, unmountVaultDurationChart } from "/duration-chart.js";

const FIREBASE_CONFIG = {
  apiKey: "AIzaSyAlc4yQDIYbfq4M9vgFDbumNECFsq8tNhM",
  authDomain: "gen-lang-client-0344710719.firebaseapp.com",
  projectId: "gen-lang-client-0344710719",
  storageBucket: "gen-lang-client-0344710719.firebasestorage.app",
  messagingSenderId: "6871278610",
};
const FIRESTORE_DATABASE_ID = "ai-studio-android-callsync-9258de2e-6836-47e0-8cc1-e171cb85e426";

const firebaseApp = initializeApp(FIREBASE_CONFIG);
const auth = getAuth(firebaseApp);
let db;
try {
  db = initializeFirestore(
    firebaseApp,
    {
      localCache: persistentLocalCache({
        tabManager: persistentMultipleTabManager(),
      }),
    },
    FIRESTORE_DATABASE_ID
  );
} catch {
  db = getFirestore(firebaseApp, FIRESTORE_DATABASE_ID);
}
const googleProvider = new GoogleAuthProvider();
googleProvider.setCustomParameters({ prompt: "select_account" });

// Common UI elements
const endpointUrl = `${window.location.origin}/api/call-recordings`;
const endpointCodeEl = document.getElementById("webhookEndpointCode");
const copyEndpointBtn = document.getElementById("copyEndpointBtn");
const quickPingBtn = document.getElementById("quickPingBtn");
const installPwaBtn = document.getElementById("installPwaBtn");
const pwabuilderInstallBtn = document.getElementById("pwabuilderInstallBtn");
const mobileBottomNav = document.getElementById("mobileBottomNav");
const chkManifestBadge = document.getElementById("chkManifestBadge");
const chkManifestText = document.getElementById("chkManifestText");
const refreshFeedBtn = document.getElementById("refreshFeedBtn");
const testUploadForm = document.getElementById("testUploadForm");
const sendJsonPingBtn = document.getElementById("sendJsonPingBtn");
const consoleOutput = document.getElementById("apiConsoleOutput");
const recordingsFeed = document.getElementById("recordingsFeed");
const apiStatusDot = document.getElementById("apiStatusDot");
const apiStatusText = document.getElementById("apiStatusText");
const metricGateway = document.getElementById("metricGateway");
const metricPwa = document.getElementById("metricPwa");
const metricCount = document.getElementById("metricCount");
const metricCloudCount = document.getElementById("metricCloudCount");
const blobBadge = document.getElementById("blobBadge");
const chkSwBadge = document.getElementById("chkSwBadge");
const chkSwText = document.getElementById("chkSwText");
const toastBanner = document.getElementById("toastBanner");

// Auth & Cloud Vault elements
const headerAccountBtn = document.getElementById("headerAccountBtn");
const authCard = document.getElementById("authCard");
const vaultPanel = document.getElementById("vaultPanel");
const vaultHeaderActions = document.getElementById("vaultHeaderActions");
const vaultStatusBadge = document.getElementById("vaultStatusBadge");
const googleSignInBtn = document.getElementById("googleSignInBtn");
const authNoticeBox = document.getElementById("authNoticeBox");
const tabLoginBtn = document.getElementById("tabLoginBtn");
const tabRegisterBtn = document.getElementById("tabRegisterBtn");
const emailAuthForm = document.getElementById("emailAuthForm");
const emailAuthSubmitBtn = document.getElementById("emailAuthSubmitBtn");
const authEmailInput = document.getElementById("authEmail");
const authPasswordInput = document.getElementById("authPassword");
const signOutBtn = document.getElementById("signOutBtn");

const userAvatarInitial = document.getElementById("userAvatarInitial");
const userDisplayName = document.getElementById("userDisplayName");
const userEmailLabel = document.getElementById("userEmailLabel");
const vaultTotalCount = document.getElementById("vaultTotalCount");
const vaultTotalDuration = document.getElementById("vaultTotalDuration");
const vaultPlayableCount = document.getElementById("vaultPlayableCount");
const vaultDeviceCount = document.getElementById("vaultDeviceCount");
const multiDeviceCountBadge = document.getElementById("multiDeviceCountBadge");
const multiDeviceGrid = document.getElementById("multiDeviceGrid");
const deviceFilterBar = document.getElementById("deviceFilterBar");
const remoteFolderPathBadge = document.getElementById("remoteFolderPathBadge");
const remoteSyncStatusLine = document.getElementById("remoteSyncStatusLine");
const remoteFolderSyncBtn = document.getElementById("remoteFolderSyncBtn");
const folderQuickChips = document.getElementById("folderQuickChips");
const vaultDurationChartRoot = document.getElementById("vaultDurationChartRoot");
const analyticsScopeTag = document.getElementById("analyticsScopeTag");

const nowPlayingBar = document.getElementById("nowPlayingBar");
const nowPlayingTitle = document.getElementById("nowPlayingTitle");
const nowPlayingSub = document.getElementById("nowPlayingSub");
const cloudMainAudio = document.getElementById("cloudMainAudio");
const voiceBoostBtn = document.getElementById("voiceBoostBtn");
const nowPlayingDownloadLink = document.getElementById("nowPlayingDownloadLink");
const cloudSearchInput = document.getElementById("cloudSearchInput");
const clearCloudSearchBtn = document.getElementById("clearCloudSearchBtn");
const searchResultsMeta = document.getElementById("searchResultsMeta");
const searchResultsCount = document.getElementById("searchResultsCount");
const resetVaultFiltersBtn = document.getElementById("resetVaultFiltersBtn");
const directionFilterGroup = document.getElementById("directionFilterGroup");
const tagFilterBar = document.getElementById("tagFilterBar");
const vaultBatchBar = document.getElementById("vaultBatchBar");
const selectAllFilteredCheckbox = document.getElementById("selectAllFilteredCheckbox");
const selectAllLabel = document.getElementById("selectAllLabel");
const batchActionsGroup = document.getElementById("batchActionsGroup");
const selectedCountBadge = document.getElementById("selectedCountBadge");
const batchTagBtn = document.getElementById("batchTagBtn");
const batchExportCsvBtn = document.getElementById("batchExportCsvBtn");
const batchExportJsonBtn = document.getElementById("batchExportJsonBtn");
const batchDeleteBtn = document.getElementById("batchDeleteBtn");
const clearSelectionBtn = document.getElementById("clearSelectionBtn");
const batchTagDrawer = document.getElementById("batchTagDrawer");
const closeBatchTagDrawerBtn = document.getElementById("closeBatchTagDrawerBtn");
const batchPresetTagsRow = document.getElementById("batchPresetTagsRow");
const batchCustomTagInput = document.getElementById("batchCustomTagInput");
const applyBatchTagsBtn = document.getElementById("applyBatchTagsBtn");
const cloudRecordingsList = document.getElementById("cloudRecordingsList");

const PRESET_TAGS = ["গুরুত্বপূর্ণ", "ফলো-আপ", "ক্লায়েন্ট", "অর্ডার", "ব্যক্তিগত"];
const DEVICE_FOLDER_CATEGORIES = [
  "Call Recordings",
  "Interview Recordings",
  "Meeting Recordings",
  "Standard Recordings",
];

let deferredInstallPrompt = null;
let emailAuthMode = "login";
let currentUser = null;
let unsubscribeRecordings = null;
let unsubscribeDevices = null;
let unsubscribeUserConfig = null;
let webHeartbeatTimer = null;
let remoteSyncBusy = false;
let cloudRecordings = [];
let cloudDevices = [];
let lastFilteredRecordings = [];
let activeFilter = "ALL";
let activeTagFilter = "";
let activeFolderFilter = "";
let activeDeviceFilter = "";
let searchTerm = "";
let draftEdit = null;
const selectedRecordingIds = new Set();
let batchTagDrawerOpen = false;
let batchDraftTags = [];
let batchBusy = false;
let lastVisibleRecIds = new Set();
let activePlayingRec = null;
let triedChunkFallback = false;
let voiceBoostEnabled = true;
let audioCtx = null;
let audioSourceAttached = false;
let voiceHighPass = null;
let voicePresence = null;
let voiceCompressor = null;
let voiceGainNode = null;

const localAudioPreviews = new Map();
const cloudAudioUrlCache = new Map();

if (endpointCodeEl && window.location.protocol.startsWith("http")) {
  endpointCodeEl.textContent = endpointUrl;
}

function showToast(msg) {
  if (!toastBanner) return;
  toastBanner.textContent = msg;
  toastBanner.classList.add("visible");
  window.clearTimeout(showToast._timer);
  showToast._timer = window.setTimeout(() => {
    toastBanner.classList.remove("visible");
  }, 3200);
}

function escapeHtml(str) {
  return String(str || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function formatBytes(bytes) {
  const num = Number(bytes || 0);
  if (num < 1024) return `${num} B`;
  if (num < 1024 * 1024) return `${(num / 1024).toFixed(1)} KB`;
  return `${(num / (1024 * 1024)).toFixed(2)} MB`;
}

function formatDuration(seconds) {
  const sec = Math.max(0, Math.floor(Number(seconds || 0)));
  const m = Math.floor(sec / 60);
  const s = sec % 60;
  return `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
}

function formatTimestamp(ts) {
  if (!ts) return "সময় নির্ধারিত নয়";
  const date = typeof ts.toDate === "function" ? ts.toDate() : new Date(ts);
  if (Number.isNaN(date.getTime())) return "সময় নির্ধারিত নয়";
  return date.toLocaleString("bn-BD", {
    year: "numeric",
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function showAuthNotice(htmlMessage) {
  if (!authNoticeBox) return;
  if (!htmlMessage) {
    authNoticeBox.classList.add("hidden");
    authNoticeBox.innerHTML = "";
    return;
  }
  authNoticeBox.innerHTML = htmlMessage;
  authNoticeBox.classList.remove("hidden");
}

function handleFirebaseAuthError(err) {
  const code = err?.code || "";
  const host = window.location.hostname || "callsync-ten.vercel.app";
  if (code === "auth/unauthorized-domain") {
    showAuthNotice(
      `<strong>ডোমেইন অনুমোদিত নয় (${escapeHtml(host)})</strong><br/>` +
        `Firebase Console → Authentication → Settings → Authorized domains-এ গিয়ে <code>${escapeHtml(host)}</code> যুক্ত করুন। ` +
        `<button type="button" class="btn btn-secondary btn-compact" id="copyDomainBtn" style="margin-top:8px;">ডোমেইন কপি করুন</button>`
    );
    document.getElementById("copyDomainBtn")?.addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText(host);
        showToast(`${host} কপি করা হয়েছে`);
      } catch {
        showToast("কপি করা যায়নি");
      }
    });
    return;
  }
  if (code === "auth/operation-not-allowed") {
    showAuthNotice(
      `<strong>এই লগইন পদ্ধতি চালু নেই:</strong> Firebase Console → Authentication → Sign-in method-এ গিয়ে Email/Password বা Google চালু করুন।`
    );
    return;
  }
  if (code === "auth/invalid-credential" || code === "auth/wrong-password" || code === "auth/user-not-found") {
    showAuthNotice("ইমেইল বা পাসওয়ার্ড সঠিক নয়। নতুন ব্যবহারকারী হলে <strong>নতুন একাউন্ট</strong> ট্যাবে গিয়ে অ্যাকাউন্ট তৈরি করুন।");
    return;
  }
  if (code === "auth/email-already-in-use") {
    showAuthNotice("এই ইমেইল দিয়ে আগেই একাউন্ট তৈরি করা আছে। অনুগ্রহ করে <strong>ইমেইল লগইন</strong> ট্যাব ব্যবহার করুন।");
    return;
  }
  if (code === "auth/popup-closed-by-user" || code === "auth/cancelled-popup-request") {
    showAuthNotice("Google সাইন-ইন পপআপ বন্ধ করা হয়েছিল। আবার চেষ্টা করুন।");
    return;
  }
  showAuthNotice(`লগইন ত্রুটি (${escapeHtml(code || "unknown")}): ${escapeHtml(err?.message || "আবার চেষ্টা করুন")}`);
}

function base64ToUint8Array(base64Str) {
  const bin = atob(base64Str);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i += 1) {
    bytes[i] = bin.charCodeAt(i);
  }
  return bytes;
}

async function resolveCloudAudioSource(recording, options = {}) {
  const { forceChunks = false } = options;
  if (!currentUser || !recording) return null;
  if (recording.audioUrl && !forceChunks) {
    return {
      src: recording.audioUrl,
      fileName: recording.fileName || "recording.m4a",
      sourceKind: "url",
    };
  }
  const cached = cloudAudioUrlCache.get(recording.id);
  if (cached) {
    return cached;
  }
  const chunkSnap = await getDocs(
    collection(db, "users", currentUser.uid, "recordings", recording.id, "audio_chunks")
  );
  if (chunkSnap.empty) {
    return null;
  }
  const chunks = chunkSnap.docs
    .map((d) => d.data())
    .sort((a, b) => Number(a.chunkIndex || 0) - Number(b.chunkIndex || 0));

  const byteParts = [];
  let totalBytes = 0;
  for (const ch of chunks) {
    if (ch.dataBase64) {
      const arr = base64ToUint8Array(ch.dataBase64);
      byteParts.push(arr);
      totalBytes += arr.length;
    }
  }
  if (totalBytes === 0) return null;

  const mimeType = recording.audioMimeType || chunks[0]?.mimeType || "audio/mp4";
  const blob = new Blob(byteParts, { type: mimeType });
  const objectUrl = URL.createObjectURL(blob);
  const result = {
    src: objectUrl,
    fileName: recording.fileName || "recording.m4a",
    sourceKind: "chunks",
  };
  cloudAudioUrlCache.set(recording.id, result);
  return result;
}

function directionLabel(dir) {
  if (dir === "INCOMING") return "ইনকামিং কল";
  if (dir === "OUTGOING") return "আউটগোয়িং কল";
  return "ম্যানুয়াল রেকর্ড";
}

function uploadStatusBadge(status) {
  if (status === "UPLOADED") return { cls: "", text: "ওয়েবসাইটে সিঙ্কড" };
  if (status === "UPLOADING") return { cls: "cyan", text: "আপলোড হচ্ছে" };
  if (status === "FAILED") return { cls: "coral", text: "ওয়েবহুক ব্যর্থ" };
  return { cls: "amber", text: "ক্লাউডে সংরক্ষিত" };
}

function normalizeTag(raw) {
  return String(raw || "")
    .trim()
    .replace(/^#+/, "")
    .replace(/\s+/g, " ")
    .slice(0, 32);
}

function sanitizeTagsList(tags) {
  const seen = new Set();
  const out = [];
  for (const raw of Array.isArray(tags) ? tags : []) {
    const clean = normalizeTag(raw);
    if (!clean) continue;
    const key = clean.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    out.push(clean);
    if (out.length >= 10) break;
  }
  return out;
}

function addDraftTag(rawTag) {
  if (!draftEdit) return false;
  const parts = String(rawTag || "")
    .split(/[,،\n]+/)
    .map(normalizeTag)
    .filter(Boolean);
  if (parts.length === 0) return false;

  let changed = false;
  for (const clean of parts) {
    if (draftEdit.tags.length >= 10) {
      showToast("সর্বোচ্চ ১০টি ট্যাগ যুক্ত করা যাবে");
      break;
    }
    const exists = draftEdit.tags.some((t) => t.toLowerCase() === clean.toLowerCase());
    if (!exists) {
      draftEdit.tags = [...draftEdit.tags, clean];
      changed = true;
    }
  }
  return changed;
}

function toggleDraftTag(rawTag) {
  if (!draftEdit) return;
  const clean = normalizeTag(rawTag);
  if (!clean) return;
  const exists = draftEdit.tags.some((t) => t.toLowerCase() === clean.toLowerCase());
  if (exists) {
    draftEdit.tags = draftEdit.tags.filter((t) => t.toLowerCase() !== clean.toLowerCase());
  } else {
    addDraftTag(clean);
  }
}

function renderTagFilterBar() {
  if (!tagFilterBar) return;
  const tagCounts = new Map();
  for (const rec of cloudRecordings) {
    for (const t of sanitizeTagsList(rec.tags)) {
      tagCounts.set(t, (tagCounts.get(t) || 0) + 1);
    }
  }
  if (tagCounts.size === 0) {
    activeTagFilter = "";
    tagFilterBar.classList.add("hidden");
    tagFilterBar.innerHTML = "";
    return;
  }
  if (activeTagFilter && !tagCounts.has(activeTagFilter)) {
    activeTagFilter = "";
  }
  const entries = Array.from(tagCounts.entries()).sort((a, b) => b[1] - a[1]);
  tagFilterBar.classList.remove("hidden");
  tagFilterBar.innerHTML = [
    `<button type="button" class="tag-filter-chip ${
      activeTagFilter === "" ? "active" : ""
    }" data-tag-filter="">সব ট্যাগ (${cloudRecordings.length})</button>`,
    ...entries.map(
      ([tag, count]) =>
        `<button type="button" class="tag-filter-chip ${
          activeTagFilter === tag ? "active" : ""
        }" data-tag-filter="${escapeHtml(tag)}">#${escapeHtml(tag)} (${count})</button>`
    ),
  ].join("");
}

function getOrCreateWebDeviceId() {
  const storageKey = "callsync_web_device_id";
  try {
    const existing = window.localStorage.getItem(storageKey);
    if (existing && /^[a-zA-Z0-9_-]{8,120}$/.test(existing)) {
      return existing;
    }
    const randomPart =
      typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
        ? crypto.randomUUID()
        : `${Date.now()}_${Math.random().toString(36).slice(2, 10)}`;
    const cleanId = `web_${randomPart.replace(/[^a-zA-Z0-9_-]/g, "_")}`.slice(0, 120);
    window.localStorage.setItem(storageKey, cleanId);
    return cleanId;
  } catch {
    return "web_browser_session";
  }
}

const WEB_DEVICE_ID = getOrCreateWebDeviceId();

function getWebBrowserLabel() {
  const ua = navigator.userAgent || "";
  if (/Edg\//i.test(ua)) return "Edge ওয়েব ব্রাউজার";
  if (/Chrome\//i.test(ua) && !/Edg\//i.test(ua)) return "Chrome ওয়েব ব্রাউজার";
  if (/Firefox\//i.test(ua)) return "Firefox ওয়েব ব্রাউজার";
  if (/Safari\//i.test(ua) && !/Chrome\//i.test(ua)) return "Safari ওয়েব ব্রাউজার";
  return "CallSync ওয়েব ভল্ট";
}

function resolveRecordingDeviceLabel(rec) {
  const devId = String(rec?.deviceId || "").trim();
  if (devId) {
    const matched = cloudDevices.find((d) => d.deviceId === devId || d.id === devId);
    if (matched?.deviceName) return matched.deviceName;
    if (matched?.deviceModel) return matched.deviceModel;
  }
  return String(rec?.deviceName || "").trim();
}

function getDeviceLastSeenMs(dev) {
  const ts = dev?.lastSeenAt || dev?.updatedAt;
  if (!ts) return 0;
  if (typeof ts.toMillis === "function") return ts.toMillis();
  if (typeof ts.seconds === "number") return ts.seconds * 1000;
  const parsed = new Date(ts).getTime();
  return Number.isNaN(parsed) ? 0 : parsed;
}

function getDevicePresenceBadge(dev, isSelf) {
  const lastSeenMs = getDeviceLastSeenMs(dev);
  const ageMs = lastSeenMs > 0 ? Math.max(0, Date.now() - lastSeenMs) : Number.POSITIVE_INFINITY;
  if (isSelf || (dev?.active !== false && ageMs <= 6 * 60 * 1000)) {
    return { cls: "online", text: "অনলাইন ✓" };
  }
  if (ageMs <= 24 * 60 * 60 * 1000) {
    return { cls: "recent", text: "সক্রিয়" };
  }
  return { cls: "offline", text: "অফলাইন" };
}

function renderDevicesUi() {
  const totalDevices = cloudDevices.length;
  if (vaultDeviceCount) vaultDeviceCount.textContent = String(totalDevices);
  if (multiDeviceCountBadge) multiDeviceCountBadge.textContent = `${totalDevices}টি ডিভাইস`;

  if (multiDeviceGrid) {
    if (totalDevices === 0) {
      multiDeviceGrid.innerHTML =
        '<div class="empty-feed">এখনো কোনো ডিভাইস নিবন্ধিত হয়নি। আপনার অ্যান্ড্রয়েড ফোনে একই Google অ্যাকাউন্ট দিয়ে সাইন ইন করুন।</div>';
    } else {
      multiDeviceGrid.innerHTML = cloudDevices
        .map((dev) => {
          const devId = dev.deviceId || dev.id;
          const isSelf = devId === WEB_DEVICE_ID;
          const isWeb = dev.platform === "WEB";
          const recCount = cloudRecordings.filter((r) => r.deviceId === devId).length;
          const isSelected = activeDeviceFilter === devId;
          const lastSeen = formatTimestamp(dev.lastSeenAt || dev.updatedAt);
          const presence = getDevicePresenceBadge(dev, isSelf);
          const folderLabel = String(dev.folderLabel || "").trim();
          const pendingCount = Math.max(0, Number(dev.pendingBackupCount || 0));
          const syncStatus = String(dev.remoteSyncStatus || "").trim();
          return `
            <div class="device-pill-card ${isSelf ? "is-self" : ""} ${
            isSelected ? "is-selected" : ""
          }" data-device-card="${escapeHtml(devId)}">
              <div class="device-pill-top">
                <div class="device-pill-title">
                  <span>${isWeb ? "🌐" : "📱"} ${escapeHtml(dev.deviceName || dev.deviceModel)}</span>
                  ${isSelf ? '<span class="tag">এই ব্রাউজার</span>' : ""}
                  <span class="presence-pill ${presence.cls}">${presence.text}</span>
                </div>
                <span class="tag ${isWeb ? "cyan" : ""}">${isWeb ? "ওয়েব" : `${recCount}টি কল`}</span>
              </div>
              <div class="device-pill-meta">
                <div>${escapeHtml(dev.deviceModel || "")} • ${escapeHtml(dev.osVersion || "")}</div>
                <div>শেষ সক্রিয়: ${escapeHtml(lastSeen)}${
            !isWeb ? ` • ${dev.autoRecordEnabled ? "অটো-রেকর্ড চালু" : "অটো-রেকর্ড বন্ধ"}` : ""
          }</div>
                ${
                  !isWeb && (folderLabel || pendingCount > 0)
                    ? `<div class="device-pill-badges">
                        ${
                          folderLabel
                            ? `<span class="tag cyan">📁 ${escapeHtml(folderLabel)}</span>`
                            : ""
                        }
                        ${
                          pendingCount > 0
                            ? `<span class="tag amber">⏳ ${pendingCount}টি ব্যাকআপ বাকি</span>`
                            : ""
                        }
                      </div>`
                    : ""
                }
                ${
                  !isWeb && syncStatus
                    ? `<div style="margin-top:4px;color:var(--emerald-bright);">${escapeHtml(
                        syncStatus
                      )}</div>`
                    : ""
                }
              </div>
              <div class="device-pill-actions">
                ${
                  !isWeb
                    ? `<button type="button" class="btn btn-secondary btn-compact" data-device-action="filter" data-device-id="${escapeHtml(
                        devId
                      )}">${isSelected ? "সব দেখান" : `কল দেখুন (${recCount})`}</button>
                      <button type="button" class="btn btn-secondary btn-compact" data-device-action="toggle-auto-record" data-device-id="${escapeHtml(
                        devId
                      )}">${dev.autoRecordEnabled ? "অটো-রেকর্ড: চালু ✓" : "অটো-রেকর্ড: বন্ধ"}</button>
                      <button type="button" class="btn btn-ghost btn-compact" data-device-action="sync-device" data-device-id="${escapeHtml(
                        devId
                      )}">ফোন সিঙ্ক</button>`
                    : ""
                }
                <button type="button" class="btn btn-secondary btn-compact" data-device-action="rename" data-device-id="${escapeHtml(
                  devId
                )}">নাম দিন</button>
                ${
                  !isSelf
                    ? `<button type="button" class="btn btn-danger btn-compact" data-device-action="remove" data-device-id="${escapeHtml(
                        devId
                      )}">সরান</button>`
                    : ""
                }
              </div>
            </div>
          `;
        })
        .join("");
    }
  }

  if (deviceFilterBar) {
    const recDeviceMap = new Map();
    for (const rec of cloudRecordings) {
      const devId = String(rec.deviceId || "").trim();
      if (!devId) continue;
      const label = resolveRecordingDeviceLabel(rec) || `ফোন (${devId.slice(0, 6)})`;
      const prev = recDeviceMap.get(devId);
      recDeviceMap.set(devId, { label, count: (prev?.count || 0) + 1 });
    }
    if (recDeviceMap.size === 0) {
      activeDeviceFilter = "";
      deviceFilterBar.classList.add("hidden");
      deviceFilterBar.innerHTML = "";
    } else {
      if (activeDeviceFilter && !recDeviceMap.has(activeDeviceFilter)) {
        activeDeviceFilter = "";
      }
      deviceFilterBar.classList.remove("hidden");
      deviceFilterBar.innerHTML = [
        `<button type="button" class="tag-filter-chip ${
          activeDeviceFilter === "" ? "active" : ""
        }" data-device-filter="">সব ডিভাইস (${cloudRecordings.length})</button>`,
        ...Array.from(recDeviceMap.entries()).map(
          ([devId, info]) =>
            `<button type="button" class="tag-filter-chip ${
              activeDeviceFilter === devId ? "active" : ""
            }" data-device-filter="${escapeHtml(devId)}">📱 ${escapeHtml(info.label)} (${info.count})</button>`
        ),
      ].join("");
    }
  }
}

function renderCloudRecordings() {
  if (!cloudRecordingsList) return;

  renderDevicesUi();
  renderFolderQuickChips();
  renderTagFilterBar();

  const totalSec = cloudRecordings.reduce((acc, r) => acc + Number(r.durationSeconds || 0), 0);
  const playableCount = cloudRecordings.filter(
    (r) => Boolean(r.audioUrl) || Number(r.audioChunkCount || 0) > 0
  ).length;

  if (metricCloudCount) metricCloudCount.textContent = String(cloudRecordings.length);
  if (vaultTotalCount) vaultTotalCount.textContent = String(cloudRecordings.length);
  if (vaultTotalDuration) vaultTotalDuration.textContent = formatDuration(totalSec);
  if (vaultPlayableCount) vaultPlayableCount.textContent = String(playableCount);

  const q = searchTerm.trim().toLowerCase();
  const qTokens = q ? q.split(/\s+/).filter(Boolean) : [];
  const qDigits = q.replace(/\D/g, "");

  const filtered = cloudRecordings.filter((rec) => {
    const recTags = sanitizeTagsList(rec.tags);
    const hasNotesOrTags = Boolean(String(rec.notes || "").trim()) || recTags.length > 0;
    if (activeFilter === "HAS_NOTES") {
      if (!hasNotesOrTags) return false;
    } else if (activeFilter !== "ALL" && rec.callDirection !== activeFilter) {
      return false;
    }
    if (activeFolderFilter && !matchesFolderCategory(rec, activeFolderFilter)) {
      return false;
    }
    if (
      activeTagFilter &&
      !recTags.some((t) => t.toLowerCase() === activeTagFilter.toLowerCase())
    ) {
      return false;
    }
    if (activeDeviceFilter && rec.deviceId !== activeDeviceFilter) {
      return false;
    }
    if (qTokens.length === 0) return true;
    const deviceLabel = resolveRecordingDeviceLabel(rec);
    const hay = [
      rec.contactName,
      rec.phoneNumber,
      rec.fileName,
      rec.notes,
      rec.callDirection,
      deviceLabel,
      ...recTags,
    ]
      .join(" ")
      .toLowerCase();
    const phoneDigits = String(rec.phoneNumber || "").replace(/\D/g, "");
    return qTokens.every((tok) => {
      const tokDigits = tok.replace(/\D/g, "");
      if (hay.includes(tok)) return true;
      if (tokDigits.length >= 2 && phoneDigits.includes(tokDigits)) return true;
      if (qDigits.length >= 2 && phoneDigits.includes(qDigits)) return true;
      return false;
    });
  });

  const hasActiveFilter = Boolean(
    q || activeFilter !== "ALL" || activeTagFilter || activeFolderFilter || activeDeviceFilter
  );
  clearCloudSearchBtn?.classList.toggle("hidden", !searchTerm);
  if (searchResultsMeta) {
    if (hasActiveFilter && cloudRecordings.length > 0) {
      searchResultsMeta.classList.remove("hidden");
      if (searchResultsCount) {
        searchResultsCount.textContent = `${filtered.length}টি রেকর্ডিং মিলেছে (মোট ${cloudRecordings.length}টির মধ্যে)`;
      }
    } else {
      searchResultsMeta.classList.add("hidden");
    }
  }

  if (analyticsScopeTag) {
    analyticsScopeTag.textContent = hasActiveFilter
      ? `ফিল্টারকৃত: ${filtered.length}টি কল`
      : `সকল কল: ${cloudRecordings.length}টি`;
  }
  renderVaultDurationChart(vaultDurationChartRoot, filtered, {
    totalCount: cloudRecordings.length,
    isFiltered: hasActiveFilter,
  });

  lastFilteredRecordings = filtered;
  const existingIds = new Set(cloudRecordings.map((r) => r.id));
  for (const sid of Array.from(selectedRecordingIds)) {
    if (!existingIds.has(sid)) selectedRecordingIds.delete(sid);
  }
  updateBatchSelectionBar();

  if (filtered.length === 0) {
    lastVisibleRecIds = new Set();
    cloudRecordingsList.innerHTML =
      cloudRecordings.length === 0
        ? '<div class="empty-feed">এই অ্যাকাউন্টে এখনো কোনো মোবাইল কল রেকর্ডিং আসেনি। CallSync অ্যাপ দিয়ে কল রেকর্ড করুন!</div>'
        : '<div class="empty-feed">খোঁজা কীওয়ার্ড বা ফিল্টারের সাথে কোনো কল রেকর্ডিং মেলেনি।</div>';
    return;
  }

  const highlightText = (rawText) => {
    const raw = String(rawText || "");
    if (!qTokens.length) return escapeHtml(raw);
    const escapedTokens = qTokens
      .map((t) => t.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"))
      .filter(Boolean);
    if (!escapedTokens.length) return escapeHtml(raw);
    const re = new RegExp(`(${escapedTokens.join("|")})`, "gi");
    return raw
      .split(re)
      .map((part, i) =>
        i % 2 === 1 ? `<mark class="search-hl">${escapeHtml(part)}</mark>` : escapeHtml(part)
      )
      .join("");
  };

  const suggestedTags = sanitizeTagsList([
    ...PRESET_TAGS,
    ...cloudRecordings.flatMap((r) => sanitizeTagsList(r.tags)),
  ]);

  let enterIdx = 0;
  cloudRecordingsList.innerHTML = filtered
    .map((rec) => {
      const displayTitle = rec.contactName || rec.phoneNumber || "অজানা নম্বর";
      const titleHtml = highlightText(displayTitle);
      const phoneHtml = highlightText(rec.phoneNumber || "");
      const hasAudio = Boolean(rec.audioUrl) || Number(rec.audioChunkCount || 0) > 0;
      const statusBadge = uploadStatusBadge(rec.uploadStatus);
      const recTags = sanitizeTagsList(rec.tags);
      const notesHtml = rec.notes ? highlightText(rec.notes) : "";
      const deviceLabel = resolveRecordingDeviceLabel(rec);
      const isEditing = draftEdit && draftEdit.id === rec.id;
      const isSelected = selectedRecordingIds.has(rec.id);
      const isEntering = !lastVisibleRecIds.has(rec.id);
      const enterDelayMs = isEntering ? Math.min(enterIdx++, 8) * 38 : 0;

      return `
        <article class="rec-card ${isSelected ? "is-selected" : ""} ${
        isEntering ? "rec-card-enter" : ""
      }" ${isEntering ? `style="--enter-delay:${enterDelayMs}ms;"` : ""} data-rec-id="${escapeHtml(
        rec.id
      )}">
          <div class="rec-card-head">
            <div class="rec-card-head-left">
              <label class="rec-select-label" title="সিলেক্ট করুন">
                <input type="checkbox" class="rec-checkbox" data-select-rec="${escapeHtml(rec.id)}" ${
                  isSelected ? "checked" : ""
                } aria-label="${escapeHtml(displayTitle)} সিলেক্ট করুন" />
              </label>
              <div>
                <div class="rec-caller">${titleHtml}</div>
                <div class="rec-phone">${phoneHtml}</div>
              </div>
            </div>
            <div class="rec-badges">
              <span class="tag cyan">${escapeHtml(directionLabel(rec.callDirection))}</span>
              ${deviceLabel ? `<span class="tag">📱 ${highlightText(deviceLabel)}</span>` : ""}
              <span class="tag ${statusBadge.cls}">${escapeHtml(statusBadge.text)}</span>
              ${rec._pendingSync ? '<span class="tag amber">সিঙ্ক হচ্ছে...</span>' : ""}
            </div>
          </div>

          <div class="rec-meta-row">
            <span>সময়: ${escapeHtml(formatDuration(rec.durationSeconds))}</span>
            <span>সাইজ: ${escapeHtml(formatBytes(rec.fileSizeBytes))}</span>
            <span>তারিখ: ${escapeHtml(formatTimestamp(rec.createdAt))}</span>
          </div>

          <div class="feed-sub" style="font-family:var(--font-mono);font-size:0.78rem;">
            ${escapeHtml(rec.fileName || "recording.m4a")} • ${
              hasAudio
                ? "ফোনে গোপন ভল্টে + ওয়েবসাইটে শোনার জন্য প্রস্তুত ✓"
                : "ফোনে গোপন ভল্টে আছে • ওয়েবে সিঙ্ক অপেক্ষমাণ"
            }
          </div>

          ${
            rec.serverResponse && String(rec.serverResponse).includes("Android")
              ? `<div class="feed-sub" style="color:var(--amber);font-size:0.8rem;">⚠ ${escapeHtml(
                  rec.serverResponse
                )}</div>`
              : ""
          }

          ${
            recTags.length > 0
              ? `<div class="rec-tags-row">${recTags
                  .map(
                    (tag) =>
                      `<button type="button" class="rec-tag-pill ${
                        activeTagFilter === tag ? "active" : ""
                      }" data-action="filter-tag" data-tag="${escapeHtml(tag)}">#${highlightText(
                        tag
                      )}</button>`
                  )
                  .join("")}</div>`
              : ""
          }

          ${notesHtml ? `<div class="rec-notes">নোট: ${notesHtml}</div>` : ""}

          ${
            isEditing
              ? `
            <form class="rec-edit-form" data-edit-form="${escapeHtml(rec.id)}">
              <div class="rec-edit-label-row">
                <span>কন্ট্যাক্ট নাম</span>
              </div>
              <input type="text" name="contactName" placeholder="কন্ট্যাক্ট নাম" value="${escapeHtml(
                draftEdit.contactName
              )}" maxlength="100" />

              <div class="rec-edit-label-row">
                <span>সার্চেবল নোট</span>
                <span data-notes-counter>${draftEdit.notes.length}/500</span>
              </div>
              <textarea name="notes" rows="3" placeholder="এই কল সম্পর্কে বিস্তারিত নোট লিখুন (পরে নোট দিয়ে সার্চ করা যাবে)..." maxlength="500">${escapeHtml(
                draftEdit.notes
              )}</textarea>

              <div class="rec-edit-label-row">
                <span>ট্যাগ যুক্ত করুন (কমা দিয়ে একাধিক, সর্বোচ্চ ১০টি)</span>
                <span>${draftEdit.tags.length}/10</span>
              </div>
              <div class="tag-preset-row">
                ${suggestedTags.map((preset) => {
                  const selected = draftEdit.tags.some(
                    (t) => t.toLowerCase() === preset.toLowerCase()
                  );
                  return `<button type="button" class="tag-preset-btn ${
                    selected ? "selected" : ""
                  }" data-action="toggle-preset-tag" data-tag="${escapeHtml(preset)}">${
                    selected ? "✓ " : "+ "
                  }${escapeHtml(preset)}</button>`;
                }).join("")}
              </div>

              <div class="tag-add-row">
                <input type="text" name="newTag" placeholder="কাস্টম ট্যাগ (যেমন: পেমেন্ট, জরুরি)..." maxlength="64" />
                <button type="button" class="btn btn-secondary btn-compact" data-action="add-tag">যোগ করুন</button>
              </div>

              ${
                draftEdit.tags.length > 0
                  ? `<div class="tag-draft-list">${draftEdit.tags
                      .map(
                        (tag) =>
                          `<span class="tag-draft-chip">#${escapeHtml(
                            tag
                          )} <button type="button" aria-label="ট্যাগ সরান" data-action="remove-tag" data-tag="${escapeHtml(
                            tag
                          )}">×</button></span>`
                      )
                      .join("")}</div>`
                  : ""
              }

              <div style="display:flex;gap:8px;margin-top:4px;">
                <button type="submit" class="btn btn-primary btn-compact">সংরক্ষণ করুন</button>
                <button type="button" class="btn btn-secondary btn-compact" data-action="cancel-edit">বাতিল</button>
              </div>
            </form>
          `
              : ""
          }

          <div class="rec-actions">
            <button type="button" class="btn btn-primary btn-compact" data-action="play" ${
              hasAudio ? "" : "disabled"
            }>
              ${hasAudio ? "শুনুন (Play)" : "অডিও নেই"}
            </button>
            ${
              hasAudio
                ? `<button type="button" class="btn btn-secondary btn-compact" data-action="download">ডাউনলোড</button>`
                : ""
            }
            <button type="button" class="btn btn-secondary btn-compact" data-action="edit">নোট ও ট্যাগ</button>
            <button type="button" class="btn btn-danger btn-compact" data-action="delete">মুছুন</button>
          </div>
        </article>
      `;
    })
    .join("");
  lastVisibleRecIds = new Set(filtered.map((r) => r.id));
}

function subscribeUserRecordings(user) {
  if (unsubscribeRecordings) {
    unsubscribeRecordings();
    unsubscribeRecordings = null;
  }
  const colRef = collection(db, "users", user.uid, "recordings");
  unsubscribeRecordings = onSnapshot(
    colRef,
    { includeMetadataChanges: true },
    (snapshot) => {
      if (vaultStatusBadge) {
        if (snapshot.metadata.hasPendingWrites) {
          vaultStatusBadge.textContent = "ক্লাউডে সিঙ্ক হচ্ছে...";
          vaultStatusBadge.className = "tag amber";
        } else if (snapshot.metadata.fromCache) {
          vaultStatusBadge.textContent = "অফলাইন ক্যাশ";
          vaultStatusBadge.className = "tag amber";
        } else {
          vaultStatusBadge.textContent = "সব ডিভাইসে সিঙ্কড ✓";
          vaultStatusBadge.className = "tag cyan";
        }
      }
      cloudRecordings = snapshot.docs
        .map((docSnap) => ({
          id: docSnap.id,
          ...docSnap.data(),
          _pendingSync: docSnap.metadata.hasPendingWrites,
        }))
        .sort((a, b) => {
          const tA = a.createdAt?.toMillis?.() || Date.now();
          const tB = b.createdAt?.toMillis?.() || Date.now();
          return tB - tA;
        });
      renderCloudRecordings();
    },
    (error) => {
      console.error("Firestore recordings listener error:", error);
      if (vaultStatusBadge) {
        vaultStatusBadge.textContent = "সিঙ্ক ত্রুটি";
        vaultStatusBadge.className = "tag coral";
      }
      if (cloudRecordingsList) {
        cloudRecordingsList.innerHTML = `<div class="empty-feed">ডাটাবেস থেকে রেকর্ডিং লোড করা যায়নি: ${escapeHtml(
          error.message
        )}</div>`;
      }
    }
  );
}

async function registerWebDeviceHeartbeat(user) {
  if (!user) return;
  const devRef = doc(db, "users", user.uid, "devices", WEB_DEVICE_ID);
  const browserLabel = getWebBrowserLabel();
  const osLabel = String(navigator.userAgentData?.platform || navigator.platform || "Web Browser").slice(0, 60);
  try {
    const snap = await getDoc(devRef);
    if (!snap.exists()) {
      await setDoc(devRef, {
        userId: user.uid,
        deviceId: WEB_DEVICE_ID,
        deviceName: browserLabel,
        deviceModel: "PWA Web Vault",
        osVersion: osLabel,
        platform: "WEB",
        autoRecordEnabled: false,
        active: true,
        createdAt: serverTimestamp(),
        lastSeenAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    } else {
      await updateDoc(devRef, {
        deviceModel: "PWA Web Vault",
        osVersion: osLabel,
        platform: "WEB",
        active: true,
        lastSeenAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    }
  } catch (err) {
    console.warn("Web device registration skipped:", err);
  }
}

function subscribeUserDevices(user) {
  if (unsubscribeDevices) {
    unsubscribeDevices();
    unsubscribeDevices = null;
  }
  const devColRef = collection(db, "users", user.uid, "devices");
  unsubscribeDevices = onSnapshot(
    devColRef,
    { includeMetadataChanges: true },
    (snapshot) => {
      cloudDevices = snapshot.docs
        .map((docSnap) => ({
          id: docSnap.id,
          ...docSnap.data(),
        }))
        .sort((a, b) => {
          const tA = a.lastSeenAt?.toMillis?.() || a.updatedAt?.toMillis?.() || 0;
          const tB = b.lastSeenAt?.toMillis?.() || b.updatedAt?.toMillis?.() || 0;
          return tB - tA;
        });
      renderCloudRecordings();
    },
    (error) => {
      console.warn("Firestore devices listener error:", error);
    }
  );
}

function matchesFolderCategory(rec, folderName) {
  const target = String(folderName || "").trim().toLowerCase();
  if (!target) return true;
  const tags = sanitizeTagsList(rec?.tags).map((t) => t.toLowerCase());
  if (tags.includes(target)) return true;
  const hay = `${rec?.phoneNumber || ""} ${rec?.notes || ""}`.toLowerCase();
  if (hay.includes(target)) return true;
  return false;
}

function renderFolderQuickChips() {
  if (!folderQuickChips) return;
  const known = [...DEVICE_FOLDER_CATEGORIES];
  for (const rec of cloudRecordings) {
    for (const tag of sanitizeTagsList(rec.tags)) {
      if (
        /recordings$/i.test(tag) &&
        !known.some((k) => k.toLowerCase() === tag.toLowerCase())
      ) {
        known.push(tag);
      }
    }
  }
  folderQuickChips.innerHTML = [
    `<button class="tag-filter-chip ${
      activeFolderFilter === "" ? "active" : ""
    }" type="button" data-folder-filter="">সব ফোল্ডার (${cloudRecordings.length})</button>`,
    ...known.map((folder) => {
      const count = cloudRecordings.filter((r) => matchesFolderCategory(r, folder)).length;
      const isActive = activeFolderFilter.toLowerCase() === folder.toLowerCase();
      return `<button class="tag-filter-chip ${
        isActive ? "active" : ""
      }" type="button" data-folder-filter="${escapeHtml(folder)}">📁 ${escapeHtml(
        folder
      )} (${count})</button>`;
    }),
  ].join("");
}

function subscribeUserConfig(user) {
  if (unsubscribeUserConfig) {
    unsubscribeUserConfig();
    unsubscribeUserConfig = null;
  }
  const userRef = doc(db, "users", user.uid);
  unsubscribeUserConfig = onSnapshot(
    userRef,
    (snap) => {
      const data = snap.exists() ? snap.data() : null;
      const folderLabel = String(data?.remoteSyncFolderLabel || "").trim();
      const syncStatus = String(data?.remoteSyncStatus || "").trim();

      if (remoteFolderPathBadge) {
        if (folderLabel) {
          remoteFolderPathBadge.textContent = `ফোন ফোল্ডার: ${folderLabel} ✓`;
          remoteFolderPathBadge.className = "tag";
        } else {
          remoteFolderPathBadge.textContent = "ফোনে ফোল্ডার সংযুক্ত নয়";
          remoteFolderPathBadge.className = "tag amber";
        }
      }

      if (remoteSyncStatusLine) {
        if (syncStatus) {
          remoteSyncStatusLine.textContent = `সর্বশেষ স্ট্যাটাস: ${syncStatus}`;
        } else if (folderLabel) {
          remoteSyncStatusLine.textContent = `সংযুক্ত ফোল্ডার (${folderLabel}) থেকে কল, ইন্টারভিউ, মিটিং ও স্ট্যান্ডার্ড রেকর্ডিং সিঙ্ক করতে ডান পাশের বাটনে চাপুন।`;
        } else {
          remoteSyncStatusLine.textContent =
            "অ্যান্ড্রয়েড CallSync অ্যাপ থেকে একবার Music/Recordings ফোল্ডার সিলেক্ট করলে এখান থেকেই সরাসরি সব রেকর্ড আনতে পারবেন।";
        }
      }
    },
    (err) => {
      console.warn("User config listener error:", err);
    }
  );
}

async function triggerRemotePhoneFolderSync() {
  if (!currentUser || remoteSyncBusy) return;
  remoteSyncBusy = true;
  if (remoteFolderSyncBtn) {
    remoteFolderSyncBtn.disabled = true;
    remoteFolderSyncBtn.textContent = "ফোনে সিগন্যাল পাঠানো হচ্ছে...";
  }
  const userRef = doc(db, "users", currentUser.uid);
  const nonce = Date.now();
  try {
    const snap = await getDoc(userRef);
    if (!snap.exists()) {
      await setDoc(userRef, {
        userId: currentUser.uid,
        email: (currentUser.email || "").slice(0, 150),
        displayName: (currentUser.displayName || "").slice(0, 100),
        webhookUrl: `${window.location.origin}/api/call-recordings`,
        webhookAuthToken: "",
        autoRecordCalls: true,
        autoUploadToWebsite: true,
        audioQuality: "HIGH",
        remoteSyncNonce: nonce,
        remoteSyncStatus: "ওয়েবসাইট থেকে রিমোট সিঙ্ক অনুরোধ পাঠানো হয়েছে...",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    } else {
      await updateDoc(userRef, {
        remoteSyncNonce: nonce,
        remoteSyncStatus: "ওয়েবসাইট থেকে রিমোট সিঙ্ক অনুরোধ পাঠানো হয়েছে...",
        updatedAt: serverTimestamp(),
      });
    }
    showToast("ফোনে রিমোট সিঙ্ক অনুরোধ পাঠানো হয়েছে — ফোন অনলাইন থাকলে অডিও চলে আসবে ✓");
  } catch (err) {
    showToast(`রিমোট সিঙ্ক অনুরোধ ব্যর্থ: ${err.message}`);
  } finally {
    window.setTimeout(() => {
      remoteSyncBusy = false;
      if (remoteFolderSyncBtn) {
        remoteFolderSyncBtn.disabled = false;
        remoteFolderSyncBtn.textContent = "ফোন থেকে নতুন রেকর্ড আনুন";
      }
    }, 2200);
  }
}

remoteFolderSyncBtn?.addEventListener("click", triggerRemotePhoneFolderSync);

folderQuickChips?.addEventListener("click", (e) => {
  const btn = e.target.closest("button[data-folder-filter]");
  if (!btn) return;
  const target = btn.dataset.folderFilter || "";
  activeFolderFilter = activeFolderFilter === target ? "" : target;
  renderCloudRecordings();
});

function startWebHeartbeat(user) {
  stopWebHeartbeat();
  if (!user) return;
  registerWebDeviceHeartbeat(user);
  webHeartbeatTimer = window.setInterval(() => {
    if (currentUser && document.visibilityState === "visible") {
      registerWebDeviceHeartbeat(currentUser);
    }
  }, 4 * 60 * 1000);
}

function stopWebHeartbeat() {
  if (webHeartbeatTimer !== null) {
    window.clearInterval(webHeartbeatTimer);
    webHeartbeatTimer = null;
  }
}

document.addEventListener("visibilitychange", () => {
  if (currentUser && document.visibilityState === "visible") {
    registerWebDeviceHeartbeat(currentUser);
  }
});

function updateAuthUI(user) {
  currentUser = user || null;
  if (currentUser) {
    authCard?.classList.add("hidden");
    vaultPanel?.classList.remove("hidden");
    vaultHeaderActions?.classList.remove("hidden");
    showAuthNotice("");

    const display = currentUser.displayName || currentUser.email?.split("@")[0] || "CallSync User";
    if (userDisplayName) userDisplayName.textContent = display;
    if (userEmailLabel) userEmailLabel.textContent = currentUser.email || currentUser.uid;
    if (userAvatarInitial) userAvatarInitial.textContent = display.charAt(0).toUpperCase();
    if (headerAccountBtn) headerAccountBtn.textContent = display.split(" ")[0];

    startWebHeartbeat(currentUser);
    subscribeUserConfig(currentUser);
    subscribeUserDevices(currentUser);
    subscribeUserRecordings(currentUser);
  } else {
    stopWebHeartbeat();
    if (unsubscribeRecordings) {
      unsubscribeRecordings();
      unsubscribeRecordings = null;
    }
    if (unsubscribeDevices) {
      unsubscribeDevices();
      unsubscribeDevices = null;
    }
    if (unsubscribeUserConfig) {
      unsubscribeUserConfig();
      unsubscribeUserConfig = null;
    }
    cloudRecordings = [];
    cloudDevices = [];
    activeDeviceFilter = "";
    activeFolderFilter = "";
    lastFilteredRecordings = [];
    lastVisibleRecIds = new Set();
    selectedRecordingIds.clear();
    batchTagDrawerOpen = false;
    batchDraftTags = [];
    updateBatchSelectionBar();
    unmountVaultDurationChart();
    if (metricCloudCount) metricCloudCount.textContent = "—";
    if (headerAccountBtn) headerAccountBtn.textContent = "লগইন";
    nowPlayingBar?.classList.add("hidden");
    nowPlayingBar?.classList.remove("entering", "is-playing", "is-leaving");
    if (cloudMainAudio) {
      cloudMainAudio.pause();
      cloudMainAudio.removeAttribute("src");
    }
    vaultPanel?.classList.add("hidden");
    vaultHeaderActions?.classList.add("hidden");
    authCard?.classList.remove("hidden");
  }
}

// Handle Google redirect sign-in result if popup fell back to redirect
getRedirectResult(auth).catch((err) => {
  if (err) handleFirebaseAuthError(err);
});

onAuthStateChanged(auth, (user) => {
  updateAuthUI(user);
});

googleSignInBtn?.addEventListener("click", async () => {
  showAuthNotice("");
  googleSignInBtn.disabled = true;
  try {
    await signInWithPopup(auth, googleProvider);
    showToast("সফলভাবে লগইন হয়েছে!");
  } catch (err) {
    if (err?.code === "auth/popup-blocked") {
      try {
        await signInWithRedirect(auth, googleProvider);
        return;
      } catch (redirErr) {
        handleFirebaseAuthError(redirErr);
      }
    } else {
      handleFirebaseAuthError(err);
    }
  } finally {
    googleSignInBtn.disabled = false;
  }
});

function setEmailAuthTab(mode) {
  emailAuthMode = mode;
  tabLoginBtn?.classList.toggle("active", mode === "login");
  tabRegisterBtn?.classList.toggle("active", mode === "register");
  if (emailAuthSubmitBtn) {
    emailAuthSubmitBtn.textContent =
      mode === "login" ? "ইমেইল দিয়ে লগইন করুন" : "নতুন একাউন্ট তৈরি করুন";
  }
  if (authPasswordInput) {
    authPasswordInput.autocomplete = mode === "login" ? "current-password" : "new-password";
  }
}

tabLoginBtn?.addEventListener("click", () => setEmailAuthTab("login"));
tabRegisterBtn?.addEventListener("click", () => setEmailAuthTab("register"));

emailAuthForm?.addEventListener("submit", async (e) => {
  e.preventDefault();
  showAuthNotice("");
  const email = authEmailInput?.value?.trim() || "";
  const password = authPasswordInput?.value || "";
  if (!email || password.length < 6) {
    showAuthNotice("সঠিক ইমেইল এবং কমপক্ষে ৬ অক্ষরের পাসওয়ার্ড দিন।");
    return;
  }
  if (emailAuthSubmitBtn) emailAuthSubmitBtn.disabled = true;
  try {
    if (emailAuthMode === "register") {
      await createUserWithEmailAndPassword(auth, email, password);
      showToast("নতুন অ্যাকাউন্ট তৈরি ও লগইন সফল!");
    } else {
      await signInWithEmailAndPassword(auth, email, password);
      showToast("ইমেইল লগইন সফল হয়েছে!");
    }
  } catch (err) {
    handleFirebaseAuthError(err);
  } finally {
    if (emailAuthSubmitBtn) emailAuthSubmitBtn.disabled = false;
  }
});

signOutBtn?.addEventListener("click", async () => {
  await signOut(auth);
  showToast("সাইন আউট সম্পন্ন হয়েছে");
});

function revealNowPlayingBar() {
  if (!nowPlayingBar) return;
  nowPlayingBar.classList.remove("is-leaving", "entering", "hidden");
  // Force reflow so switching recordings replays the subtle entrance smoothly
  void nowPlayingBar.offsetWidth;
  nowPlayingBar.classList.add("entering");
}

nowPlayingBar?.addEventListener("animationend", (e) => {
  if (e.animationName === "nowPlayingSlideIn") {
    nowPlayingBar.classList.remove("entering");
  } else if (e.animationName === "nowPlayingSlideOut") {
    nowPlayingBar.classList.add("hidden");
    nowPlayingBar.classList.remove("is-leaving", "entering", "is-playing");
  }
});

function applyVoiceBoostParams() {
  if (!audioCtx || !voiceHighPass || !voicePresence || !voiceCompressor || !voiceGainNode) return;
  const now = audioCtx.currentTime;
  if (voiceBoostEnabled) {
    voiceHighPass.frequency.setValueAtTime(120, now);
    voicePresence.gain.setValueAtTime(3.5, now);
    voiceCompressor.threshold.setValueAtTime(-34, now);
    voiceCompressor.knee.setValueAtTime(18, now);
    voiceCompressor.ratio.setValueAtTime(6, now);
    voiceGainNode.gain.setValueAtTime(2.2, now);
  } else {
    voiceHighPass.frequency.setValueAtTime(10, now);
    voicePresence.gain.setValueAtTime(0, now);
    voiceCompressor.threshold.setValueAtTime(0, now);
    voiceCompressor.knee.setValueAtTime(0, now);
    voiceCompressor.ratio.setValueAtTime(1, now);
    voiceGainNode.gain.setValueAtTime(1.0, now);
  }
}

function updateVoiceBoostButtonUi() {
  if (!voiceBoostBtn) return;
  voiceBoostBtn.classList.toggle("is-boosted", voiceBoostEnabled);
  voiceBoostBtn.setAttribute("aria-pressed", voiceBoostEnabled ? "true" : "false");
  voiceBoostBtn.textContent = voiceBoostEnabled ? "ভয়েস বুস্ট ✓" : "ভয়েস বুস্ট: বন্ধ";
}

function syncWebAudioVoiceBoost(srcUrl) {
  const isCorsSafeSource =
    typeof srcUrl === "string" &&
    (srcUrl.startsWith("blob:") || srcUrl.startsWith(window.location.origin));
  if (!cloudMainAudio || !isCorsSafeSource) return;

  const AudioCtx = window.AudioContext || window.webkitAudioContext;
  if (!AudioCtx) return;

  try {
    if (!audioCtx) {
      audioCtx = new AudioCtx();
    }
    if (audioCtx.state === "suspended") {
      audioCtx.resume().catch(() => {});
    }
    if (!audioSourceAttached) {
      const source = audioCtx.createMediaElementSource(cloudMainAudio);
      voiceHighPass = audioCtx.createBiquadFilter();
      voiceHighPass.type = "highpass";
      voiceHighPass.Q.value = 0.7;

      voicePresence = audioCtx.createBiquadFilter();
      voicePresence.type = "peaking";
      voicePresence.frequency.value = 2400;
      voicePresence.Q.value = 1.1;

      voiceCompressor = audioCtx.createDynamicsCompressor();
      voiceCompressor.attack.value = 0.004;
      voiceCompressor.release.value = 0.18;

      voiceGainNode = audioCtx.createGain();

      source.connect(voiceHighPass);
      voiceHighPass.connect(voicePresence);
      voicePresence.connect(voiceCompressor);
      voiceCompressor.connect(voiceGainNode);
      voiceGainNode.connect(audioCtx.destination);
      audioSourceAttached = true;
    }
    applyVoiceBoostParams();
  } catch (err) {
    console.warn("WebAudio voice boost unavailable:", err);
  }
}

voiceBoostBtn?.addEventListener("click", () => {
  voiceBoostEnabled = !voiceBoostEnabled;
  updateVoiceBoostButtonUi();
  if (cloudMainAudio?.src) {
    syncWebAudioVoiceBoost(cloudMainAudio.src);
  } else {
    applyVoiceBoostParams();
  }
  showToast(
    voiceBoostEnabled
      ? "ভয়েস বুস্ট চালু — কল রেকর্ডের কথা আরও স্পষ্ট হবে"
      : "ভয়েস বুস্ট বন্ধ (সাধারণ সাউন্ড)"
  );
});

cloudMainAudio?.addEventListener("play", () => {
  nowPlayingBar?.classList.add("is-playing");
  if (nowPlayingBadge) nowPlayingBadge.textContent = "এখন চলছে";
  if (audioCtx?.state === "suspended") {
    audioCtx.resume().catch(() => {});
  }
});

cloudMainAudio?.addEventListener("playing", () => {
  nowPlayingBar?.classList.add("is-playing");
  if (nowPlayingBadge) nowPlayingBadge.textContent = "এখন চলছে";
});

cloudMainAudio?.addEventListener("pause", () => {
  nowPlayingBar?.classList.remove("is-playing");
  if (nowPlayingBadge) nowPlayingBadge.textContent = "বিরতি";
});

cloudMainAudio?.addEventListener("ended", () => {
  nowPlayingBar?.classList.remove("is-playing");
  if (nowPlayingBadge) nowPlayingBadge.textContent = "সম্পন্ন";
});

cloudMainAudio?.addEventListener("error", async () => {
  if (activePlayingRec && !triedChunkFallback) {
    triedChunkFallback = true;
    try {
      const chunkSource = await resolveCloudAudioSource(activePlayingRec, { forceChunks: true });
      if (chunkSource && cloudMainAudio) {
        cloudMainAudio.src = chunkSource.src;
        cloudMainAudio.play().catch(() => {});
        return;
      }
    } catch {
      // Fall through to error toast
    }
  }
  nowPlayingBar?.classList.remove("is-playing");
  if (nowPlayingBadge) nowPlayingBadge.textContent = "ত্রুটি";
  showToast("অডিও প্লে করা যায়নি — ব্রাউজার বা নেটওয়ার্ক যাচাই করুন");
});

closeNowPlayingBtn?.addEventListener("click", () => {
  if (cloudMainAudio) {
    cloudMainAudio.pause();
    cloudMainAudio.removeAttribute("src");
  }
  if (!nowPlayingBar) return;
  nowPlayingBar.classList.remove("entering", "is-playing");
  const reducedMotion = window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
  if (reducedMotion) {
    nowPlayingBar.classList.add("hidden");
  } else {
    nowPlayingBar.classList.add("is-leaving");
  }
});

cloudSearchInput?.addEventListener("input", (e) => {
  searchTerm = e.target.value || "";
  renderCloudRecordings();
});

clearCloudSearchBtn?.addEventListener("click", () => {
  searchTerm = "";
  if (cloudSearchInput) {
    cloudSearchInput.value = "";
    cloudSearchInput.focus();
  }
  renderCloudRecordings();
});

resetVaultFiltersBtn?.addEventListener("click", () => {
  searchTerm = "";
  activeFilter = "ALL";
  activeTagFilter = "";
  activeFolderFilter = "";
  activeDeviceFilter = "";
  if (cloudSearchInput) cloudSearchInput.value = "";
  directionFilterGroup?.querySelectorAll("button[data-filter]").forEach((el) => {
    el.classList.toggle("active", el.dataset.filter === "ALL");
  });
  renderCloudRecordings();
});

deviceFilterBar?.addEventListener("click", (e) => {
  const btn = e.target.closest("button[data-device-filter]");
  if (!btn) return;
  const nextDev = btn.dataset.deviceFilter || "";
  activeDeviceFilter = activeDeviceFilter === nextDev ? "" : nextDev;
  renderCloudRecordings();
});

multiDeviceGrid?.addEventListener("click", async (e) => {
  if (!currentUser) return;
  const actionBtn = e.target.closest("button[data-device-action]");
  if (actionBtn) {
    e.stopPropagation();
    const action = actionBtn.dataset.deviceAction;
    const devId = actionBtn.dataset.deviceId;
    const target = cloudDevices.find((d) => d.deviceId === devId || d.id === devId);
    if (!devId || !target) return;

    if (action === "filter") {
      activeDeviceFilter = activeDeviceFilter === devId ? "" : devId;
      renderCloudRecordings();
    } else if (action === "toggle-auto-record") {
      const nextEnabled = !target.autoRecordEnabled;
      try {
        await updateDoc(doc(db, "users", currentUser.uid, "devices", devId), {
          autoRecordEnabled: nextEnabled,
          updatedAt: serverTimestamp(),
        });
        showToast(
          nextEnabled
            ? `"${target.deviceName || target.deviceModel}" ফোনে অটো-রেকর্ড চালু করা হয়েছে ✓`
            : `"${target.deviceName || target.deviceModel}" ফোনে অটো-রেকর্ড বন্ধ করা হয়েছে`
        );
      } catch (err) {
        showToast(`অটো-রেকর্ড পরিবর্তন ব্যর্থ: ${err.message}`);
      }
    } else if (action === "sync-device") {
      try {
        await updateDoc(doc(db, "users", currentUser.uid, "devices", devId), {
          remoteSyncNonce: Date.now(),
          remoteSyncStatus: "ওয়েব থেকে রিমোট সিঙ্ক অনুরোধ পাঠানো হয়েছে...",
          updatedAt: serverTimestamp(),
        });
        showToast(`"${target.deviceName || target.deviceModel}" ফোনে সিঙ্ক অনুরোধ পাঠানো হয়েছে ✓`);
      } catch (err) {
        showToast(`রিমোট সিঙ্ক ব্যর্থ: ${err.message}`);
      }
    } else if (action === "rename") {
      const nextName = window.prompt("এই ডিভাইসের নতুন নাম লিখুন:", target.deviceName || target.deviceModel || "");
      if (nextName === null) return;
      const cleanName = nextName.trim().slice(0, 80);
      if (!cleanName) {
        showToast("ডিভাইসের একটি নাম লিখুন");
        return;
      }
      try {
        await updateDoc(doc(db, "users", currentUser.uid, "devices", devId), {
          deviceName: cleanName,
          updatedAt: serverTimestamp(),
        });
        showToast("ডিভাইসের নাম আপডেট হয়েছে ✓");
      } catch (err) {
        showToast(`নাম পরিবর্তন ব্যর্থ: ${err.message}`);
      }
    } else if (action === "remove") {
      if (!window.confirm(`"${target.deviceName || target.deviceModel}" ডিভাইসটি অ্যাকাউন্ট তালিকা থেকে সরাতে চান?`)) {
        return;
      }
      try {
        await deleteDoc(doc(db, "users", currentUser.uid, "devices", devId));
        if (activeDeviceFilter === devId) activeDeviceFilter = "";
        showToast("ডিভাইসটি তালিকা থেকে সরানো হয়েছে");
      } catch (err) {
        showToast(`ডিভাইস সরানো যায়নি: ${err.message}`);
      }
    }
    return;
  }

  const card = e.target.closest("[data-device-card]");
  if (card) {
    const devId = card.dataset.deviceCard || "";
    const dev = cloudDevices.find((d) => d.deviceId === devId);
    if (dev && dev.platform !== "WEB") {
      activeDeviceFilter = activeDeviceFilter === devId ? "" : devId;
      renderCloudRecordings();
    }
  }
});

directionFilterGroup?.addEventListener("click", (e) => {
  const btn = e.target.closest("button[data-filter]");
  if (!btn) return;
  activeFilter = btn.dataset.filter || "ALL";
  directionFilterGroup.querySelectorAll("button[data-filter]").forEach((el) => {
    el.classList.toggle("active", el === btn);
  });
  renderCloudRecordings();
});

tagFilterBar?.addEventListener("click", (e) => {
  const btn = e.target.closest("button[data-tag-filter]");
  if (!btn) return;
  activeTagFilter = btn.dataset.tagFilter || "";
  renderCloudRecordings();
});

function updateBatchSelectionBar() {
  if (!vaultBatchBar) return;
  const visibleCount = lastFilteredRecordings.length;
  const totalSelected = selectedRecordingIds.size;

  vaultBatchBar.classList.toggle("hidden", cloudRecordings.length === 0 || visibleCount === 0);
  vaultBatchBar.classList.toggle("has-selection", totalSelected > 0);
  batchActionsGroup?.classList.toggle("hidden", totalSelected === 0);

  if (totalSelected === 0) {
    batchTagDrawerOpen = false;
  }
  batchTagDrawer?.classList.toggle("hidden", !batchTagDrawerOpen || totalSelected === 0);

  if (selectedCountBadge) {
    selectedCountBadge.textContent = `${totalSelected}টি নির্বাচিত`;
  }

  const selectedVisibleCount = lastFilteredRecordings.filter((r) => selectedRecordingIds.has(r.id)).length;
  if (selectAllFilteredCheckbox) {
    selectAllFilteredCheckbox.disabled = visibleCount === 0 || batchBusy;
    selectAllFilteredCheckbox.checked = visibleCount > 0 && selectedVisibleCount === visibleCount;
    selectAllFilteredCheckbox.indeterminate =
      selectedVisibleCount > 0 && selectedVisibleCount < visibleCount;
  }
  if (selectAllLabel) {
    selectAllLabel.textContent =
      visibleCount > 0 && selectedVisibleCount === visibleCount
        ? `সবগুলো আনসিলেক্ট করুন (${visibleCount})`
        : `ফিল্টারকৃত সব সিলেক্ট করুন (${visibleCount})`;
  }

  if (batchPresetTagsRow) {
    const suggested = sanitizeTagsList([
      ...PRESET_TAGS,
      ...cloudRecordings.flatMap((r) => sanitizeTagsList(r.tags)),
    ]);
    batchPresetTagsRow.innerHTML = suggested
      .map((tag) => {
        const active = batchDraftTags.some((t) => t.toLowerCase() === tag.toLowerCase());
        return `<button type="button" class="tag-preset-btn ${
          active ? "selected" : ""
        }" data-batch-tag="${escapeHtml(tag)}">${active ? "✓ " : "+ "}${escapeHtml(tag)}</button>`;
      })
      .join("");
  }
}

selectAllFilteredCheckbox?.addEventListener("change", () => {
  const shouldSelectAll = Boolean(selectAllFilteredCheckbox.checked);
  for (const rec of lastFilteredRecordings) {
    if (shouldSelectAll) {
      selectedRecordingIds.add(rec.id);
    } else {
      selectedRecordingIds.delete(rec.id);
    }
  }
  renderCloudRecordings();
});

clearSelectionBtn?.addEventListener("click", () => {
  selectedRecordingIds.clear();
  batchTagDrawerOpen = false;
  batchDraftTags = [];
  if (batchCustomTagInput) batchCustomTagInput.value = "";
  renderCloudRecordings();
});

batchTagBtn?.addEventListener("click", () => {
  batchTagDrawerOpen = !batchTagDrawerOpen;
  updateBatchSelectionBar();
  if (batchTagDrawerOpen) {
    batchCustomTagInput?.focus();
  }
});

closeBatchTagDrawerBtn?.addEventListener("click", () => {
  batchTagDrawerOpen = false;
  updateBatchSelectionBar();
});

batchPresetTagsRow?.addEventListener("click", (e) => {
  const btn = e.target.closest("button[data-batch-tag]");
  if (!btn) return;
  const tag = normalizeTag(btn.dataset.batchTag || "");
  if (!tag) return;
  const exists = batchDraftTags.some((t) => t.toLowerCase() === tag.toLowerCase());
  if (exists) {
    batchDraftTags = batchDraftTags.filter((t) => t.toLowerCase() !== tag.toLowerCase());
  } else {
    batchDraftTags = [...batchDraftTags, tag];
  }
  updateBatchSelectionBar();
});

async function commitBatchTags() {
  if (!currentUser || batchBusy || selectedRecordingIds.size === 0) return;
  const inputTags = String(batchCustomTagInput?.value || "")
    .split(/[,،\n]+/)
    .map(normalizeTag)
    .filter(Boolean);
  const tagsToAdd = sanitizeTagsList([...batchDraftTags, ...inputTags]);
  if (tagsToAdd.length === 0) {
    showToast("অন্তত একটি ট্যাগ বেছে নিন বা লিখুন");
    batchCustomTagInput?.focus();
    return;
  }

  batchBusy = true;
  if (applyBatchTagsBtn) applyBatchTagsBtn.disabled = true;
  if (batchDeleteBtn) batchDeleteBtn.disabled = true;

  try {
    const selectedRecs = cloudRecordings.filter((r) => selectedRecordingIds.has(r.id));
    let batch = writeBatch(db);
    let opCount = 0;

    for (const rec of selectedRecs) {
      const merged = sanitizeTagsList([...sanitizeTagsList(rec.tags), ...tagsToAdd]);
      const ref = doc(db, "users", currentUser.uid, "recordings", rec.id);
      batch.update(ref, {
        tags: merged,
        updatedAt: serverTimestamp(),
      });
      opCount += 1;
      if (opCount >= 400) {
        await batch.commit();
        batch = writeBatch(db);
        opCount = 0;
      }
    }
    if (opCount > 0) {
      await batch.commit();
    }

    batchDraftTags = [];
    batchTagDrawerOpen = false;
    if (batchCustomTagInput) batchCustomTagInput.value = "";
    showToast(`${selectedRecs.length}টি রেকর্ডিংয়ে ট্যাগ যুক্ত হয়েছে`);
    selectedRecordingIds.clear();
    renderCloudRecordings();
  } catch (err) {
    showToast(`ব্যাচ ট্যাগ ব্যর্থ: ${err.message}`);
  } finally {
    batchBusy = false;
    if (applyBatchTagsBtn) applyBatchTagsBtn.disabled = false;
    if (batchDeleteBtn) batchDeleteBtn.disabled = false;
    updateBatchSelectionBar();
  }
}

applyBatchTagsBtn?.addEventListener("click", commitBatchTags);
batchCustomTagInput?.addEventListener("keydown", (e) => {
  if (e.key === "Enter") {
    e.preventDefault();
    commitBatchTags();
  }
});

batchDeleteBtn?.addEventListener("click", async () => {
  if (!currentUser || batchBusy || selectedRecordingIds.size === 0) return;
  const idsToDelete = Array.from(selectedRecordingIds);
  if (
    !window.confirm(
      `আপনি কি নিশ্চিতভাবে নির্বাচিত ${idsToDelete.length}টি কল রেকর্ডিং এবং তাদের ক্লাউড অডিও স্থায়ীভাবে মুছে ফেলতে চান?`
    )
  ) {
    return;
  }

  batchBusy = true;
  batchDeleteBtn.disabled = true;
  if (batchTagBtn) batchTagBtn.disabled = true;

  try {
    let batch = writeBatch(db);
    let opCount = 0;
    const flushIfNeeded = async () => {
      if (opCount >= 400) {
        await batch.commit();
        batch = writeBatch(db);
        opCount = 0;
      }
    };

    for (const recId of idsToDelete) {
      const chunksRef = collection(db, "users", currentUser.uid, "recordings", recId, "audio_chunks");
      const chunkDocs = await getDocs(chunksRef);
      for (const chDoc of chunkDocs.docs) {
        batch.delete(chDoc.ref);
        opCount += 1;
        await flushIfNeeded();
      }
      batch.delete(doc(db, "users", currentUser.uid, "recordings", recId));
      opCount += 1;
      await flushIfNeeded();
      cloudAudioUrlCache.delete(recId);
      if (draftEdit?.id === recId) draftEdit = null;
    }

    if (opCount > 0) {
      await batch.commit();
    }

    selectedRecordingIds.clear();
    batchTagDrawerOpen = false;
    batchDraftTags = [];
    showToast(`${idsToDelete.length}টি রেকর্ডিং মুছে ফেলা হয়েছে`);
    renderCloudRecordings();
  } catch (err) {
    showToast(`ব্যাচ ডিলিট ব্যর্থ: ${err.message}`);
  } finally {
    batchBusy = false;
    batchDeleteBtn.disabled = false;
    if (batchTagBtn) batchTagBtn.disabled = false;
    if (batchExportCsvBtn) batchExportCsvBtn.disabled = false;
    if (batchExportJsonBtn) batchExportJsonBtn.disabled = false;
    updateBatchSelectionBar();
  }
});

function toIsoTimestamp(ts) {
  if (!ts) return "";
  if (typeof ts.toDate === "function") return ts.toDate().toISOString();
  if (typeof ts.seconds === "number") return new Date(ts.seconds * 1000).toISOString();
  const d = new Date(ts);
  return Number.isNaN(d.getTime()) ? "" : d.toISOString();
}

function buildExportRecords(selectedRecs) {
  return selectedRecs.map((rec) => {
    const durationSec = Math.max(0, Number(rec.durationSeconds || 0));
    const hasChunks = Number(rec.audioChunkCount || 0) > 0;
    return {
      id: rec.id || "",
      phoneNumber: rec.phoneNumber || "",
      contactName: rec.contactName || "",
      callDirection: rec.callDirection || "MANUAL",
      deviceId: rec.deviceId || "",
      deviceName: resolveRecordingDeviceLabel(rec),
      durationSeconds: durationSec,
      durationFormatted: formatDuration(durationSec),
      fileSizeBytes: Number(rec.fileSizeBytes || 0),
      fileName: rec.fileName || "recording.m4a",
      notes: rec.notes || "",
      tags: sanitizeTagsList(rec.tags),
      uploadStatus: rec.uploadStatus || "PENDING",
      audioAvailable: Boolean(rec.audioUrl) || hasChunks,
      audioUrl: rec.audioUrl || "",
      audioChunkCount: Number(rec.audioChunkCount || 0),
      audioMimeType: rec.audioMimeType || "",
      webhookEndpoint: rec.webhookEndpoint || "",
      httpResponseCode: Number(rec.httpResponseCode || 0),
      createdAt: toIsoTimestamp(rec.createdAt),
      updatedAt: toIsoTimestamp(rec.updatedAt),
    };
  });
}

function escapeCsvCell(value) {
  const str = String(value ?? "");
  if (/[",\r\n]/.test(str)) {
    return `"${str.replace(/"/g, '""')}"`;
  }
  return str;
}

function downloadExportBlob(blob, filename) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function formatExportFileStamp() {
  const now = new Date();
  const pad = (n) => String(n).padStart(2, "0");
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}_${pad(
    now.getHours()
  )}${pad(now.getMinutes())}`;
}

function exportSelectedRecordings(format) {
  if (!currentUser || selectedRecordingIds.size === 0) {
    showToast("এক্সপোর্ট করার জন্য অন্তত একটি রেকর্ডিং সিলেক্ট করুন");
    return;
  }
  const selectedRecs = cloudRecordings.filter((r) => selectedRecordingIds.has(r.id));
  if (selectedRecs.length === 0) {
    showToast("কোনো নির্বাচিত রেকর্ডিং পাওয়া যায়নি");
    return;
  }

  const exportRows = buildExportRecords(selectedRecs);
  const stamp = formatExportFileStamp();

  if (format === "json") {
    const payload = {
      exportedAt: new Date().toISOString(),
      exportedCount: exportRows.length,
      accountEmail: currentUser.email || "",
      recordings: exportRows,
    };
    const blob = new Blob([JSON.stringify(payload, null, 2)], {
      type: "application/json;charset=utf-8",
    });
    downloadExportBlob(blob, `callsync-recordings-${stamp}.json`);
    showToast(`${exportRows.length}টি রেকর্ডিংয়ের JSON ফাইল ডাউনলোড হচ্ছে`);
    return;
  }

  const headers = [
    "id",
    "phoneNumber",
    "contactName",
    "callDirection",
    "deviceId",
    "deviceName",
    "durationSeconds",
    "durationFormatted",
    "fileSizeBytes",
    "fileName",
    "notes",
    "tags",
    "uploadStatus",
    "audioAvailable",
    "audioUrl",
    "audioChunkCount",
    "audioMimeType",
    "webhookEndpoint",
    "httpResponseCode",
    "createdAt",
    "updatedAt",
  ];

  const csvLines = [
    headers.map(escapeCsvCell).join(","),
    ...exportRows.map((row) =>
      headers
        .map((key) => {
          const val = key === "tags" ? row.tags.join("; ") : row[key];
          return escapeCsvCell(val);
        })
        .join(",")
    ),
  ];

  // Include UTF-8 BOM so Excel preserves Bengali characters cleanly
  const blob = new Blob([`\uFEFF${csvLines.join("\r\n")}`], {
    type: "text/csv;charset=utf-8",
  });
  downloadExportBlob(blob, `callsync-recordings-${stamp}.csv`);
  showToast(`${exportRows.length}টি রেকর্ডিংয়ের CSV ফাইল ডাউনলোড হচ্ছে`);
}

batchExportCsvBtn?.addEventListener("click", () => exportSelectedRecordings("csv"));
batchExportJsonBtn?.addEventListener("click", () => exportSelectedRecordings("json"));

cloudRecordingsList?.addEventListener("change", (e) => {
  const checkbox = e.target.closest("input[data-select-rec]");
  if (!checkbox) return;
  const recId = checkbox.dataset.selectRec;
  if (!recId) return;
  if (checkbox.checked) {
    selectedRecordingIds.add(recId);
  } else {
    selectedRecordingIds.delete(recId);
  }
  const card = checkbox.closest(".rec-card");
  card?.classList.toggle("is-selected", checkbox.checked);
  updateBatchSelectionBar();
});

cloudRecordingsList?.addEventListener("input", (e) => {
  if (!draftEdit) return;
  const target = e.target;
  if (target.name === "contactName") {
    draftEdit.contactName = target.value;
  } else if (target.name === "notes") {
    draftEdit.notes = target.value;
    const counter = target.closest("form")?.querySelector("[data-notes-counter]");
    if (counter) counter.textContent = `${draftEdit.notes.length}/500`;
  }
});

cloudRecordingsList?.addEventListener("keydown", (e) => {
  if (e.key === "Enter" && e.target.name === "newTag") {
    e.preventDefault();
    if (addDraftTag(e.target.value)) {
      e.target.value = "";
      renderCloudRecordings();
    }
  }
});

cloudRecordingsList?.addEventListener("click", async (e) => {
  const card = e.target.closest("[data-rec-id]");
  const btn = e.target.closest("button[data-action]");
  if (!card || !btn || !currentUser) return;

  const recId = card.dataset.recId;
  const action = btn.dataset.action;
  const rec = cloudRecordings.find((item) => item.id === recId);
  if (!rec) return;

  if (action === "filter-tag") {
    const clickedTag = btn.dataset.tag || "";
    activeTagFilter = activeTagFilter === clickedTag ? "" : clickedTag;
    renderCloudRecordings();
    return;
  }

  if (action === "play") {
    btn.disabled = true;
    const origText = btn.textContent;
    btn.textContent = "লোড হচ্ছে...";
    try {
      let resolved = await resolveCloudAudioSource(rec);
      if (
        resolved &&
        resolved.sourceKind === "url" &&
        audioSourceAttached &&
        !resolved.src.startsWith(window.location.origin) &&
        Number(rec.audioChunkCount || 0) > 0
      ) {
        const chunkAlt = await resolveCloudAudioSource(rec, { forceChunks: true });
        if (chunkAlt) resolved = chunkAlt;
      }
      if (!resolved) {
        showToast("এই রেকর্ডিংয়ের অডিও ক্লাউডে পাওয়া যায়নি");
        return;
      }
      if (nowPlayingTitle) {
        nowPlayingTitle.textContent = rec.contactName || rec.phoneNumber || "কল রেকর্ডিং";
      }
      if (nowPlayingSub) {
        nowPlayingSub.textContent = `${rec.phoneNumber || ""} • ${formatDuration(
          rec.durationSeconds
        )} • ${resolved.fileName}`;
      }
      if (nowPlayingDownloadLink) {
        nowPlayingDownloadLink.href = resolved.src;
        nowPlayingDownloadLink.download = resolved.fileName;
        nowPlayingDownloadLink.classList.remove("hidden");
      }
      revealNowPlayingBar();
      activePlayingRec = rec;
      triedChunkFallback = resolved.sourceKind !== "url";
      if (cloudMainAudio) {
        cloudMainAudio.src = resolved.src;
        syncWebAudioVoiceBoost(resolved.src);
        cloudMainAudio.play().catch(() => {});
      }
    } catch (err) {
      showToast(`অডিও লোড ব্যর্থ: ${err.message}`);
    } finally {
      btn.disabled = false;
      btn.textContent = origText;
    }
  } else if (action === "download") {
    btn.disabled = true;
    try {
      const resolved = await resolveCloudAudioSource(rec);
      if (!resolved) {
        showToast("ডাউনলোডের জন্য অডিও পাওয়া যায়নি");
        return;
      }
      const a = document.createElement("a");
      a.href = resolved.src;
      a.download = resolved.fileName;
      document.body.appendChild(a);
      a.click();
      a.remove();
    } catch (err) {
      showToast(`ডাউনলোড ত্রুটি: ${err.message}`);
    } finally {
      btn.disabled = false;
    }
  } else if (action === "edit") {
    draftEdit = {
      id: recId,
      contactName: rec.contactName || "",
      notes: rec.notes || "",
      tags: sanitizeTagsList(rec.tags),
    };
    renderCloudRecordings();
    window.requestAnimationFrame(() => {
      const notesEl = cloudRecordingsList?.querySelector(
        `form[data-edit-form="${CSS.escape(recId)}"] textarea[name="notes"]`
      );
      notesEl?.focus();
    });
  } else if (action === "cancel-edit") {
    draftEdit = null;
    renderCloudRecordings();
  } else if (action === "toggle-preset-tag") {
    toggleDraftTag(btn.dataset.tag || "");
    renderCloudRecordings();
  } else if (action === "add-tag") {
    const input = card.querySelector('input[name="newTag"]');
    if (input && addDraftTag(input.value)) {
      input.value = "";
      renderCloudRecordings();
    }
  } else if (action === "remove-tag") {
    const tagToRemove = btn.dataset.tag || "";
    if (draftEdit) {
      draftEdit.tags = draftEdit.tags.filter((t) => t !== tagToRemove);
      renderCloudRecordings();
    }
  } else if (action === "delete") {
    if (!window.confirm("আপনি কি নিশ্চিতভাবে এই ক্লাউড রেকর্ডিংটি মুছে ফেলতে চান?")) {
      return;
    }
    btn.disabled = true;
    try {
      const chunksRef = collection(db, "users", currentUser.uid, "recordings", recId, "audio_chunks");
      const chunkDocs = await getDocs(chunksRef);
      for (const chDoc of chunkDocs.docs) {
        await deleteDoc(chDoc.ref);
      }
      await deleteDoc(doc(db, "users", currentUser.uid, "recordings", recId));
      cloudAudioUrlCache.delete(recId);
      if (draftEdit?.id === recId) draftEdit = null;
      showToast("রেকর্ডিং মুছে ফেলা হয়েছে");
    } catch (err) {
      showToast(`মুছে ফেলা যায়নি: ${err.message}`);
      btn.disabled = false;
    }
  }
});

cloudRecordingsList?.addEventListener("animationend", (e) => {
  if (e.animationName === "recCardFadeIn") {
    e.target.closest(".rec-card")?.classList.remove("rec-card-enter");
  }
});

cloudRecordingsList?.addEventListener("submit", async (e) => {
  const form = e.target.closest("form[data-edit-form]");
  if (!form || !currentUser) return;
  e.preventDefault();
  const recId = form.dataset.editForm;
  const pendingNewTag = form.elements.newTag?.value?.trim();
  if (pendingNewTag && draftEdit?.id === recId) {
    addDraftTag(pendingNewTag);
  }
  const contactName = form.elements.contactName?.value?.trim()?.slice(0, 100) || "";
  const notes = form.elements.notes?.value?.trim()?.slice(0, 500) || "";
  const tags = draftEdit?.id === recId ? sanitizeTagsList(draftEdit.tags) : [];

  const updatePromise = updateDoc(doc(db, "users", currentUser.uid, "recordings", recId), {
    contactName,
    notes,
    tags,
    updatedAt: serverTimestamp(),
  });

  // Optimistically close inline editor immediately so local persistent cache & cross-device sync proceed seamlessly
  draftEdit = null;
  renderCloudRecordings();
  showToast(
    navigator.onLine
      ? "নোট ও ট্যাগ ক্লাউডে সংরক্ষিত হচ্ছে ✓"
      : "অফলাইনে সংরক্ষিত — অনলাইন হলেই সিঙ্ক হবে"
  );

  try {
    await updatePromise;
  } catch (err) {
    showToast(`ক্লাউড সিঙ্ক ব্যর্থ: ${err.message}`);
  }
});

// Sample WAV generator for live API tester
function createSampleWavBlob() {
  const sampleRate = 8000;
  const durationSec = 1;
  const numSamples = sampleRate * durationSec;
  const buffer = new ArrayBuffer(44 + numSamples * 2);
  const view = new DataView(buffer);

  const writeStr = (offset, str) => {
    for (let i = 0; i < str.length; i += 1) {
      view.setUint8(offset + i, str.charCodeAt(i));
    }
  };

  writeStr(0, "RIFF");
  view.setUint32(4, 36 + numSamples * 2, true);
  writeStr(8, "WAVE");
  writeStr(12, "fmt ");
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true);
  view.setUint16(22, 1, true);
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * 2, true);
  view.setUint16(32, 2, true);
  view.setUint16(34, 16, true);
  writeStr(36, "data");
  view.setUint32(40, numSamples * 2, true);

  for (let i = 0; i < numSamples; i += 1) {
    const t = i / sampleRate;
    const sample = Math.sin(2 * Math.PI * 520 * t) * 0.25;
    view.setInt16(44 + i * 2, Math.floor(sample * 32767), true);
  }

  return new Blob([buffer], { type: "audio/wav" });
}

// Inspect immediate Service Worker registration & PWABuilder readiness
if ("serviceWorker" in navigator) {
  (async () => {
    try {
      const reg =
        (await window.__swRegistrationPromise) ||
        (await navigator.serviceWorker.register("/sw.js", { scope: "/" }));
      await navigator.serviceWorker.ready;
      if (reg && "sync" in reg) {
        reg.sync.register("callsync-webhook-sync").catch(() => {});
      }
      if (chkSwBadge) chkSwBadge.textContent = "✓";
      if (chkSwText) {
        chkSwText.textContent = `Service Worker সক্রিয় (scope: ${reg.scope})`;
      }
      if (metricPwa) metricPwa.textContent = "100%";
    } catch (err) {
      if (chkSwBadge) {
        chkSwBadge.textContent = "!";
        chkSwBadge.classList.add("pending");
      }
      if (chkSwText) {
        chkSwText.textContent = `Service Worker ত্রুটি: ${err.message}`;
      }
    }
  })();
} else if (chkSwText) {
  chkSwText.textContent = "এই ব্রাউজারে Service Worker সমর্থিত নয়";
}

// Validate Web App Manifest for PWABuilder diagnostics
fetch("/manifest.webmanifest")
  .then((r) => (r.ok ? r.json() : Promise.reject(new Error(`HTTP ${r.status}`))))
  .then((manifest) => {
    if (chkManifestBadge) chkManifestBadge.textContent = "✓";
    if (chkManifestText) {
      const iconCount = Array.isArray(manifest.icons) ? manifest.icons.length : 0;
      const shotCount = Array.isArray(manifest.screenshots) ? manifest.screenshots.length : 0;
      chkManifestText.textContent = `ভ্যালিড Manifest ✓ (${iconCount}টি আইকন, ${shotCount}টি স্ক্রিনশট, standalone মোড)`;
    }
  })
  .catch(() => {
    if (chkManifestBadge) {
      chkManifestBadge.textContent = "!";
      chkManifestBadge.classList.add("pending");
    }
  });

// PWA Install Prompt handling
async function triggerPwaInstall() {
  if (deferredInstallPrompt) {
    deferredInstallPrompt.prompt();
    const choice = await deferredInstallPrompt.userChoice;
    if (choice.outcome === "accepted") {
      showToast("ইনস্টল শুরু হয়েছে...");
    }
    deferredInstallPrompt = null;
    return;
  }
  const isStandalone =
    window.matchMedia?.("(display-mode: standalone)").matches || window.navigator.standalone;
  if (isStandalone) {
    showToast("CallSync ইতিমধ্যেই অ্যাপ মোডে চলছে ✓");
    return;
  }
  const isIos = /iphone|ipad|ipod/i.test(navigator.userAgent);
  if (isIos) {
    showToast("iOS Safari-তে Share → Add to Home Screen চাপুন");
  } else {
    showToast("ব্রাউজার মেনু থেকে 'Install app' / 'Add to Home screen' ব্যবহার করুন");
  }
}

window.addEventListener("beforeinstallprompt", (e) => {
  e.preventDefault();
  deferredInstallPrompt = e;
  if (installPwaBtn) {
    installPwaBtn.textContent = "অ্যাপ ইনস্টল";
  }
  if (pwabuilderInstallBtn) {
    pwabuilderInstallBtn.textContent = "এখনই অ্যাপ ইনস্টল করুন";
  }
});

window.addEventListener("appinstalled", () => {
  deferredInstallPrompt = null;
  showToast("CallSync PWA সফলভাবে ইনস্টল হয়েছে!");
});

installPwaBtn?.addEventListener("click", triggerPwaInstall);
pwabuilderInstallBtn?.addEventListener("click", triggerPwaInstall);

// Highlight active section in Mobile Bottom Navigation
if (mobileBottomNav) {
  const navLinks = Array.from(mobileBottomNav.querySelectorAll(".mobile-nav-item"));
  const setActiveMobileNav = (targetId) => {
    navLinks.forEach((link) => {
      link.classList.toggle("active", link.dataset.navTarget === targetId);
    });
  };

  mobileBottomNav.addEventListener("click", (e) => {
    const link = e.target.closest(".mobile-nav-item");
    if (link?.dataset.navTarget) {
      setActiveMobileNav(link.dataset.navTarget);
    }
  });

  if ("IntersectionObserver" in window) {
    const sectionIds = ["top", "cloud-vault", "dashboard", "pwabuilder"];
    const observer = new IntersectionObserver(
      (entries) => {
        const visible = entries
          .filter((entry) => entry.isIntersecting)
          .sort((a, b) => b.intersectionRatio - a.intersectionRatio);
        if (visible[0]?.target?.id) {
          setActiveMobileNav(visible[0].target.id);
        }
      },
      { rootMargin: "-25% 0px -55% 0px", threshold: [0.1, 0.35] }
    );
    sectionIds.forEach((id) => {
      const el = document.getElementById(id);
      if (el) observer.observe(el);
    });
  }
}

copyEndpointBtn?.addEventListener("click", async () => {
  try {
    await navigator.clipboard.writeText(endpointCodeEl?.textContent || endpointUrl);
    showToast("ওয়েবহুক URL কপি করা হয়েছে!");
  } catch {
    showToast("URL কপি করতে ব্যর্থ হয়েছে");
  }
});

async function checkApiHealth() {
  try {
    const resp = await fetch("/api/health");
    const data = await resp.json();
    if (resp.ok && data.ok) {
      apiStatusDot?.classList.remove("offline");
      if (apiStatusText) apiStatusText.textContent = "Vercel API সক্রিয়";
      if (metricGateway) metricGateway.textContent = "ONLINE";
      if (blobBadge) {
        blobBadge.textContent = data.blobStorageConfigured ? "BLOB + CLOUD" : "CLOUD VAULT";
      }
    } else {
      throw new Error("Health check failed");
    }
  } catch {
    apiStatusDot?.classList.add("offline");
    if (apiStatusText) apiStatusText.textContent = "অফলাইন / সংযোগ নেই";
    if (metricGateway) metricGateway.textContent = "OFFLINE";
  }
}

function renderFeed(events) {
  if (!recordingsFeed) return;
  if (metricCount) metricCount.textContent = String(events.length);

  if (!events || events.length === 0) {
    recordingsFeed.innerHTML =
      '<div class="empty-feed">সেশন মেমোরিতে কোনো সাম্প্রতিক ওয়েবহুক পিং নেই। বাম পাশ থেকে একটি টেস্ট পাঠিয়ে দেখুন!</div>';
    return;
  }

  recordingsFeed.innerHTML = events
    .map((ev) => {
      const isPing = ev.type === "ping";
      const title = isPing
        ? `কানেকশন টেস্ট (${escapeHtml(ev.event)})`
        : `${escapeHtml(ev.contactName || ev.phoneNumber || "অজানা নম্বর")}`;
      const badge = isPing ? "PING" : escapeHtml(ev.callDirection || "REC");
      const timeStr = ev.receivedAt ? new Date(ev.receivedAt).toLocaleString("bn-BD") : "";
      const audioSrc = ev.blobUrl || localAudioPreviews.get(ev.id) || "";
      const subLine = isPing
        ? `ডিভাইস: ${escapeHtml(ev.device)} • ${escapeHtml(timeStr)}`
        : `নম্বর: ${escapeHtml(ev.phoneNumber)} • ${escapeHtml(ev.fileName)} (${formatBytes(
            ev.fileSizeBytes
          )}) • ${escapeHtml(timeStr)}`;

      return `
        <div class="feed-item">
          <div class="feed-meta">
            <div class="feed-title">
              <span>${title}</span>
              <span class="tag ${isPing ? "cyan" : ""}">${badge}</span>
            </div>
            <div class="feed-sub">${subLine}</div>
          </div>
          ${
            audioSrc
              ? `<audio controls preload="none" src="${escapeHtml(audioSrc)}" style="height:36px;max-width:240px;"></audio>`
              : `<span class="tag cyan">${escapeHtml(ev.storageMode || "VERIFIED")}</span>`
          }
        </div>
      `;
    })
    .join("");
}

async function refreshFeed() {
  try {
    const resp = await fetch("/api/call-recordings");
    const data = await resp.json();
    if (resp.ok && data.ok) {
      renderFeed(data.events || []);
    }
  } catch {
    renderFeed([]);
  }
}

async function runJsonPing() {
  const token = document.getElementById("testToken")?.value?.trim() || "";
  const headers = { "Content-Type": "application/json" };
  if (token) headers.Authorization = `Bearer ${token}`;

  const t0 = performance.now();
  try {
    const resp = await fetch("/api/call-recordings", {
      method: "POST",
      headers,
      body: JSON.stringify({
        event: "callsync_web_ping",
        device: "CallSync PWA Browser",
        timestamp: Date.now(),
      }),
    });
    const ms = Math.round(performance.now() - t0);
    const data = await resp.json();
    if (consoleOutput) {
      consoleOutput.textContent = `// HTTP ${resp.status} (${ms} ms)\n${JSON.stringify(data, null, 2)}`;
    }
    showToast(resp.ok ? `API পিং সফল (${ms} ms)` : `ত্রুটি: HTTP ${resp.status}`);
    await refreshFeed();
  } catch (err) {
    if (consoleOutput) {
      consoleOutput.textContent = `// নেটওয়ার্ক ত্রুটি: ${err.message}`;
    }
  }
}

quickPingBtn?.addEventListener("click", runJsonPing);
sendJsonPingBtn?.addEventListener("click", runJsonPing);
refreshFeedBtn?.addEventListener("click", refreshFeed);

testUploadForm?.addEventListener("submit", async (e) => {
  e.preventDefault();
  const phoneNumber = document.getElementById("testPhone")?.value?.trim() || "+8801711000000";
  const contactName = document.getElementById("testContact")?.value?.trim() || "CallSync Demo";
  const callDirection = document.getElementById("testDirection")?.value || "OUTGOING";
  const token = document.getElementById("testToken")?.value?.trim() || "";
  const fileInput = document.getElementById("testAudioFile");
  const pickedFile = fileInput?.files?.[0] || null;

  const recordingId = `web_${Date.now()}`;
  const audioBlob = pickedFile || createSampleWavBlob();
  const fileName = pickedFile ? pickedFile.name : `${recordingId}_sample.wav`;

  const previewUrl = URL.createObjectURL(audioBlob);
  localAudioPreviews.set(recordingId, previewUrl);

  const form = new FormData();
  form.append("recordingId", recordingId);
  form.append("phoneNumber", phoneNumber);
  form.append("contactName", contactName);
  form.append("callDirection", callDirection);
  form.append("durationSeconds", "1");
  form.append("fileSizeBytes", String(audioBlob.size));
  form.append("deviceModel", "CallSync Web Tester");
  form.append("notes", "Uploaded via CallSync PWA");
  form.append("audio", audioBlob, fileName);

  const headers = {};
  if (token) headers.Authorization = `Bearer ${token}`;

  const t0 = performance.now();
  try {
    const resp = await fetch("/api/call-recordings", {
      method: "POST",
      headers,
      body: form,
    });
    const ms = Math.round(performance.now() - t0);
    const data = await resp.json();
    if (consoleOutput) {
      consoleOutput.textContent = `// Multipart Upload HTTP ${resp.status} (${ms} ms)\n${JSON.stringify(
        data,
        null,
        2
      )}`;
    }
    showToast(resp.ok ? "অডিও আপলোড টেস্ট সফল হয়েছে!" : `আপলোড ব্যর্থ: HTTP ${resp.status}`);
    await refreshFeed();
  } catch (err) {
    if (consoleOutput) {
      consoleOutput.textContent = `// আপলোড ত্রুটি: ${err.message}`;
    }
  }
});

checkApiHealth();
refreshFeed();
