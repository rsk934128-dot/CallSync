const { dispatchRecordingPushNotifications, getVapidConfig } = require("./_webpush");

const MAX_IN_MEMORY_EVENTS = 25;

// Warm-instance cache for live dashboard inspection during active sessions
const recentEvents = globalThis.__callSyncRecentEvents || [];
globalThis.__callSyncRecentEvents = recentEvents;

function recordEvent(entry) {
  recentEvents.unshift(entry);
  if (recentEvents.length > MAX_IN_MEMORY_EVENTS) {
    recentEvents.length = MAX_IN_MEMORY_EVENTS;
  }
}

async function readRawBody(req) {
  const chunks = [];
  for await (const chunk of req) {
    chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk));
  }
  return Buffer.concat(chunks);
}

function parseMultipart(buffer, boundary) {
  const fields = {};
  const files = [];
  const boundaryBuf = Buffer.from(`--${boundary}`);
  const parts = [];
  let start = buffer.indexOf(boundaryBuf);

  while (start !== -1) {
    const next = buffer.indexOf(boundaryBuf, start + boundaryBuf.length);
    if (next === -1) break;
    let part = buffer.subarray(start + boundaryBuf.length, next);
    if (part.subarray(0, 2).equals(Buffer.from("\r\n"))) {
      part = part.subarray(2);
    }
    if (part.subarray(part.length - 2).equals(Buffer.from("\r\n"))) {
      part = part.subarray(0, part.length - 2);
    }
    if (part.length > 0 && !part.equals(Buffer.from("--"))) {
      parts.push(part);
    }
    start = next;
  }

  const headerSep = Buffer.from("\r\n\r\n");
  for (const part of parts) {
    const sepIdx = part.indexOf(headerSep);
    if (sepIdx === -1) continue;
    const rawHeaders = part.subarray(0, sepIdx).toString("utf8");
    const body = part.subarray(sepIdx + 4);
    const nameMatch = rawHeaders.match(/name="([^"]+)"/i);
    if (!nameMatch) continue;
    const fieldName = nameMatch[1];
    const filenameMatch = rawHeaders.match(/filename="([^"]*)"/i);
    const contentTypeMatch = rawHeaders.match(/content-type:\s*([^\r\n]+)/i);

    if (filenameMatch) {
      files.push({
        fieldName,
        fileName: filenameMatch[1] || "recording.m4a",
        contentType: (contentTypeMatch && contentTypeMatch[1].trim()) || "audio/mp4",
        size: body.length,
        buffer: body,
      });
    } else {
      fields[fieldName] = body.toString("utf8");
    }
  }

  return { fields, files };
}

async function uploadToVercelBlobIfConfigured(file) {
  const token = process.env.BLOB_READ_WRITE_TOKEN;
  if (!token || !file || !file.buffer || file.buffer.length === 0) {
    return null;
  }
  const safeName = file.fileName.replace(/[^a-zA-Z0-9._-]/g, "_");
  const objectPath = `callsync/${Date.now()}-${safeName}`;
  const resp = await fetch(`https://blob.vercel-storage.com/${objectPath}`, {
    method: "PUT",
    headers: {
      Authorization: `Bearer ${token}`,
      "Content-Type": file.contentType || "audio/mp4",
      "x-content-type": file.contentType || "audio/mp4",
    },
    body: file.buffer,
  });
  if (!resp.ok) {
    const errText = await resp.text().catch(() => "");
    throw new Error(`Vercel Blob upload failed (${resp.status}): ${errText.slice(0, 140)}`);
  }
  return resp.json();
}

async function handler(req, res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type, Authorization, X-CallSync-Source");

  if (req.method === "OPTIONS") {
    return res.status(204).end();
  }

  if (req.method === "GET") {
    return res.status(200).json({
      ok: true,
      service: "CallSync Vercel Webhook Receiver",
      blobStorageConfigured: Boolean(process.env.BLOB_READ_WRITE_TOKEN),
      webPushConfigured: getVapidConfig().configured,
      recentCount: recentEvents.length,
      events: recentEvents,
    });
  }

  if (req.method !== "POST") {
    return res.status(405).json({ ok: false, error: "Method not allowed" });
  }

  const expectedSecret = process.env.WEBHOOK_SECRET;
  if (expectedSecret) {
    const authHeader = req.headers.authorization || "";
    if (authHeader !== `Bearer ${expectedSecret}`) {
      return res.status(401).json({ ok: false, error: "Unauthorized webhook token" });
    }
  }

  try {
    const contentType = String(req.headers["content-type"] || "");
    const rawBuffer = await readRawBody(req);

    if (contentType.includes("application/json")) {
      const text = rawBuffer.toString("utf8").trim();
      const payload = text ? JSON.parse(text) : {};
      const entry = {
        id: `ping_${Date.now()}`,
        type: "ping",
        event: payload.event || "callsync_connection_test",
        device: payload.device || "Unknown Device",
        receivedAt: new Date().toISOString(),
      };
      recordEvent(entry);
      return res.status(200).json({
        ok: true,
        type: "ping",
        message: "CallSync Vercel endpoint connected successfully",
        event: entry.event,
        receivedAt: entry.receivedAt,
      });
    }

    if (contentType.includes("multipart/form-data")) {
      const boundaryMatch = contentType.match(/boundary=(?:"([^"]+)"|([^;\s]+))/i);
      if (!boundaryMatch) {
        return res.status(400).json({ ok: false, error: "Missing multipart boundary" });
      }
      const boundary = boundaryMatch[1] || boundaryMatch[2];
      const { fields, files } = parseMultipart(rawBuffer, boundary);
      const audioFile = files.find((f) => f.fieldName === "audio") || files[0] || null;

      let blobInfo = null;
      let storageMode = "metadata_verified";
      if (audioFile && process.env.BLOB_READ_WRITE_TOKEN) {
        blobInfo = await uploadToVercelBlobIfConfigured(audioFile);
        storageMode = "vercel_blob";
      }

      const batchId = String(fields.batchId || "").trim().slice(0, 128);
      const suppressIndividualPush =
        String(fields.suppressIndividualPush || "").trim().toLowerCase() === "true";

      const entry = {
        id: fields.recordingId || `rec_${Date.now()}`,
        type: "recording",
        userId: String(fields.userId || "").trim().slice(0, 128),
        recordingId: fields.recordingId || "",
        phoneNumber: fields.phoneNumber || "Unknown",
        contactName: fields.contactName || "",
        callDirection: fields.callDirection || "MANUAL",
        durationSeconds: Number(fields.durationSeconds || 0),
        fileSizeBytes: audioFile ? audioFile.size : Number(fields.fileSizeBytes || 0),
        fileName: audioFile ? audioFile.fileName : "recording.m4a",
        deviceModel: fields.deviceModel || "",
        deviceName: fields.deviceName || fields.deviceModel || "",
        notes: fields.notes || "",
        batchId,
        suppressIndividualPush,
        storageMode,
        blobUrl: blobInfo ? blobInfo.url : null,
        receivedAt: new Date().toISOString(),
      };
      recordEvent(entry);

      let pushResult = null;
      if (suppressIndividualPush) {
        pushResult = { skipped: true, suppressedByBatch: true, batchId };
      } else {
        try {
          pushResult = await Promise.race([
            dispatchRecordingPushNotifications(entry),
            new Promise((resolve) => setTimeout(() => resolve({ timedOut: true }), 2500)),
          ]);
        } catch {
          pushResult = null;
        }
      }

      return res.status(200).json({
        ok: true,
        type: "recording",
        storageMode,
        recordingId: entry.recordingId,
        phoneNumber: entry.phoneNumber,
        fileName: entry.fileName,
        size: entry.fileSizeBytes,
        durationSeconds: entry.durationSeconds,
        blobUrl: entry.blobUrl,
        webPush: pushResult,
        receivedAt: entry.receivedAt,
      });
    }

    return res.status(415).json({
      ok: false,
      error: "Unsupported Content-Type. Expected application/json or multipart/form-data.",
    });
  } catch (err) {
    return res.status(500).json({
      ok: false,
      error: err && err.message ? err.message : "Internal server error",
    });
  }
}

handler.config = {
  api: {
    bodyParser: false,
  },
};

module.exports = handler;
