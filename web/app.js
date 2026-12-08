(() => {
  const endpointUrl = `${window.location.origin}/api/call-recordings`;
  const endpointCodeEl = document.getElementById("webhookEndpointCode");
  const copyEndpointBtn = document.getElementById("copyEndpointBtn");
  const quickPingBtn = document.getElementById("quickPingBtn");
  const installPwaBtn = document.getElementById("installPwaBtn");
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
  const blobBadge = document.getElementById("blobBadge");
  const chkSwBadge = document.getElementById("chkSwBadge");
  const chkSwText = document.getElementById("chkSwText");
  const toastBanner = document.getElementById("toastBanner");

  let deferredInstallPrompt = null;
  const localAudioPreviews = new Map();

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
    }, 2800);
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

  // Register Service Worker for PWABuilder & Offline support
  if ("serviceWorker" in navigator) {
    window.addEventListener("load", async () => {
      try {
        const reg = await navigator.serviceWorker.register("/sw.js", { scope: "/" });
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
    });
  } else if (chkSwText) {
    chkSwText.textContent = "এই ব্রাউজারে Service Worker সমর্থিত নয়";
  }

  // PWA Install Prompt handling
  window.addEventListener("beforeinstallprompt", (e) => {
    e.preventDefault();
    deferredInstallPrompt = e;
    if (installPwaBtn) {
      installPwaBtn.textContent = "অ্যাপ ইনস্টল করুন";
    }
  });

  window.addEventListener("appinstalled", () => {
    deferredInstallPrompt = null;
    showToast("CallSync PWA সফলভাবে ইনস্টল হয়েছে!");
  });

  installPwaBtn?.addEventListener("click", async () => {
    if (deferredInstallPrompt) {
      deferredInstallPrompt.prompt();
      const choice = await deferredInstallPrompt.userChoice;
      if (choice.outcome === "accepted") {
        showToast("ইনস্টল শুরু হয়েছে...");
      }
      deferredInstallPrompt = null;
      return;
    }
    const isIos = /iphone|ipad|ipod/i.test(navigator.userAgent);
    if (isIos) {
      showToast("iOS Safari-তে Share → Add to Home Screen চাপুন");
    } else {
      showToast("ব্রাউজার মেনু থেকে 'Install app' / 'Add to Home screen' ব্যবহার করুন");
    }
  });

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
          blobBadge.textContent = data.blobStorageConfigured ? "BLOB + API" : "LIVE API";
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
        '<div class="empty-feed">এখনো কোনো কল রেকর্ডিং বা ওয়েবহুক পিং আসেনি। বাম পাশ থেকে একটি টেস্ট পাঠিয়ে দেখুন!</div>';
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
          : `নম্বর: ${escapeHtml(ev.phoneNumber)} • ${escapeHtml(ev.fileName)} (${formatBytes(ev.fileSizeBytes)}) • ${escapeHtml(timeStr)}`;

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
        consoleOutput.textContent = `// Multipart Upload HTTP ${resp.status} (${ms} ms)\n${JSON.stringify(data, null, 2)}`;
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
})();
