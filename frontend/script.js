/* Smart Touchless Waste Management - dashboard logic */
(() => {
  'use strict';

  // ------------------------------------------------------------------
  // Configuration
  // ------------------------------------------------------------------
  const DEFAULTS = {
    API_BASE_URL: '',
    DEVICE_ID: 'ESP32-BIN-01',
    POLL_INTERVAL_MS: 3000,
    HISTORY_REFRESH_MS: 15000,
    HISTORY_HOURS: 24,
    OFFLINE_THRESHOLD_SECONDS: 30,
  };
  const cfg = Object.assign({}, DEFAULTS, window.WMS_CONFIG || {});
  const params = new URLSearchParams(window.location.search);
  const API = (params.get('api') || cfg.API_BASE_URL).replace(/\/+$/, '');
  const DEVICE_ID = params.get('device') || cfg.DEVICE_ID;

  if (!API || API.includes('YOUR-RENDER-SERVICE')) {
    console.warn('API_BASE_URL is not configured. Set it in config.js or pass ?api=<url>.');
  }

  // ------------------------------------------------------------------
  // Constants
  // ------------------------------------------------------------------
  const STATUS_META = {
    EMPTY:            { label: 'Empty',            badge: 'badge-green',  color: '#16a34a' },
    LOW:              { label: 'Low',              badge: 'badge-green',  color: '#22c55e' },
    PARTIALLY_FILLED: { label: 'Partially Filled', badge: 'badge-blue',   color: '#2563eb' },
    HALF_FULL:        { label: 'Half Full',        badge: 'badge-amber',  color: '#d97706' },
    ALMOST_FULL:      { label: 'Almost Full',      badge: 'badge-orange', color: '#ea580c' },
    FULL:             { label: 'Full',             badge: 'badge-red',    color: '#dc2626' },
  };
  const STATUS_ORDER = ['EMPTY', 'LOW', 'PARTIALLY_FILLED', 'HALF_FULL', 'ALMOST_FULL', 'FULL'];
  const CACHE_KEY = 'wms-cache-v1';

  // ------------------------------------------------------------------
  // DOM shortcuts
  // ------------------------------------------------------------------
  const $ = (id) => document.getElementById(id);

  // ------------------------------------------------------------------
  // State
  // ------------------------------------------------------------------
  const state = {
    latest: null,
    device: null,
    backendOnline: null,
    lastGoodAt: null,
    lastLidStatus: null,
    lastLidMoveAt: null,
    alerts: new Map(),   // key -> { severity, title, detail, since, el }
    charts: {},
  };

  // ------------------------------------------------------------------
  // Helpers
  // ------------------------------------------------------------------
  const fmtPct = (v) => (v === null || v === undefined ? '—' : `${v}%`);
  const fmtCm = (v) => (v === null || v === undefined ? '— (no object)' : `${Number(v).toFixed(1)} cm`);

  const dtFormat = new Intl.DateTimeFormat('en-GB', {
    day: '2-digit', month: 'short', year: 'numeric',
    hour: '2-digit', minute: '2-digit', second: '2-digit',
  });
  const timeFormat = new Intl.DateTimeFormat('en-GB', {
    hour: '2-digit', minute: '2-digit', second: '2-digit',
  });

  function fmtDateTime(iso) {
    if (!iso) return '—';
    const d = new Date(iso);
    return Number.isNaN(d.getTime()) ? '—' : dtFormat.format(d);
  }

  function fmtClock(iso) {
    if (!iso) return '—';
    const d = new Date(iso);
    return Number.isNaN(d.getTime()) ? '—' : timeFormat.format(d);
  }

  function fmtAgo(seconds) {
    if (seconds === null || seconds === undefined) return '—';
    if (seconds < 60) return `${seconds} s ago`;
    if (seconds < 3600) return `${Math.floor(seconds / 60)} min ago`;
    if (seconds < 86400) return `${Math.floor(seconds / 3600)} h ago`;
    return `${Math.floor(seconds / 86400)} d ago`;
  }

  async function api(path) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 8000);
    try {
      const res = await fetch(API + path, { cache: 'no-store', signal: controller.signal });
      if (!res.ok) {
        const err = new Error(`HTTP ${res.status}`);
        err.status = res.status;
        throw err;
      }
      return await res.json();
    } finally {
      clearTimeout(timer);
    }
  }

  function setPill(el, kind, text) {
    el.className = `pill pill-${kind}`;
    el.innerHTML = `<span class="dot"></span> ${text}`;
  }

  function setBadge(el, kind, text) {
    el.className = `badge badge-${kind}`;
    el.textContent = text;
  }

  // ------------------------------------------------------------------
  // Cache ("last stored reading" while backend is unreachable)
  // ------------------------------------------------------------------
  function saveCache() {
    try {
      localStorage.setItem(CACHE_KEY, JSON.stringify({
        reading: state.latest,
        device: state.device,
        savedAt: Date.now(),
      }));
    } catch (e) { /* storage may be unavailable; ignore */ }
  }

  function restoreCache() {
    try {
      const raw = localStorage.getItem(CACHE_KEY);
      if (!raw) return;
      const cached = JSON.parse(raw);
      state.latest = cached.reading || null;
      state.device = cached.device || null;
      state.lastGoodAt = cached.savedAt || null;
    } catch (e) { /* ignore corrupt cache */ }
  }

  // ------------------------------------------------------------------
  // Rendering
  // ------------------------------------------------------------------
  function levelClass(pct) {
    if (pct >= 90) return 'level-critical';
    if (pct >= 75) return 'level-high';
    if (pct >= 50) return 'level-medium';
    return 'level-low';
  }

  function progressColor(pct) {
    if (pct >= 90) return '#dc2626';
    if (pct >= 75) return '#ea580c';
    if (pct >= 50) return '#d97706';
    return '#16a34a';
  }

  function renderReading(reading) {
    if (!reading) {
      $('stat-percentage').textContent = '--';
      $('stat-progress').style.width = '0%';
      $('stat-status').className = 'badge badge-gray';
      $('stat-status').textContent = '—';
      $('stat-status-note').textContent = 'No reading yet';
      $('bin-pct').textContent = '0%';
      $('bin-fill').style.height = '0%';
      return;
    }

    const pct = reading.garbagePercentage ?? 0;
    const meta = STATUS_META[reading.garbageStatus] || { label: reading.garbageStatus || '—', badge: 'badge-gray' };

    // Overview + bin
    $('stat-percentage').textContent = pct;
    $('stat-progress').style.width = `${pct}%`;
    $('stat-progress').style.backgroundColor = progressColor(pct);
    setBadge($('stat-status'), meta.badge.replace('badge-', ''), meta.label);
    $('bin-pct').textContent = `${pct}%`;
    $('bin-fill').style.height = `${pct}%`;
    $('bin-fill').className = `bin-fill ${levelClass(pct)}`;

    // Lid
    const lidOpen = reading.lidStatus === 'OPEN';
    $('bin-lid').classList.toggle('open', lidOpen);
    setBadge($('stat-lid'), lidOpen ? 'blue' : 'gray', lidOpen ? 'Open' : 'Closed');
    setBadge($('lid-value'), lidOpen ? 'blue' : 'gray', lidOpen ? 'OPEN' : 'CLOSED');
    $('lid-hand-distance').textContent = fmtCm(reading.handDistance);
    $('stat-lid-note').textContent = lidOpen
      ? 'Hand detected — lid held open'
      : 'Automatic touchless control';

    // Live readings
    $('live-hand').textContent = fmtCm(reading.handDistance);
    $('live-garbage-distance').textContent = fmtCm(reading.garbageDistance);
    $('live-percentage').textContent = fmtPct(pct);
    $('live-timestamp').textContent = fmtDateTime(reading.recordedAt);

    // Lid movement tracking
    if (state.lastLidStatus && reading.lidStatus && state.lastLidStatus !== reading.lidStatus) {
      state.lastLidMoveAt = reading.recordedAt || new Date().toISOString();
    }
    state.lastLidStatus = reading.lidStatus || null;
    $('lid-last-move').textContent = state.lastLidMoveAt ? fmtDateTime(state.lastLidMoveAt) : '—';
  }

  function renderDevice(device) {
    const online = Boolean(device && device.online);
    const registered = Boolean(device && device.registered);

    setBadge($('stat-online'), online ? 'green' : (registered ? 'red' : 'gray'),
      online ? 'Online' : (registered ? 'Offline' : 'Not registered'));
    $('stat-online-note').textContent = device && device.lastSeen
      ? `Last seen: ${fmtAgo(device.secondsSinceLastSeen)}`
      : 'No communication yet';

    $('device-id').textContent = DEVICE_ID;
    setBadge($('device-status'), online ? 'green' : (registered ? 'red' : 'gray'),
      online ? 'Online' : (registered ? 'Offline' : 'Not registered'));
    $('device-last-seen').textContent = device && device.lastSeen
      ? fmtDateTime(device.lastSeen)
      : '—';
    $('lid-auto').textContent = online ? 'Active (touchless)' : 'Standby (device offline)';
  }

  function renderBackend(status) {
    if (status === 'online') {
      setPill($('pill-backend'), 'ok', 'Backend: online');
      setBadge($('device-backend'), 'green', 'Online');
      $('last-updated').textContent = timeFormat.format(new Date());
    } else {
      setPill($('pill-backend'), 'bad', 'Backend: offline');
      setBadge($('device-backend'), 'red', 'Unreachable');
      $('last-updated').textContent = state.lastGoodAt
        ? `last data ${fmtClock(new Date(state.lastGoodAt).toISOString())}`
        : 'no data yet';
      setPill($('pill-device'), 'warn', 'ESP32: unknown');
      setBadge($('stat-online'), 'gray', 'Unknown');
      $('stat-online-note').textContent = 'Backend unreachable';
    }
  }

  // ------------------------------------------------------------------
  // Alerts (de-duplicated by key)
  // ------------------------------------------------------------------
  const ALERTS = {
    level75: { severity: 'warn', title: 'Garbage level reached 75%', detail: 'Plan a collection soon.' },
    level90: { severity: 'critical', title: 'Garbage level reached 90%', detail: 'Dustbin is almost full.' },
    full: { severity: 'critical', title: 'Dustbin is FULL', detail: 'Empty the dustbin immediately.' },
    offline: { severity: 'critical', title: 'ESP32 is offline', detail: 'No recent readings from the device.' },
    invalid: { severity: 'warn', title: 'Invalid sensor reading received', detail: 'Sensor values are outside the valid range.' },
    backend: { severity: 'info', title: 'Backend unreachable', detail: 'Showing the last stored reading; retrying automatically.' },
  };

  function activateAlert(key) {
    if (state.alerts.has(key)) return;
    const def = ALERTS[key];
    const li = document.createElement('li');
    li.className = `alert-item ${def.severity}`;
    li.innerHTML = `
      <div>
        <p class="alert-title">${def.title}</p>
        <p class="alert-time">${def.detail} &middot; ${timeFormat.format(new Date())}</p>
      </div>`;
    $('alert-list').appendChild(li);
    state.alerts.set(key, li);
  }

  function resolveAlert(key) {
    const li = state.alerts.get(key);
    if (li) {
      li.remove();
      state.alerts.delete(key);
    }
  }

  function updateAlerts() {
    const reading = state.latest;
    const device = state.device;

    const pct = reading ? reading.garbagePercentage : null;
    const conditions = {
      level75: pct !== null && pct >= 75,
      level90: pct !== null && pct >= 90,
      full: Boolean(reading && reading.garbageStatus === 'FULL'),
      offline: state.backendOnline === true && Boolean(device) && device.registered === true && device.online === false,
      invalid: Boolean(reading) && (
        pct === null || pct < 0 || pct > 100 ||
        (reading.handDistance !== null && reading.handDistance !== undefined && reading.handDistance < 0) ||
        (reading.garbageDistance !== null && reading.garbageDistance !== undefined && reading.garbageDistance < 0)
      ),
      backend: state.backendOnline === false,
    };

    Object.entries(conditions).forEach(([key, active]) => {
      if (active) activateAlert(key);
      else resolveAlert(key);
    });

    $('alert-count').textContent = state.alerts.size;
    $('alert-empty').style.display = state.alerts.size === 0 ? '' : 'none';
  }

  // ------------------------------------------------------------------
  // Charts
  // ------------------------------------------------------------------
  function chartDefaults() {
    Chart.defaults.font.family = '"Segoe UI", -apple-system, Inter, Roboto, Arial, sans-serif';
    Chart.defaults.color = '#64748b';
    Chart.defaults.borderColor = '#eef2f7';
  }

  function baseOptions(yTitle) {
    return {
      responsive: true,
      maintainAspectRatio: false,
      interaction: { mode: 'index', intersect: false },
      animation: { duration: 400 },
      plugins: {
        legend: { display: false },
        tooltip: {
          backgroundColor: '#0f172a',
          padding: 10,
          cornerRadius: 8,
          titleFont: { size: 12 },
          bodyFont: { size: 12 },
        },
      },
      scales: {
        x: {
          grid: { display: false },
          ticks: { maxTicksLimit: 8, maxRotation: 0 },
        },
        y: {
          beginAtZero: true,
          title: { display: Boolean(yTitle), text: yTitle, color: '#94a3b8', font: { size: 11 } },
          grid: { color: '#eef2f7' },
        },
      },
    };
  }

  function makeGradient(canvas, rgba) {
    const ctx = canvas.getContext('2d');
    const g = ctx.createLinearGradient(0, 0, 0, 260);
    g.addColorStop(0, rgba.replace('ALPHA', '0.22'));
    g.addColorStop(1, rgba.replace('ALPHA', '0'));
    return g;
  }

  function createCharts() {
    if (typeof Chart === 'undefined') {
      console.warn('Chart.js failed to load; charts disabled.');
      return;
    }
    chartDefaults();

    state.charts.level = new Chart($('chart-level'), {
      type: 'line',
      data: { labels: [], datasets: [{
        label: 'Garbage level',
        data: [],
        borderColor: '#2563eb',
        borderWidth: 2,
        pointRadius: 0,
        pointHitRadius: 8,
        tension: 0.35,
        fill: true,
        backgroundColor: makeGradient($('chart-level'), 'rgba(37, 99, 235, ALPHA)'),
      }]},
      options: {
        ...baseOptions('%'),
        scales: { ...baseOptions('%').scales, y: { ...baseOptions('%').scales.y, suggestedMax: 100, ticks: { callback: (v) => `${v}%` } } },
      },
    });

    state.charts.distance = new Chart($('chart-distance'), {
      type: 'line',
      data: { labels: [], datasets: [{
        label: 'Garbage distance',
        data: [],
        borderColor: '#d97706',
        borderWidth: 2,
        pointRadius: 0,
        pointHitRadius: 8,
        tension: 0.35,
        fill: true,
        backgroundColor: makeGradient($('chart-distance'), 'rgba(217, 119, 6, ALPHA)'),
      }]},
      options: {
        ...baseOptions('cm'),
        scales: { ...baseOptions('cm').scales, y: { ...baseOptions('cm').scales.y, ticks: { callback: (v) => `${v} cm` } } },
      },
    });

    state.charts.status = new Chart($('chart-status'), {
      type: 'line',
      data: { labels: [], datasets: [{
        label: 'Status',
        data: [],
        stepped: 'after',
        borderColor: '#94a3b8',
        borderWidth: 2,
        pointRadius: 0,
        pointHitRadius: 10,
        fill: false,
      }]},
      options: {
        ...baseOptions(''),
        plugins: {
          ...baseOptions('').plugins,
          tooltip: {
            ...baseOptions('').plugins.tooltip,
            callbacks: {
              label: (item) => `Status: ${STATUS_ORDER[item.parsed.y] || '—'}`,
            },
          },
        },
        scales: {
          x: baseOptions('').scales.x,
          y: {
            beginAtZero: true,
            max: STATUS_ORDER.length - 0.4,
            grid: { color: '#eef2f7' },
            afterBuildTicks: (axis) => {
              axis.ticks = STATUS_ORDER.map((_, i) => ({ value: i }));
            },
            ticks: {
              stepSize: 1,
              callback: (v) => (Number.isInteger(v) && STATUS_ORDER[v] ? STATUS_ORDER[v].replace('_', ' ') : ''),
              font: { size: 10 },
            },
          },
        },
      },
    });
  }

  function chartLabels(points) {
    return points.map((p) => fmtClock(p.recordedAt));
  }

  function updateCharts(points) {
    if (!state.charts.level) return;
    const labels = chartLabels(points);

    state.charts.level.data.labels = labels;
    state.charts.level.data.datasets[0].data = points.map((p) => p.garbagePercentage);
    state.charts.level.update('none');

    state.charts.distance.data.labels = labels;
    state.charts.distance.data.datasets[0].data = points.map((p) => p.garbageDistance);
    state.charts.distance.update('none');

    state.charts.status.data.labels = labels;
    state.charts.status.data.datasets[0].data = points.map((p) => {
      const idx = STATUS_ORDER.indexOf(p.garbageStatus);
      return idx >= 0 ? idx : null;
    });
    state.charts.status.data.datasets[0].pointBackgroundColor = points.map((p) => {
      const meta = STATUS_META[p.garbageStatus];
      return meta ? meta.color : '#94a3b8';
    });
    state.charts.status.update('none');

    // Recover the last known lid movement from history (survives page reload).
    for (let i = 1; i < points.length; i++) {
      if (points[i].lidStatus !== points[i - 1].lidStatus) {
        if (!state.lastLidMoveAt || new Date(points[i].recordedAt) > new Date(state.lastLidMoveAt)) {
          state.lastLidMoveAt = points[i].recordedAt;
        }
      }
    }
    if (state.lastLidMoveAt) $('lid-last-move').textContent = fmtDateTime(state.lastLidMoveAt);
  }

  // ------------------------------------------------------------------
  // Polling
  // ------------------------------------------------------------------
  async function poll() {
    try {
      const latestRequest = api(`/api/readings/latest?deviceId=${encodeURIComponent(DEVICE_ID)}`)
        .catch((err) => {
          if (err.status === 404) return null;
          throw err;
        });
      const [latest, device] = await Promise.all([
        latestRequest,
        api(`/api/device/status?deviceId=${encodeURIComponent(DEVICE_ID)}`),
      ]);

      state.backendOnline = true;
      state.latest = latest;
      state.device = device;
      state.lastGoodAt = Date.now();

      renderReading(latest);
      renderDevice(device);
      renderBackend('online');
      setPill($('pill-device'), device.online ? 'ok' : 'bad',
        device.online ? 'ESP32: online' : (device.registered ? 'ESP32: offline' : 'ESP32: not registered'));
      updateAlerts();
      saveCache();
    } catch (err) {
      state.backendOnline = false;
      renderBackend('offline');
      updateAlerts();
    } finally {
      setTimeout(poll, cfg.POLL_INTERVAL_MS);
    }
  }

  async function refreshHistory() {
    try {
      const points = await api(
        `/api/readings/history?deviceId=${encodeURIComponent(DEVICE_ID)}` +
        `&hours=${cfg.HISTORY_HOURS}&limit=1000`
      );
      updateCharts(points);
    } catch (err) {
      console.warn('History refresh failed:', err.message);
    } finally {
      setTimeout(refreshHistory, cfg.HISTORY_REFRESH_MS);
    }
  }

  async function refreshStats() {
    try {
      const stats = await api(`/api/dashboard/stats?deviceId=${encodeURIComponent(DEVICE_ID)}`);
      if (stats.totalReadings > 0) {
        $('stat-foot').textContent =
          `24 h max ${stats.maxPercentageLast24h}% · avg ${stats.averagePercentageLast24h}% · ${stats.readingsLast24h} readings`;
        $('stat-status-note').textContent =
          `${stats.readingsLast24h} readings in the last 24 h`;
      } else {
        $('stat-foot').textContent = 'No readings stored yet';
      }
    } catch (err) {
      /* stats are optional sugar; ignore failures */
    } finally {
      setTimeout(refreshStats, cfg.HISTORY_REFRESH_MS);
    }
  }

  // ------------------------------------------------------------------
  // Init
  // ------------------------------------------------------------------
  function init() {
    $('footer-api').textContent = API || 'API not configured';

    restoreCache();
    if (state.latest) {
      renderReading(state.latest);
      renderDevice(state.device);
    }

    createCharts();
    poll();
    refreshHistory();
    refreshStats();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
