const {
  getVapidConfig,
  upsertSubscription,
  removeSubscription,
  getSubscriptionDetails,
  dispatchWebPush,
  dispatchBatchRecordingPushNotifications,
} = require("./_webpush");

async function readJsonBody(req) {
  const chunks = [];
  for await (const chunk of req) {
    chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk));
  }
  const text = Buffer.concat(chunks).toString("utf8").trim();
  return text ? JSON.parse(text) : {};
}

async function handler(req, res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type, Authorization");

  if (req.method === "OPTIONS") {
    return res.status(204).end();
  }

  try {
    if (req.method === "GET") {
      const vapid = getVapidConfig();
      const userId = String(req.query?.userId || "").trim();
      const details = await getSubscriptionDetails(userId);
      return res.status(200).json({
        ok: true,
        pushConfigured: vapid.configured,
        publicKey: vapid.configured ? vapid.publicKey : null,
        subscriptionCount: details.count,
        devices: details.devices,
        endpoint: "/api/web-push",
      });
    }

    if (req.method !== "POST") {
      return res.status(405).json({ ok: false, error: "Method not allowed" });
    }

    const body = await readJsonBody(req);
    const action = String(body.action || "subscribe").trim().toLowerCase();

    if (action === "subscribe") {
      const saved = await upsertSubscription({
        subscription: body.subscription,
        userId: body.userId || "",
        deviceId: body.deviceId || "",
        deviceName: body.deviceName || "",
        platform: body.platform || "WEB",
      });
      const details = await getSubscriptionDetails(saved.userId);
      return res.status(200).json({
        ok: true,
        subscribed: true,
        pushConfigured: getVapidConfig().configured,
        endpoint: saved.endpoint,
        userId: saved.userId,
        subscriptionCount: details.count,
      });
    }

    if (action === "unsubscribe") {
      const endpoint = body.endpoint || body.subscription?.endpoint || "";
      const removed = await removeSubscription(endpoint);
      return res.status(200).json({
        ok: true,
        removed,
      });
    }

    if (action === "batch_recording_sync") {
      const result = await dispatchBatchRecordingPushNotifications({
        userId: body.userId || "",
        batchId: body.batchId || "",
        recordingIds: body.recordingIds || [],
        recordingCount: body.recordingCount || 0,
        totalDurationSeconds: body.totalDurationSeconds || 0,
        latestCallerLabel: body.latestCallerLabel || "",
        sourceDeviceId: body.sourceDeviceId || "",
        sourceDeviceName: body.sourceDeviceName || "",
        viaWebhook: body.viaWebhook !== false,
        isTest: Boolean(body.isTest),
      });
      return res.status(200).json({
        ok: true,
        type: "batch_recording_synced",
        ...result,
      });
    }

    if (action === "test") {
      const payload = {
        type: "recording_test",
        title: "CallSync Studio • টেস্ট নোটিফিকেশন",
        body: "অভিনন্দন! ওয়েবসাইট ও অ্যাপ বন্ধ থাকলেও নতুন রেকর্ডিং এলে এভাবেই নোটিফিকেশন আসবে ✓",
        url: "/#cloud-vault",
        tag: `callsync-test-${Date.now()}`,
        sentAt: Date.now(),
      };
      const result = await dispatchWebPush({
        payload,
        userId: body.userId || "",
        endpoint: body.endpoint || "",
      });
      return res.status(200).json({
        ok: true,
        ...result,
      });
    }

    return res.status(400).json({ ok: false, error: `Unknown action: ${action}` });
  } catch (err) {
    return res.status(500).json({
      ok: false,
      error: err && err.message ? err.message : "Web Push handler error",
    });
  }
}

module.exports = handler;
