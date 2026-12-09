let chartLibsPromise = null;
let chartRoot = null;
let mountedContainer = null;

function loadChartLibs() {
  if (!chartLibsPromise) {
    chartLibsPromise = Promise.all([
      import("react"),
      import("react-dom/client"),
      import("recharts"),
    ]).catch((err) => {
      chartLibsPromise = null;
      throw err;
    });
  }
  return chartLibsPromise;
}

function formatDurationMmSs(sec) {
  const s = Math.max(0, Math.round(Number(sec || 0)));
  const m = Math.floor(s / 60);
  const r = s % 60;
  return `${String(m).padStart(2, "0")}:${String(r).padStart(2, "0")}`;
}

function getCreatedDate(rec) {
  if (!rec || !rec.createdAt) return new Date();
  if (typeof rec.createdAt.toDate === "function") return rec.createdAt.toDate();
  if (typeof rec.createdAt.seconds === "number") return new Date(rec.createdAt.seconds * 1000);
  const parsed = new Date(rec.createdAt);
  return Number.isNaN(parsed.getTime()) ? new Date() : parsed;
}

function buildDailySeries(recordings) {
  const byDay = new Map();
  const sorted = [...recordings].sort((a, b) => getCreatedDate(a) - getCreatedDate(b));

  for (const rec of sorted) {
    const dt = getCreatedDate(rec);
    const key = `${dt.getFullYear()}-${String(dt.getMonth() + 1).padStart(2, "0")}-${String(
      dt.getDate()
    ).padStart(2, "0")}`;
    const label = dt.toLocaleDateString("bn-BD", { month: "short", day: "numeric" });
    if (!byDay.has(key)) {
      byDay.set(key, {
        dayKey: key,
        label,
        incomingSec: 0,
        outgoingSec: 0,
        manualSec: 0,
        callCount: 0,
      });
    }
    const bucket = byDay.get(key);
    const dur = Math.max(0, Number(rec.durationSeconds || 0));
    bucket.callCount += 1;
    if (rec.callDirection === "INCOMING") {
      bucket.incomingSec += dur;
    } else if (rec.callDirection === "OUTGOING") {
      bucket.outgoingSec += dur;
    } else {
      bucket.manualSec += dur;
    }
  }

  return Array.from(byDay.values())
    .slice(-10)
    .map((b) => ({
      ...b,
      incomingMin: Number((b.incomingSec / 60).toFixed(2)),
      outgoingMin: Number((b.outgoingSec / 60).toFixed(2)),
      manualMin: Number((b.manualSec / 60).toFixed(2)),
      totalSec: b.incomingSec + b.outgoingSec + b.manualSec,
    }));
}

function buildRecentCallsSeries(recordings) {
  return [...recordings]
    .sort((a, b) => getCreatedDate(a) - getCreatedDate(b))
    .slice(-14)
    .map((rec, idx) => {
      const dt = getCreatedDate(rec);
      const rawName = String(rec.contactName || rec.phoneNumber || `কল ${idx + 1}`).trim();
      const shortName = rawName.length > 12 ? `${rawName.slice(0, 11)}…` : rawName;
      const durSec = Math.max(0, Number(rec.durationSeconds || 0));
      return {
        label: shortName,
        fullCaller: rawName,
        phoneNumber: rec.phoneNumber || "",
        direction:
          rec.callDirection === "INCOMING"
            ? "ইনকামিং"
            : rec.callDirection === "OUTGOING"
            ? "আউটগোয়িং"
            : "ম্যানুয়াল",
        durationSec: durSec,
        durationMin: Number((durSec / 60).toFixed(2)),
        timeLabel: dt.toLocaleTimeString("bn-BD", { hour: "2-digit", minute: "2-digit" }),
      };
    });
}

function createChartComponent(ReactModule, RechartsModule) {
  const h = ReactModule.createElement;
  const { useState, useMemo } = ReactModule;
  const {
    ResponsiveContainer,
    BarChart,
    Bar,
    AreaChart,
    Area,
    XAxis,
    YAxis,
    CartesianGrid,
    Tooltip,
    Legend,
  } = RechartsModule;

  function CustomTooltip({ active, payload, label, mode }) {
    if (!active || !payload || !payload.length) return null;
    const row = payload[0]?.payload;
    if (!row) return null;

    if (mode === "calls") {
      return h(
        "div",
        { className: "recharts-custom-tooltip" },
        h("div", { className: "rct-title" }, row.fullCaller || label),
        row.phoneNumber ? h("div", { className: "rct-sub" }, row.phoneNumber) : null,
        h(
          "div",
          { className: "rct-row" },
          h("span", null, `${row.direction} • ${row.timeLabel}`),
          h("strong", null, formatDurationMmSs(row.durationSec))
        )
      );
    }

    return h(
      "div",
      { className: "recharts-custom-tooltip" },
      h("div", { className: "rct-title" }, `${label} (${row.callCount}টি কল)`),
      row.incomingSec > 0
        ? h(
            "div",
            { className: "rct-row" },
            h("span", { style: { color: "#34d399" } }, "● ইনকামিং"),
            h("strong", null, formatDurationMmSs(row.incomingSec))
          )
        : null,
      row.outgoingSec > 0
        ? h(
            "div",
            { className: "rct-row" },
            h("span", { style: { color: "#38bdf8" } }, "● আউটগোয়িং"),
            h("strong", null, formatDurationMmSs(row.outgoingSec))
          )
        : null,
      row.manualSec > 0
        ? h(
            "div",
            { className: "rct-row" },
            h("span", { style: { color: "#fbbf24" } }, "● ম্যানুয়াল"),
            h("strong", null, formatDurationMmSs(row.manualSec))
          )
        : null,
      h(
        "div",
        { className: "rct-total" },
        h("span", null, "মোট সময়"),
        h("strong", null, formatDurationMmSs(row.totalSec))
      )
    );
  }

  return function VaultDurationAnalytics({ recordings, totalCount, isFiltered }) {
    const [mode, setMode] = useState("daily");

    const stats = useMemo(() => {
      const list = Array.isArray(recordings) ? recordings : [];
      const count = list.length;
      let totalSec = 0;
      let maxSec = 0;
      let incomingSec = 0;
      let outgoingSec = 0;
      for (const r of list) {
        const d = Math.max(0, Number(r.durationSeconds || 0));
        totalSec += d;
        if (d > maxSec) maxSec = d;
        if (r.callDirection === "INCOMING") incomingSec += d;
        if (r.callDirection === "OUTGOING") outgoingSec += d;
      }
      return {
        count,
        totalSec,
        avgSec: count > 0 ? Math.round(totalSec / count) : 0,
        maxSec,
        incomingSec,
        outgoingSec,
      };
    }, [recordings]);

    const dailyData = useMemo(() => buildDailySeries(recordings || []), [recordings]);
    const callsData = useMemo(() => buildRecentCallsSeries(recordings || []), [recordings]);

    if (!recordings || recordings.length === 0) {
      return h(
        "div",
        { className: "analytics-empty" },
        isFiltered && totalCount > 0
          ? "বর্তমান সার্চ বা ফিল্টারের সাথে কোনো কল সময়ের ডেটা মেলেনি।"
          : "প্রথম কল রেকর্ড সিঙ্ক হলে এখানে Recharts-এর মাধ্যমে কল সময়ের ভিজ্যুয়াল বিশ্লেষণ দেখাবে।"
      );
    }

    return h(
      "div",
      { className: "analytics-body" },
      h(
        "div",
        { className: "analytics-top-row" },
        h(
          "div",
          { className: "analytics-kpi-strip" },
          h(
            "div",
            { className: "analytics-kpi" },
            h("span", null, "গড় কল সময়"),
            h("strong", null, formatDurationMmSs(stats.avgSec))
          ),
          h(
            "div",
            { className: "analytics-kpi" },
            h("span", null, "দীর্ঘতম কল"),
            h("strong", null, formatDurationMmSs(stats.maxSec))
          ),
          h(
            "div",
            { className: "analytics-kpi" },
            h("span", null, "ইনকামিং / আউটগোয়িং"),
            h(
              "strong",
              null,
              `${formatDurationMmSs(stats.incomingSec)} / ${formatDurationMmSs(stats.outgoingSec)}`
            )
          )
        ),
        h(
          "div",
          { className: "analytics-mode-switch", role: "group", "aria-label": "চার্ট ভিউ পরিবর্তন" },
          h(
            "button",
            {
              type: "button",
              className: `chip ${mode === "daily" ? "active" : ""}`,
              onClick: () => setMode("daily"),
            },
            "দৈনিক প্রবণতা"
          ),
          h(
            "button",
            {
              type: "button",
              className: `chip ${mode === "calls" ? "active" : ""}`,
              onClick: () => setMode("calls"),
            },
            "সাম্প্রতিক কল"
          )
        )
      ),
      h(
        "div",
        { className: "analytics-chart-canvas" },
        h(
          ResponsiveContainer,
          { width: "100%", height: 235 },
          mode === "daily"
            ? h(
                BarChart,
                { data: dailyData, margin: { top: 10, right: 12, left: -10, bottom: 0 } },
                h(CartesianGrid, { stroke: "rgba(148, 163, 184, 0.12)", strokeDasharray: "4 4" }),
                h(XAxis, {
                  dataKey: "label",
                  stroke: "#94a3b8",
                  tick: { fill: "#94a3b8", fontSize: 12 },
                  axisLine: { stroke: "rgba(148, 163, 184, 0.25)" },
                }),
                h(YAxis, {
                  stroke: "#94a3b8",
                  tick: { fill: "#94a3b8", fontSize: 12 },
                  axisLine: { stroke: "rgba(148, 163, 184, 0.25)" },
                  unit: "m",
                }),
                h(Tooltip, {
                  cursor: { fill: "rgba(16, 185, 129, 0.08)" },
                  content: (props) => h(CustomTooltip, { ...props, mode: "daily" }),
                }),
                h(Legend, { wrapperStyle: { fontSize: "12px", paddingTop: "6px" } }),
                h(Bar, {
                  dataKey: "incomingMin",
                  name: "ইনকামিং (মিনিট)",
                  stackId: "dur",
                  fill: "#10b981",
                  radius: [0, 0, 0, 0],
                  maxBarSize: 42,
                }),
                h(Bar, {
                  dataKey: "outgoingMin",
                  name: "আউটগোয়িং (মিনিট)",
                  stackId: "dur",
                  fill: "#38bdf8",
                  radius: [0, 0, 0, 0],
                  maxBarSize: 42,
                }),
                h(Bar, {
                  dataKey: "manualMin",
                  name: "ম্যানুয়াল (মিনিট)",
                  stackId: "dur",
                  fill: "#fbbf24",
                  radius: [6, 6, 0, 0],
                  maxBarSize: 42,
                })
              )
            : h(
                AreaChart,
                { data: callsData, margin: { top: 10, right: 12, left: -10, bottom: 0 } },
                h(
                  "defs",
                  null,
                  h(
                    "linearGradient",
                    { id: "callDurationGrad", x1: "0", y1: "0", x2: "0", y2: "1" },
                    h("stop", { offset: "5%", stopColor: "#10b981", stopOpacity: 0.45 }),
                    h("stop", { offset: "95%", stopColor: "#38bdf8", stopOpacity: 0.02 })
                  )
                ),
                h(CartesianGrid, { stroke: "rgba(148, 163, 184, 0.12)", strokeDasharray: "4 4" }),
                h(XAxis, {
                  dataKey: "label",
                  stroke: "#94a3b8",
                  tick: { fill: "#94a3b8", fontSize: 11 },
                  axisLine: { stroke: "rgba(148, 163, 184, 0.25)" },
                }),
                h(YAxis, {
                  stroke: "#94a3b8",
                  tick: { fill: "#94a3b8", fontSize: 12 },
                  axisLine: { stroke: "rgba(148, 163, 184, 0.25)" },
                  unit: "s",
                }),
                h(Tooltip, {
                  content: (props) => h(CustomTooltip, { ...props, mode: "calls" }),
                }),
                h(Area, {
                  type: "monotone",
                  dataKey: "durationSec",
                  name: "কলের সময় (সেকেন্ড)",
                  stroke: "#34d399",
                  strokeWidth: 2.4,
                  fillOpacity: 1,
                  fill: "url(#callDurationGrad)",
                  activeDot: { r: 6, stroke: "#38bdf8", strokeWidth: 2, fill: "#0b1622" },
                })
              )
        )
      )
    );
  };
}

let cachedChartComponent = null;

export async function renderVaultDurationChart(containerEl, recordings, opts = {}) {
  if (!containerEl) return;
  try {
    const [ReactModule, ReactDomClient, RechartsModule] = await loadChartLibs();
    if (!cachedChartComponent) {
      cachedChartComponent = createChartComponent(ReactModule, RechartsModule);
    }
    if (!chartRoot || mountedContainer !== containerEl) {
      if (chartRoot) {
        chartRoot.unmount();
      }
      chartRoot = ReactDomClient.createRoot(containerEl);
      mountedContainer = containerEl;
    }
    chartRoot.render(
      ReactModule.createElement(cachedChartComponent, {
        recordings,
        totalCount: opts.totalCount ?? recordings.length,
        isFiltered: Boolean(opts.isFiltered),
      })
    );
  } catch (err) {
    console.warn("Recharts analytics unavailable:", err);
    containerEl.innerHTML =
      '<div class="analytics-empty">অফলাইন বা নেটওয়ার্ক সীমাবদ্ধতার কারণে Recharts চার্ট এখন লোড করা যায়নি; অনলাইনে আসলে স্বয়ংক্রিয়ভাবে দেখাবে।</div>';
  }
}

export function unmountVaultDurationChart() {
  if (chartRoot) {
    chartRoot.unmount();
    chartRoot = null;
    mountedContainer = null;
  }
}
