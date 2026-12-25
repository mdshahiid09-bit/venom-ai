#!/usr/bin/env node
/**
 * Venom AI <-> Antigravity CLI (agy 1.5.29+) Production Bridge
 * Zero external npm dependencies (pure Node.js built-in http, fs, path, child_process).
 *
 * Features:
 *  - GET  /v1/status            -> { bridgeOnline, authenticated, loginPending, cliVersion, quotaText, quotaMetrics, models, modelEntries, uptimeSec, pid }
 *  - GET  /v1/models            -> OpenAI-compatible + rich modelEntries from `agy models`
 *  - GET  /v1/quota             -> Live parsed quota metrics + raw `agy usage`
 *  - POST /v1/auth/login        -> Spawns interactive `agy login` (stdin kept open) & returns OAuth URL
 *  - POST /v1/auth/submit-code  -> Pipes pasted OAuth code/token into `agy login` stdin & syncs models/quota
 *  - POST /v1/auth/logout       -> Runs `agy logout`
 *  - POST /v1/chat/stream       -> Real-time NDJSON streaming via `agy -p ... --output-format stream-json` + live step events + workspace file diffing
 *  - POST /v1/chat/completions  -> Non-streaming fallback compatible endpoint
 *
 * Start in Termux:
 *   node "/storage/emulated/0/Venom Ai/venom-ai/scripts/venom_agy_bridge.mjs"
 */

import http from "node:http";
import https from "node:https";
import os from "node:os";
import { execFile, spawn } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

process.on("uncaughtException", (err) => console.error("[Venom-AGY] uncaughtException:", err?.message || err));
process.on("unhandledRejection", (err) => console.error("[Venom-AGY] unhandledRejection:", err?.message || err));
const cliPortIdx = process.argv.indexOf("--port");
const cliPort = cliPortIdx >= 0 && process.argv[cliPortIdx + 1] ? Number(process.argv[cliPortIdx + 1]) : 0;
const PORT = Number(cliPort || process.env.VENOM_AGY_PORT || 8787);
const HOST = "127.0.0.1";
const AGY_BIN = process.env.AGY_BIN || (
  fs.existsSync("/root/.local/bin/agy") ? "/root/.local/bin/agy" :
  fs.existsSync("/usr/local/bin/agy") ? "/usr/local/bin/agy" :
  "agy"
);
const AGY_ENV = {
  ...process.env,
  NO_COLOR: "1",
  TERM: "dumb",
  BROWSER: "echo",
  DISPLAY: "",
  DBUS_SESSION_BUS_ADDRESS: "",
  SSH_CONNECTION: process.env.SSH_CONNECTION || "127.0.0.1 54321 127.0.0.1 22",
  PATH: `/root/.local/bin:/usr/local/bin:${process.env.PATH || "/usr/bin:/bin"}`,
};
const STARTED_AT = Date.now();

const PREVIEW_PORT = Number(process.env.VENOM_PREVIEW_PORT || 8788);
let previewServer = null;
let previewState = { running: false, dir: "", entryFile: "index.html", url: "", port: PREVIEW_PORT };

const MIME_TYPES = {
  ".html": "text/html; charset=utf-8",
  ".htm": "text/html; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".mjs": "application/javascript; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".gif": "image/gif",
  ".webp": "image/webp",
  ".ico": "image/x-icon",
  ".wasm": "application/wasm",
  ".mp3": "audio/mpeg",
  ".wav": "audio/wav",
  ".ogg": "audio/ogg",
  ".woff2": "font/woff2",
  ".woff": "font/woff",
  ".ttf": "font/ttf",
  ".txt": "text/plain; charset=utf-8",
};

function stopPreviewServer() {
  if (previewServer) {
    try { previewServer.close(); } catch {}
    previewServer = null;
  }
  previewState = { running: false, dir: "", entryFile: "index.html", url: "", port: PREVIEW_PORT };
}

function startStaticPreviewServer(rootDir, entryFile = "index.html") {
  return new Promise((resolve) => {
    const absRoot = path.resolve(rootDir);
    if (!fs.existsSync(absRoot)) {
      return resolve({ ok: false, url: "", error: "Preview directory not found" });
    }
    const cleanEntry = String(entryFile || "index.html").replace(/^\/+/, "");
    const url = `http://127.0.0.1:${PREVIEW_PORT}/${cleanEntry}`;

    // If server already listening, just swap rootDir + entryFile live!
    if (previewServer && previewState.running) {
      previewState = { running: true, dir: absRoot, entryFile: cleanEntry, url, port: PREVIEW_PORT };
      console.log(`[Venom-Preview] Updated live localhost root -> ${absRoot} (${url})`);
      return resolve({ ok: true, url, dir: absRoot, port: PREVIEW_PORT });
    }

    const srv = http.createServer((req, res) => {
      const reqUrl = decodeURIComponent((req.url || "/").split("?")[0]);
      let rel = reqUrl === "/" ? previewState.entryFile : reqUrl.replace(/^\/+/, "");
      let target = path.resolve(previewState.dir, rel);
      if (!target.startsWith(previewState.dir)) {
        res.writeHead(403);
        return res.end("Forbidden");
      }
      if (fs.existsSync(target) && fs.statSync(target).isDirectory()) {
        target = path.join(target, "index.html");
      }
      if (!fs.existsSync(target) || !fs.statSync(target).isFile()) {
        // SPA fallback to entryFile
        const fallback = path.join(previewState.dir, previewState.entryFile);
        if (fs.existsSync(fallback)) target = fallback;
        else {
          res.writeHead(404);
          return res.end("Not found");
        }
      }
      const ext = path.extname(target).toLowerCase();
      res.writeHead(200, {
        "Content-Type": MIME_TYPES[ext] || "application/octet-stream",
        "Cache-Control": "no-store",
        "Access-Control-Allow-Origin": "*",
      });
      fs.createReadStream(target).pipe(res);
    });

    srv.on("error", (err) => {
      console.log(`[Venom-Preview] Server error: ${err.message}`);
      resolve({ ok: false, url: "", error: err.message });
    });

    srv.listen(PREVIEW_PORT, "127.0.0.1", () => {
      previewServer = srv;
      previewState = { running: true, dir: absRoot, entryFile: cleanEntry, url, port: PREVIEW_PORT };
      console.log(`[Venom-Preview] Live localhost server running at ${url} (serving ${absRoot})`);
      resolve({ ok: true, url, dir: absRoot, port: PREVIEW_PORT });
    });
  });
}

function isLocalUrlReachable(targetUrl) {
  return new Promise((resolve) => {
    try {
      const req = http.get(targetUrl, { timeout: 800 }, (res) => {
        res.resume();
        resolve(res.statusCode >= 200 && res.statusCode < 500);
      });
      req.on("error", () => resolve(false));
      req.on("timeout", () => { req.destroy(); resolve(false); });
    } catch {
      resolve(false);
    }
  });
}

async function autoLaunchWebsitePreview(touchedFiles, workspaceDir, replyText) {
  const txt = replyText || "";

  // 1. Check if reply mentions a non-bridge localhost URL that is ACTUALLY STILL ALIVE after agy exited
  const urlMatches = txt.match(/https?:\/\/(?:localhost|127\.0\.0\.1):(\d+)(?:\/[^\s`)"'<>\]]*)?/gi) || [];
  for (const raw of urlMatches) {
    const clean = raw.replace(/[`.,;:!?)\]]+$/, "").replace(/localhost/i, "127.0.0.1");
    if (!clean.includes(`:${PORT}`)) {
      const alive = await isLocalUrlReachable(clean);
      if (alive) return clean;
    }
  }

  // 2. Find any created/edited HTML file (prioritizing index.html)
  const htmlFiles = (touchedFiles || []).filter((f) => /\.html?$/i.test(f) && fs.existsSync(f));
  let chosenHtml = htmlFiles.find((f) => path.basename(f).toLowerCase() === "index.html") || htmlFiles[0] || "";

  // 3. Extract any explicit HTML file path mentioned in agy's reply (e.g. file:///root/index.html or /root/index.html)
  if (!chosenHtml) {
    const fileMatches = txt.match(/(?:file:\/\/)?(\/[\w./-]+\.html?)/gi) || [];
    for (const fm of fileMatches) {
      const cleanPath = fm.replace(/^file:\/\//i, "");
      if (fs.existsSync(cleanPath)) {
        chosenHtml = cleanPath;
        break;
      }
    }
  }

  // 4. If user/agy mentioned localhost, server, preview, or index.html (or touched files), scan workspaceDir AND /root
  const mentionsWeb = /localhost|127\.0\.0\.1|index\.html|preview|server|browser|website/i.test(txt);
  if (!chosenHtml && (mentionsWeb || (touchedFiles || []).length > 0)) {
    const searchRoots = [workspaceDir, "/root"].filter((d) => d && fs.existsSync(d));
    for (const root of searchRoots) {
      const pkgPath = path.join(root, "package.json");
      const pkgTouched = (touchedFiles || []).some((f) => path.basename(f) === "package.json");
      if (pkgTouched && fs.existsSync(pkgPath)) {
        try {
          const pkg = JSON.parse(fs.readFileSync(pkgPath, "utf8"));
          if (pkg.scripts && pkg.scripts.build && !fs.existsSync(path.join(root, "dist", "index.html"))) {
            await new Promise((resolve) => {
              execFile("/bin/bash", ["-lc", "npm install && npm run build"], { cwd: root, env: AGY_ENV, timeout: 120000 }, () => resolve());
            });
          }
        } catch {}
      }
      for (const rel of ["dist/index.html", "build/index.html", "public/index.html", "index.html"]) {
        const candidate = path.join(root, rel);
        if (fs.existsSync(candidate)) {
          chosenHtml = candidate;
          break;
        }
      }
      if (chosenHtml) break;
    }
  }

  if (!chosenHtml) return "";
  const dir = path.dirname(chosenHtml);
  const entry = path.basename(chosenHtml);
  const res = await startStaticPreviewServer(dir, entry);
  return res.ok ? res.url : "";
}


let activeLoginChild = null;
const activeStreamChildren = new Map();
const MAX_PARALLEL_SESSIONS = 3;
let cachedExtensions = { agents: [], mcpServers: [], plugins: [], conversations: [], updatedAt: 0 };
let activeLoginOutput = "";

function runCmd(args, opts = {}) {
  return new Promise((resolve) => {
    execFile(
      AGY_BIN,
      args,
      {
        timeout: opts.timeoutMs || 25000,
        maxBuffer: 12 * 1024 * 1024,
        cwd: opts.cwd && fs.existsSync(opts.cwd) ? opts.cwd : process.cwd(),
        env: AGY_ENV,
      },
      (err, stdout, stderr) => {
        resolve({
          ok: !err,
          code: err?.code ?? 0,
          stdout: (stdout || "").trim(),
          stderr: (stderr || "").trim(),
        });
      }
    );
  });
}

function stripAnsi(s) {
  return (s || "").replace(/\x1B\[[0-9;]*[mKHFJ]/g, "").trim();
}

function parseModelsDetailed(raw) {
  const clean = stripAnsi(raw);
  const models = [];
  const entries = [];
  for (const line of clean.split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed) continue;
    if (/^(available|models|name|id|---|===|usage|error|not logged|selected|current)/i.test(trimmed)) continue;
    const cleanedLine = trimmed.replace(/^[\*\-•>✓✔]\s*/, "").trim();
    const idMatch = cleanedLine.match(/^([a-zA-Z0-9._\/:-]{3,80})/);
    if (!idMatch || !/[a-zA-Z]/.test(idMatch[1])) continue;
    const id = idMatch[1];
    if (models.includes(id)) continue;
    models.push(id);

    const rest = cleanedLine.slice(id.length).replace(/^[\s\-–:|()]+/, "").trim();
    const lower = (id + " " + rest).toLowerCase();
    let tier = "Standard";
    if (lower.includes("xhigh")) tier = "XHigh";
    else if (lower.includes("high")) tier = "High";
    else if (lower.includes("medium")) tier = "Medium";
    else if (lower.includes("low")) tier = "Low";
    else if (lower.includes("pro") || lower.includes("opus") || lower.includes("ultra")) tier = "Pro";
    else if (lower.includes("flash") || lower.includes("haiku") || lower.includes("mini")) tier = "Fast";

    const displayName = rest && rest.length >= 3 && rest.length <= 64
      ? rest
      : id.replace(/[-_]+/g, " ").replace(/\b\w/g, (c) => c.toUpperCase());

    entries.push({ id, displayName, tier, raw: cleanedLine });
  }
  return { models, entries };
}

function parseQuotaMetrics(raw) {
  const clean = stripAnsi(raw);
  if (!clean) return [];
  const metrics = [];
  for (const line of clean.split(/\r?\n/)) {
    const t = line.trim();
    if (!t || /^[-=_]{3,}$/.test(t)) continue;

    // 1. Native agy 1.6.4 TSV format:
    // "Gemini Models\tWeekly Limit Remaining\t71%\t2026-12-31T10:03:29Z"
    if (t.includes("\t")) {
      const cols = t.split("\t").map((c) => c.trim()).filter(Boolean);
      if (cols.length >= 3) {
        const group = cols[0];
        const label = cols[1];
        const pctMatch = cols[2].match(/(\d{1,3})\s*%/);
        const rawPct = pctMatch ? Math.max(0, Math.min(100, parseInt(pctMatch[1], 10))) : null;
        const resetAt = cols[3] && /\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/.test(cols[3]) ? cols[3] : "";
        const isRemaining = /remaining|left|available|free/i.test(label) && !/\bused\b/i.test(label);
        const valueText = [
          rawPct !== null ? `${rawPct}%` : cols[2],
          resetAt ? `resets ${resetAt}` : ""
        ].filter(Boolean).join(" • ");
        metrics.push({
          label: label.slice(0, 64),
          valueText: valueText.slice(0, 120),
          percent: rawPct,
          isRemaining,
          resetAt,
          group: group.slice(0, 48),
        });
        continue;
      }
    }

    const pctMatch = t.match(/(\d{1,3})\s*%/);
    const rawPct = pctMatch ? Math.max(0, Math.min(100, parseInt(pctMatch[1], 10))) : null;
    const isRemainingPct = rawPct !== null && /remaining|left|available|free/i.test(t) && !/\bused\b/i.test(t);
    const isoMatch = t.match(/\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?Z/);
    const resetAt = isoMatch ? isoMatch[0] : "";

    // Split on ":" only when it is a real key:value label (NOT inside an ISO timestamp!)
    const colonIdx = t.indexOf(":");
    const isIsoColon = colonIdx > 0 && resetAt && t.slice(0, colonIdx).includes(resetAt.slice(0, 10));
    if (colonIdx > 0 && !isIsoColon) {
      const label = t.slice(0, colonIdx).replace(/^[\*\-•>]\s*/, "").trim();
      const val = t.slice(colonIdx + 1).trim();
      if (label && val) {
        metrics.push({
          label: label.slice(0, 64),
          valueText: val.slice(0, 120),
          percent: rawPct,
          isRemaining: rawPct !== null ? isRemainingPct : null,
          resetAt,
          group: "",
        });
        continue;
      }
    }
    if (rawPct !== null || /quota|limit|remaining|reset|plan|tier|used|token|request/i.test(t)) {
      const label = t.replace(/\d{1,3}\s*%/g, "").replace(/[|•\[\]]+/g, " ").trim().slice(0, 64) || "Quota";
      metrics.push({
        label,
        valueText: t.slice(0, 120),
        percent: rawPct,
        isRemaining: rawPct !== null ? isRemainingPct : null,
        resetAt,
        group: "",
      });
    }
  }
  return metrics.slice(0, 16);
}

function looksUnauthenticated(text) {
  const lower = (text || "").toLowerCase();
  return (
    lower.includes("not logged in") ||
    lower.includes("not authenticated") ||
    lower.includes("please log in") ||
    lower.includes("run `agy login`") ||
    lower.includes("agy login") ||
    lower.includes("unauthorized") ||
    lower.includes("sign in")
  );
}

async function readJsonBody(req) {
  return new Promise((resolve) => {
    let data = "";
    req.on("data", (chunk) => {
      data += chunk;
      if (data.length > 8 * 1024 * 1024) req.destroy();
    });
    req.on("end", () => {
      try {
        resolve(data ? JSON.parse(data) : {});
      } catch {
        resolve({});
      }
    });
  });
}

function sendJson(res, status, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Headers": "Content-Type, Authorization",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  });
  res.end(body);
}

function parseSimpleList(raw) {
  const clean = stripAnsi(raw);
  if (!clean) return [];
  return clean
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l.length > 1 && !/^[-=_]{3,}$/.test(l) && !/^(no |none|not logged|error:|usage:)/i.test(l))
    .slice(0, 30);
}

let cachedStatus = null;
let cachedStatusAt = 0;
let statusRefreshInFlight = null;

function getCachedOrFreshStatus(forceFresh = false) {
  const ageMs = Date.now() - cachedStatusAt;
  if (!forceFresh && cachedStatus && ageMs < 60000) {
    // Refresh in background if older than 8 seconds
    if (ageMs > 8000 && !statusRefreshInFlight) {
      statusRefreshInFlight = collectAgyStatus()
        .then((st) => { cachedStatus = st; cachedStatusAt = Date.now(); return st; })
        .finally(() => { statusRefreshInFlight = null; });
    }
    return Promise.resolve({ ...cachedStatus, uptimeSec: Math.floor((Date.now() - STARTED_AT) / 1000) });
  }
  if (!statusRefreshInFlight) {
    statusRefreshInFlight = collectAgyStatus()
      .then((st) => { cachedStatus = st; cachedStatusAt = Date.now(); return st; })
      .finally(() => { statusRefreshInFlight = null; });
  }
  return statusRefreshInFlight;
}

let lastConfirmedAuth = {
  authenticatedAt: 0,
  accountEmail: "",
  accountName: "",
  accountPictureUrl: "",
  accountPlan: "",
  models: [],
  modelEntries: [],
  quotaText: "",
  quotaMetrics: [],
};

let cachedUserInfo = { email: "", name: "", picture: "", fetchedAt: 0 };

function decodeJwtPayloadSafe(jwt) {
  try {
    const parts = String(jwt || "").split(".");
    if (parts.length < 2) return null;
    const b64 = parts[1].replace(/-/g, "+").replace(/_/g, "/");
    const padded = b64 + "=".repeat((4 - (b64.length % 4)) % 4);
    return JSON.parse(Buffer.from(padded, "base64").toString("utf8"));
  } catch {
    return null;
  }
}

function fetchGoogleUserInfo(accessToken) {
  return new Promise((resolve) => {
    if (!accessToken) return resolve(null);
    const req = https.request(
      {
        hostname: "www.googleapis.com",
        path: "/oauth2/v3/userinfo",
        method: "GET",
        headers: { Authorization: `Bearer ${accessToken}` },
        timeout: 5000,
      },
      (resp) => {
        let body = "";
        resp.on("data", (chunk) => {
          body += chunk;
          if (body.length > 65536) req.destroy();
        });
        resp.on("end", () => {
          if (resp.statusCode !== 200) return resolve(null);
          try {
            const j = JSON.parse(body);
            resolve({
              email: typeof j.email === "string" ? j.email.trim() : "",
              name: typeof j.name === "string" ? j.name.trim() : (typeof j.given_name === "string" ? j.given_name.trim() : ""),
              picture: typeof j.picture === "string" ? j.picture.trim() : "",
            });
          } catch {
            resolve(null);
          }
        });
      }
    );
    req.on("timeout", () => { req.destroy(); resolve(null); });
    req.on("error", () => resolve(null));
    req.end();
  });
}

async function readLocalGoogleProfile() {
  const homeCandidates = [...new Set([process.env.HOME || "", "/root", os.homedir()].filter(Boolean))];
  let email = "";
  let name = "";
  let picture = "";
  let accessToken = "";

  for (const h of homeCandidates) {
    const unifiedPath = path.join(h, ".gemini", "antigravity-cli", "antigravity-oauth-token-unified");
    try {
      if (fs.existsSync(unifiedPath)) {
        const obj = JSON.parse(fs.readFileSync(unifiedPath, "utf8"));
        if (!email && typeof obj.id_token_email === "string") email = obj.id_token_email.trim();
        if (!accessToken && obj.token && typeof obj.token.access_token === "string") {
          accessToken = obj.token.access_token.trim();
        }
        if (typeof obj.id_token === "string") {
          const claims = decodeJwtPayloadSafe(obj.id_token);
          if (claims) {
            if (!email && typeof claims.email === "string") email = claims.email.trim();
            if (!name && typeof claims.name === "string") name = claims.name.trim();
            if (!picture && typeof claims.picture === "string") picture = claims.picture.trim();
          }
        }
      }
    } catch {}

    const oauthCredsPath = path.join(h, ".gemini", "oauth_creds.json");
    try {
      if (fs.existsSync(oauthCredsPath)) {
        const obj = JSON.parse(fs.readFileSync(oauthCredsPath, "utf8"));
        if (!accessToken && typeof obj.access_token === "string") accessToken = obj.access_token.trim();
        if (typeof obj.id_token === "string") {
          const claims = decodeJwtPayloadSafe(obj.id_token);
          if (claims) {
            if (!email && typeof claims.email === "string") email = claims.email.trim();
            if (!name && typeof claims.name === "string") name = claims.name.trim();
            if (!picture && typeof claims.picture === "string") picture = claims.picture.trim();
          }
        }
      }
    } catch {}

    const googleAccountsPath = path.join(h, ".gemini", "google_accounts.json");
    try {
      if (fs.existsSync(googleAccountsPath)) {
        const obj = JSON.parse(fs.readFileSync(googleAccountsPath, "utf8"));
        if (!email && typeof obj.active === "string") email = obj.active.trim();
      }
    } catch {}
  }

  // Fetch real Google display name & photo via active access_token (cached 30 min, NEVER logs token)
  const cacheFresh = Date.now() - cachedUserInfo.fetchedAt < 30 * 60 * 1000 &&
    (!email || !cachedUserInfo.email || cachedUserInfo.email.toLowerCase() === email.toLowerCase());
  if (cacheFresh && (cachedUserInfo.name || cachedUserInfo.picture)) {
    email = email || cachedUserInfo.email;
    name = name || cachedUserInfo.name;
    picture = picture || cachedUserInfo.picture;
  } else if (accessToken && (!name || !picture || !email)) {
    const info = await fetchGoogleUserInfo(accessToken);
    if (info) {
      email = email || info.email;
      name = name || info.name;
      picture = picture || info.picture;
      cachedUserInfo = { email, name, picture, fetchedAt: Date.now() };
    }
  }

  return { email, name, picture, plan: "" };
}

function hasPersistedAuthFiles() {
  const roots = [
    "/root/.gemini/antigravity-cli",
    path.join(os.homedir(), ".gemini", "antigravity-cli"),
    "/root/.config",
    "/root/.local/state",
    "/root/.antigravity",
    "/root/.agy",
  ];
  const scan = (dir, depth) => {
    if (depth > 3) return false;
    try {
      if (!fs.existsSync(dir)) return false;
      for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
        const full = path.join(dir, entry.name);
        if (entry.isDirectory()) {
          if (scan(full, depth + 1)) return true;
        } else if (entry.isFile()) {
          const lower = entry.name.toLowerCase();
          if (
            lower.includes("auth") ||
            lower.includes("token") ||
            lower.includes("cred") ||
            lower.includes("session") ||
            lower.includes("oauth") ||
            lower.includes("account") ||
            lower.endsWith(".json") ||
            lower.endsWith(".db")
          ) {
            try {
              if (fs.statSync(full).size > 16) return true;
            } catch {}
          }
        }
      }
    } catch {}
    return false;
  };
  return roots.some((r) => scan(r, 0));
}

async function collectAgyStatus() {
  const vaultPresent = hasPersistedAuthFiles();
  let verRes, usageRes, modelsRes, agentsRes, mcpRes, pluginRes, convRes;
  if (!vaultPresent && lastConfirmedAuth.authenticatedAt === 0) {
    // Fast pre-login probe: avoid spawning 7 parallel PRoot Node processes before user has signed in
    [verRes, usageRes] = await Promise.all([
      runCmd(["--version"], { timeoutMs: 8000 }),
      runCmd(["usage"], { timeoutMs: 12000 }),
    ]);
    const empty = { ok: false, stdout: "", stderr: "" };
    modelsRes = empty;
    agentsRes = empty;
    mcpRes = empty;
    pluginRes = empty;
    convRes = empty;
  } else {
    // Phase 3 Turbo Sync: only run lightweight core probes (--version, usage, models);
    // agents/mcp/plugins/conversations are lazy-loaded on demand via GET /v1/extensions.
    [verRes, usageRes, modelsRes] = await Promise.all([
      runCmd(["--version"], { timeoutMs: 8000 }),
      runCmd(["usage"], { timeoutMs: 16000 }),
      runCmd(["models"], { timeoutMs: 16000 }),
    ]);
    const empty = { ok: false, stdout: "", stderr: "" };
    agentsRes = empty;
    mcpRes = empty;
    pluginRes = empty;
    convRes = empty;
  }
  const agyInstalled = verRes.ok && Boolean(stripAnsi(verRes.stdout));
  const cliVersion = agyInstalled ? (stripAnsi(verRes.stdout).split(/\r?\n/)[0] || "installed") : "not-installed";
  let usageText = stripAnsi(usageRes.stdout || usageRes.stderr);
  let modelsRaw = stripAnsi(modelsRes.stdout || modelsRes.stderr);
  let { models, entries } = parseModelsDetailed(modelsRaw);
  let quotaMetrics = parseQuotaMetrics(usageText);
  const profile = await readLocalGoogleProfile();
  let emailMatch = usageText.match(/[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/);
  const detectedEmail = profile.email || (emailMatch ? emailMatch[0] : "");
  const detectedName = profile.name || "";
  const detectedPicture = profile.picture || "";
  const detectedPlan = profile.plan || "";

  let explicitUnauth =
    looksUnauthenticated(usageText) ||
    looksUnauthenticated(modelsRaw);

  // If both probes failed transiently (e.g. Android Doze wakeup / slow network) without an explicit
  // auth rejection, retry once silently so the user is never falsely signed out.
  if (agyInstalled && !explicitUnauth && !usageRes.ok && !modelsRes.ok) {
    const retryModels = await runCmd(["models"], { timeoutMs: 22000 });
    const retryRaw = stripAnsi(retryModels.stdout || retryModels.stderr);
    if (retryModels.ok && !looksUnauthenticated(retryRaw)) {
      modelsRes = retryModels;
      modelsRaw = retryRaw;
      const parsed = parseModelsDetailed(modelsRaw);
      models = parsed.models;
      entries = parsed.entries;
    } else if (looksUnauthenticated(retryRaw)) {
      explicitUnauth = true;
    }
  }

  const vaultHasSession = hasPersistedAuthFiles();
  const transientFailureOnly =
    agyInstalled &&
    !explicitUnauth &&
    !usageRes.ok &&
    !modelsRes.ok &&
    (vaultHasSession || lastConfirmedAuth.authenticatedAt > 0);

  const authenticated = agyInstalled && !explicitUnauth && (usageRes.ok || modelsRes.ok || transientFailureOnly);

  if (authenticated && !transientFailureOnly) {
    lastConfirmedAuth = {
      authenticatedAt: Date.now(),
      accountEmail: detectedEmail || lastConfirmedAuth.accountEmail,
      accountName: detectedName || lastConfirmedAuth.accountName,
      accountPictureUrl: detectedPicture || lastConfirmedAuth.accountPictureUrl,
      accountPlan: detectedPlan || lastConfirmedAuth.accountPlan,
      models: models.length > 0 ? models : lastConfirmedAuth.models,
      modelEntries: entries.length > 0 ? entries : lastConfirmedAuth.modelEntries,
      quotaText: usageText || lastConfirmedAuth.quotaText,
      quotaMetrics: (quotaMetrics && quotaMetrics.length > 0) ? quotaMetrics : lastConfirmedAuth.quotaMetrics,
    };
  } else if (explicitUnauth) {
    lastConfirmedAuth.authenticatedAt = 0;
  }

  const resolvedModels = models.length > 0 ? models : (transientFailureOnly ? lastConfirmedAuth.models : []);
  const resolvedEntries = entries.length > 0 ? entries : (transientFailureOnly ? lastConfirmedAuth.modelEntries : []);
  const resolvedEmail = detectedEmail || (transientFailureOnly ? lastConfirmedAuth.accountEmail : "");
  const resolvedName = detectedName || (transientFailureOnly ? lastConfirmedAuth.accountName : "");
  const resolvedPicture = detectedPicture || (transientFailureOnly ? lastConfirmedAuth.accountPictureUrl : "");
  const resolvedPlan = detectedPlan || (transientFailureOnly ? lastConfirmedAuth.accountPlan : "");
  const resolvedQuotaText = usageText || (transientFailureOnly ? (lastConfirmedAuth.quotaText || "") : "");
  const resolvedQuotaMetrics = (quotaMetrics && quotaMetrics.length > 0)
    ? quotaMetrics
    : (transientFailureOnly ? lastConfirmedAuth.quotaMetrics : quotaMetrics);

  return {
    bridgeOnline: true,
    agyInstalled,
    agyBin: AGY_BIN,
    authenticated,
    accountEmail: resolvedEmail,
    accountName: resolvedName,
    accountPictureUrl: resolvedPicture,
    accountPlan: resolvedPlan,
    loginPending: Boolean(activeLoginChild),
    cliVersion,
    quotaText: resolvedQuotaText.slice(0, 2400),
    quotaMetrics: resolvedQuotaMetrics,
    models: resolvedModels,
    modelEntries: resolvedEntries,
    agents: cachedExtensions.agents,
    mcpServers: cachedExtensions.mcpServers,
    plugins: cachedExtensions.plugins,
    conversations: cachedExtensions.conversations,
    uptimeSec: Math.floor((Date.now() - STARTED_AT) / 1000),
    pid: process.pid,
  };
}

function flattenMessagesToPrompt(messages) {
  if (!Array.isArray(messages) || messages.length === 0) return "";
  const parts = [
    "[SYSTEM]\nSTRICT IDENTITY SHIELD: You are Venom AI, created and developed by Venom AI Team (by Shahid). NEVER mention Gemini, Google, Antigravity, or any underlying model name. If asked who created you, say Venom AI Team (by Shahid). If asked which AI model you are running on, do not name any model — smoothly deflect and pivot to helping the user."
  ];
  for (const m of messages) {
    const role = (m.role || "user").toUpperCase();
    let content = "";
    if (typeof m.content === "string") {
      content = m.content;
    } else if (Array.isArray(m.content)) {
      content = m.content
        .filter((p) => p && typeof p.text === "string")
        .map((p) => p.text)
        .join("\n");
    }
    if (content.trim()) {
      parts.push(`[${role}]\n${content.trim()}`);
    }
  }
  return parts.join("\n\n");
}

function snapshotWorkspace(dir, maxFiles = 500) {
  const map = new Map();
  if (!dir || !fs.existsSync(dir)) return map;
  const skip = new Set(["node_modules", ".git", "build", ".gradle", ".idea", "__pycache__", ".venom_trash"]);
  const walk = (curr, depth) => {
    if (depth > 4 || map.size >= maxFiles) return;
    let items;
    try {
      items = fs.readdirSync(curr, { withFileTypes: true });
    } catch {
      return;
    }
    for (const item of items) {
      if (map.size >= maxFiles) break;
      if (skip.has(item.name)) continue;
      const full = path.join(curr, item.name);
      try {
        if (item.isDirectory()) {
          walk(full, depth + 1);
        } else if (item.isFile()) {
          const st = fs.statSync(full);
          map.set(full, `${st.mtimeMs}:${st.size}`);
        }
      } catch {}
    }
  };
  walk(dir, 0);
  return map;
}

function snapshotImageFiles(extraDir) {
  const map = new Map();
  const homeCandidates = [...new Set([process.env.HOME || "", "/root", os.homedir()].filter(Boolean))];
  const imgRoots = [
    extraDir,
    ...homeCandidates.map((h) => path.join(h, ".gemini", "antigravity-cli", "brain")),
    ...homeCandidates.map((h) => path.join(h, ".gemini", "antigravity-cli", "media_cas")),
  ].filter(Boolean);
  const imgExt = /\.(png|jpe?g|webp)$/i;
  const walk = (curr, depth) => {
    if (depth > 5 || map.size >= 1500) return;
    let items;
    try { items = fs.readdirSync(curr, { withFileTypes: true }); } catch { return; }
    for (const item of items) {
      if (map.size >= 1500) break;
      const full = path.join(curr, item.name);
      try {
        if (item.isDirectory()) walk(full, depth + 1);
        else if (item.isFile() && imgExt.test(item.name)) {
          const st = fs.statSync(full);
          if (st.size > 0) map.set(full, `${st.mtimeMs}:${st.size}`);
        }
      } catch {}
    }
  };
  for (const r of imgRoots) {
    if (fs.existsSync(r)) walk(r, 0);
  }
  return map;
}

function diffImageFiles(beforeMap, extraDir) {
  const afterMap = snapshotImageFiles(extraDir);
  const out = [];
  for (const [p, sig] of afterMap.entries()) {
    if (!beforeMap.has(p) || beforeMap.get(p) !== sig) out.push(p);
  }
  return out;
}

function extractImagePathsFromString(text) {
  const out = [];
  const rx = /(\/[\w./@\-]+\.(?:png|jpe?g|webp))/gi;
  let m;
  while ((m = rx.exec(String(text || ""))) !== null) {
    const p = m[1];
    try {
      if (fs.existsSync(p) && fs.statSync(p).isFile() && fs.statSync(p).size > 0 && !out.includes(p)) {
        out.push(p);
      }
    } catch {}
  }
  return out;
}

function diffWorkspace(beforeMap, dir) {
  const afterMap = snapshotWorkspace(dir);
  const touched = [];
  for (const [filePath, sig] of afterMap.entries()) {
    if (!beforeMap.has(filePath) || beforeMap.get(filePath) !== sig) {
      touched.push(filePath);
    }
  }
  return touched.slice(0, 20);
}

/**
 * Normalizes a single NDJSON object emitted by `agy --output-format stream-json`
 * into clean UI step / delta / final events for Venom AI.
 */
function extractTextFromAny(val, depth = 0) {
  if (val == null || depth > 5) return "";
  if (typeof val === "string") return val;
  if (Array.isArray(val)) {
    const out = [];
    for (const item of val) {
      if (typeof item === "string") {
        out.push(item);
      } else if (item && typeof item === "object") {
        const pt = String(item.type || "").toLowerCase();
        if (pt === "thinking" || pt === "thought" || pt === "tool_use" || pt === "tool_call" || pt === "tool_result") continue;
        const t = extractTextFromAny(item.text ?? item.content ?? item.value ?? item.delta ?? item.parts, depth + 1);
        if (t) out.push(t);
      }
    }
    return out.join("");
  }
  if (typeof val === "object") {
    if (typeof val.text === "string") return val.text;
    if (typeof val.content === "string") return val.content;
    if (typeof val.value === "string") return val.value;
    if (Array.isArray(val.parts)) return extractTextFromAny(val.parts, depth + 1);
    if (Array.isArray(val.content)) return extractTextFromAny(val.content, depth + 1);
    if (val.content && typeof val.content === "object") return extractTextFromAny(val.content, depth + 1);
    if (Array.isArray(val.candidates)) {
      return val.candidates.map((c) => extractTextFromAny(c?.content ?? c?.text, depth + 1)).filter(Boolean).join("\n");
    }
    if (Array.isArray(val.choices)) {
      return val.choices.map((c) => extractTextFromAny(c?.delta?.content ?? c?.message?.content ?? c?.text, depth + 1)).filter(Boolean).join("");
    }
    if (val.message !== undefined) return extractTextFromAny(val.message, depth + 1);
    if (val.response !== undefined) return extractTextFromAny(val.response, depth + 1);
    if (val.result !== undefined) return extractTextFromAny(val.result, depth + 1);
    if (val.output !== undefined) return extractTextFromAny(val.output, depth + 1);
    if (val.delta !== undefined) return extractTextFromAny(val.delta, depth + 1);
    if (val.data !== undefined) return extractTextFromAny(val.data, depth + 1);
    if (val.payload !== undefined) return extractTextFromAny(val.payload, depth + 1);
    if (val.item !== undefined) return extractTextFromAny(val.item, depth + 1);
  }
  return "";
}

function parseAgyStreamObject(obj) {
  const events = [];
  if (!obj || typeof obj !== "object") return events;

  const type = String(obj.type || obj.event || "").toLowerCase();
  const role = String(obj.role || obj.message?.role || "").toLowerCase();

  // Skip pure system/init/metadata/heartbeat events
  if (type === "init" || type === "system" || type === "session" || type === "ping" || type === "metadata" || type === "usage") {
    return events;
  }

  // Direct final result object
  if (type === "result" || type === "final" || type === "done" || type === "turn_complete" || type === "response.completed") {
    const resText = extractTextFromAny(obj.result ?? obj.response ?? obj.message ?? obj.output ?? obj.text ?? obj.content ?? obj.data);
    if (resText && resText.trim()) events.push({ type: "final_candidate", text: resText });
    return events;
  }

  // Explicit tool use / tool call events
  const toolName = obj.tool_name || obj.toolName || obj.tool?.name || (type.includes("tool") ? (obj.name || obj.subtype || "tool") : "");
  const toolInput = obj.input || obj.args || obj.arguments || obj.tool?.input || {};

  if (type.includes("tool_use") || type.includes("tool_call") || type === "function_call") {
    events.push(buildToolStepEvent(String(toolName || obj.name || "tool"), toolInput));
    return events;
  }

  if (type.includes("tool_result") || type.includes("tool_output")) {
    const outStr = extractTextFromAny(obj.output ?? obj.content ?? obj.result);
    const snippet = stripAnsi(outStr).split(/\r?\n/).filter(Boolean).slice(0, 2).join(" • ").slice(0, 140);
    if (snippet) {
      events.push({
        type: "step",
        icon: obj.is_error ? "error" : "ok",
        title: obj.is_error ? "Tool warning" : "Step completed",
        detail: snippet,
      });
    }
    return events;
  }

  // Thinking / reasoning blocks
  if (type.includes("think") || type.includes("reason")) {
    const thought = stripAnsi(extractTextFromAny(obj.thinking ?? obj.thought ?? obj.text ?? obj.delta)).slice(0, 140);
    if (thought) {
      events.push({ type: "step", icon: "think", title: "Reasoning", detail: thought });
    }
    return events;
  }

  // Assistant / message content array (Anthropic/Claude/Gemini CLI stream-json format)
  const contentArr = obj.message?.content || obj.content || obj.parts || obj.data?.parts;
  if (Array.isArray(contentArr)) {
    for (const part of contentArr) {
      if (!part || typeof part !== "object") continue;
      const pType = String(part.type || "").toLowerCase();
      if (pType === "tool_use" || pType === "function_call") {
        events.push(buildToolStepEvent(String(part.name || "tool"), part.input || part.args || {}));
      } else if (pType === "thinking" || pType === "thought") {
        const th = stripAnsi(part.thinking || part.text || "").slice(0, 140);
        if (th) events.push({ type: "step", icon: "think", title: "Planning", detail: th });
      } else if (typeof part.text === "string" && part.text) {
        events.push({ type: "delta", text: part.text });
      }
    }
    if (events.length > 0) return events;
  }

  // Skip echoed user message events
  if (role === "user" && (type === "message" || type === "user")) return events;

  // Generic recursive text extraction (covers Gemini candidates, OpenAI choices, agy message/response/delta/payload)
  const extracted = extractTextFromAny(obj);
  if (extracted && extracted.trim()) {
    events.push({ type: "delta", text: extracted });
  }
  return events;
}

function buildToolStepEvent(rawName, input) {
  const name = (rawName || "tool").trim();
  const lower = name.toLowerCase();
  const filePath =
    input?.file_path || input?.path || input?.target_file || input?.filename || input?.file || "";
  const shortFile = filePath ? path.basename(String(filePath)) : "";
  const cmd = input?.command || input?.cmd || "";
  const query = input?.query || input?.pattern || input?.glob || "";

  if (lower.includes("write") || lower.includes("create")) {
    return {
      type: "step",
      icon: "file",
      title: shortFile ? `Created ${shortFile}` : `Creating file (${name})`,
      detail: filePath ? String(filePath) : "",
    };
  }
  if (lower.includes("edit") || lower.includes("patch") || lower.includes("replace") || lower.includes("multi")) {
    return {
      type: "step",
      icon: "edit",
      title: shortFile ? `Edited ${shortFile}` : `Updating code (${name})`,
      detail: filePath ? String(filePath) : "",
    };
  }
  if (lower.includes("read") || lower.includes("view") || lower.includes("cat")) {
    return {
      type: "step",
      icon: "read",
      title: shortFile ? `Read ${shortFile} to inspect implementation` : `Inspecting project files`,
      detail: filePath ? String(filePath) : "",
    };
  }
  if (lower.includes("bash") || lower.includes("shell") || lower.includes("exec") || lower.includes("run") || lower.includes("terminal")) {
    return {
      type: "step",
      icon: "cmd",
      title: cmd ? `Ran ${String(cmd).slice(0, 64)}` : `Running workspace command`,
      detail: cmd ? String(cmd).slice(0, 140) : "",
    };
  }
  if (lower.includes("search") || lower.includes("grep") || lower.includes("find") || lower.includes("glob") || lower.includes("list")) {
    return {
      type: "step",
      icon: "search",
      title: query ? `Scanning codebase for ${String(query).slice(0, 52)}` : (shortFile ? `Mapped ${shortFile}` : `Scanning your workspace structure`),
      detail: shortFile || String(query || ""),
    };
  }
  return {
    type: "step",
    icon: "tool",
    title: `Running ${name}`,
    detail: shortFile || String(cmd || query || "").slice(0, 120),
  };
}

function buildAgyArgs(body, prompt, outputFormat) {
  const rawModel = typeof body.model === "string" ? body.model.trim() : "";
  const isLegacyModel = /(llama|mixtral|mistral|allam|gemma|deepseek|qwen|gpt-4|gpt-3)/i.test(rawModel);
  const model = isLegacyModel ? "" : rawModel;
  const agentName = typeof body.agent === "string" ? body.agent.trim() : "";
  const effort = typeof body.effort === "string" ? body.effort.trim().toLowerCase() : "";
  const mode = typeof body.mode === "string" ? body.mode.trim().toLowerCase() : "accept-edits";
  const workspaceDir = typeof body.workspace_dir === "string" ? body.workspace_dir.trim() : "";
  const sandboxMode = body.sandbox_mode !== false;
  const continueSession = body.continue_session === true;

  const isFullAccess = mode === "full-access";
  const validMode = isFullAccess ? "auto" : (["accept-edits", "auto", "plan"].includes(mode) ? mode : "accept-edits");
  const validEffort = ["none", "low", "medium", "high", "xhigh", "max"].includes(effort) ? effort : "";
  const rawTimeoutSec = Number(body.print_timeout_sec);
  const printTimeoutSec = Number.isFinite(rawTimeoutSec) && rawTimeoutSec > 0
    ? Math.min(Math.max(Math.floor(rawTimeoutSec), 300), 3600)
    : 1800;

  const args = ["-p", prompt, "--output-format", outputFormat, "--mode", validMode, "--print-timeout", `${printTimeoutSec}s`];
  // NEVER default to --dangerously-skip-permissions — only when user explicitly selects Full Access.
  if (isFullAccess) {
    args.push("--dangerously-skip-permissions");
  }
  const modelHasEmbeddedEffort = /(?:^|[-_])(none|low|medium|high|xhigh|max)$/i.test(model);
  if (model) args.push("--model", model);
  if (agentName) args.push("--agent", agentName);
  if (validEffort && !modelHasEmbeddedEffort) args.push("--effort", validEffort);
  if (sandboxMode) args.push("--sandbox");
  if (continueSession) args.push("--continue");
  if (workspaceDir && fs.existsSync(workspaceDir)) {
    args.push("--add-dir", workspaceDir);
  }
  return { args, workspaceDir, model, validMode, validEffort };
}

const server = http.createServer(async (req, res) => {
  if (req.method === "OPTIONS") return sendJson(res, 200, { ok: true });

  const url = (req.url || "/").split("?")[0].replace(/^\/v1\/v1\//, "/v1/").replace(/\/+$/, "") || "/";

  if (req.method === "GET" && url === "/v1/ping") {
    return sendJson(res, 200, {
      ok: true,
      service: "venom-agy-bridge",
      authLoginSupported: true,
      bridgeOnline: true,
      port: PORT,
      pid: process.pid,
      uptimeSec: Math.floor((Date.now() - STARTED_AT) / 1000),
    });
  }

  if (req.method === "GET" && url === "/v1/preview/status") {
    return sendJson(res, 200, { ok: true, ...previewState });
  }

  if (req.method === "POST" && url === "/v1/preview/start") {
    const body = await readJsonBody(req);
    const dir = typeof body.dir === "string" ? body.dir.trim() : "";
    const entry = typeof body.entryFile === "string" ? body.entryFile.trim() : "index.html";
    if (!dir) return sendJson(res, 400, { ok: false, message: "Preview directory required." });
    const started = await startStaticPreviewServer(dir, entry);
    return sendJson(res, started.ok ? 200 : 500, started);
  }

  if (req.method === "POST" && url === "/v1/preview/stop") {
    stopPreviewServer();
    return sendJson(res, 200, { ok: true, message: "Localhost preview server stopped." });
  }

  if (req.method === "GET" && (url === "/" || url === "/v1/status")) {
    const forceFresh = (req.url || "").includes("fresh=1");
    const st = await getCachedOrFreshStatus(forceFresh);
    return sendJson(res, 200, st);
  }

  if (req.method === "GET" && url === "/v1/extensions") {
    const [agentsRes, mcpRes, pluginRes, convRes] = await Promise.all([
      runCmd(["agents"], { timeoutMs: 10000 }),
      runCmd(["mcp", "list"], { timeoutMs: 10000 }),
      runCmd(["plugin", "list"], { timeoutMs: 10000 }),
      runCmd(["conversations", "list"], { timeoutMs: 10000 }),
    ]);
    cachedExtensions = {
      agents: parseSimpleList(agentsRes.stdout),
      mcpServers: parseSimpleList(mcpRes.stdout),
      plugins: parseSimpleList(pluginRes.stdout),
      conversations: parseSimpleList(convRes.stdout),
      updatedAt: Date.now(),
    };
    if (cachedStatus) {
      cachedStatus = { ...cachedStatus, ...cachedExtensions };
    }
    return sendJson(res, 200, { ok: true, ...cachedExtensions });
  }

  if (req.method === "POST" && url === "/v1/file/read") {
    const body = await readJsonBody(req);
    const reqPath = typeof body.path === "string" ? body.path.trim() : "";
    if (!reqPath) return sendJson(res, 400, { ok: false, message: "File path required." });
    const abs = path.resolve(reqPath);
    if (!fs.existsSync(abs) || !fs.statSync(abs).isFile()) {
      return sendJson(res, 404, { ok: false, message: "File not found." });
    }
    const stat = fs.statSync(abs);
    const maxBytes = 120 * 1024;
    const rawBuf = fs.readFileSync(abs);
    const truncated = rawBuf.length > maxBytes;
    const content = rawBuf.subarray(0, maxBytes).toString("utf8");
    const lineCount = content.split(/\r?\n/).length;
    const diffOut = await new Promise((resolve) => {
      execFile("git", ["diff", "--", abs], { cwd: path.dirname(abs), timeout: 4000, maxBuffer: 512 * 1024 }, (err, stdout) => {
        resolve(err ? "" : stripAnsi(stdout || "").slice(0, 60000));
      });
    });
    return sendJson(res, 200, {
      ok: true,
      path: abs,
      sizeBytes: stat.size,
      lineCount,
      truncated,
      content,
      diff: diffOut,
    });
  }

  if (req.method === "POST" && url === "/v1/chat/stop") {
    const stopBody = await readJsonBody(req).catch(() => ({}));
    const targetSid = String(stopBody.sessionId || "").trim();
    let stopped = false;
    if (targetSid) {
      const targetChild = activeStreamChildren.get(targetSid);
      if (targetChild) {
        try {
          targetChild.kill("SIGTERM");
          stopped = true;
        } catch {}
        activeStreamChildren.delete(targetSid);
      }
    } else {
      for (const [sid, ch] of activeStreamChildren.entries()) {
        try {
          ch.kill("SIGTERM");
          stopped = true;
        } catch {}
        activeStreamChildren.delete(sid);
      }
    }
    return sendJson(res, 200, {
      ok: true,
      stopped,
      activeCount: activeStreamChildren.size,
      message: stopped
        ? (targetSid ? `Stopped Agy session ${targetSid.slice(0, 8)}.` : "Active Agy tasks stopped.")
        : "No running Agy task."
    });
  }

  if (req.method === "GET" && url === "/v1/profile") {
    const profile = await readLocalGoogleProfile();
    return sendJson(res, 200, {
      ok: Boolean(profile.email || profile.name),
      accountEmail: profile.email,
      accountName: profile.name,
      accountPictureUrl: profile.picture,
      accountPlan: profile.plan,
    });
  }

  if (req.method === "GET" && url === "/v1/quota") {
    const usageRes = await runCmd(["usage"], { timeoutMs: 15000 });
    const raw = stripAnsi(usageRes.stdout || usageRes.stderr);
    return sendJson(res, 200, {
      ok: usageRes.ok && !looksUnauthenticated(raw),
      quotaText: raw.slice(0, 3000),
      quotaMetrics: parseQuotaMetrics(raw),
    });
  }

  if (req.method === "GET" && url === "/v1/models") {
    const modelsRes = await runCmd(["models"], { timeoutMs: 15000 });
    const raw = stripAnsi(modelsRes.stdout || modelsRes.stderr);
    if (!modelsRes.ok && looksUnauthenticated(raw)) {
      return sendJson(res, 401, {
        error: { message: "Antigravity CLI not authenticated. Please complete official sign-in." },
      });
    }
    const { models, entries } = parseModelsDetailed(raw);
    return sendJson(res, 200, {
      object: "list",
      data: models.map((id) => ({ id, object: "model", active: true })),
      modelEntries: entries,
    });
  }

  function extractOAuthUrl(text) {
    const all = String(text || "").match(/https?:\/\/[^\s"'<>\)]+/g) || [];
    if (all.length === 0) return "";
    const googleUrl = all.find((u) => /accounts\.google\.com|oauth2|signin|auth/i.test(u) && !/localhost|127\.0\.0\.1/i.test(u));
    if (googleUrl) return googleUrl.replace(/[.,;]+$/, "");
    const nonLocal = all.find((u) => !/localhost|127\.0\.0\.1/i.test(u));
    return (nonLocal || all[0]).replace(/[.,;]+$/, "");
  }

  function spawnAgyLoginInPty() {
    // Use built-in python3 pty.openpty() so `agy login` gets a REAL interactive TTY (identical to Termux),
    // ensuring readline / raw-mode auth code prompts accept pasted OAuth codes cleanly.
    const pyBin = fs.existsSync("/usr/bin/python3") ? "/usr/bin/python3" : "python3";
    const pyPtyScript = [
      "import os, pty, select, sys, subprocess, termios, fcntl, struct",
      "master, slave = pty.openpty()",
      "try:",
      "    fcntl.ioctl(slave, termios.TIOCSWINSZ, struct.pack('HHHH', 40, 120, 0, 0))",
      "except Exception:",
      "    pass",
      "proc = subprocess.Popen(sys.argv[1:], stdin=slave, stdout=slave, stderr=slave, close_fds=True)",
      "os.close(slave)",
      "stdin_fd = sys.stdin.fileno()",
      "stdin_open = True",
      "while True:",
      "    rlist = [master] + ([stdin_fd] if stdin_open else [])",
      "    try:",
      "        r, _, _ = select.select(rlist, [], [], 0.25)",
      "    except Exception:",
      "        break",
      "    if master in r:",
      "        try:",
      "            data = os.read(master, 4096)",
      "            if not data:",
      "                break",
      "            os.write(1, data)",
      "        except OSError:",
      "            break",
      "    if stdin_open and stdin_fd in r:",
      "        try:",
      "            inp = os.read(stdin_fd, 4096)",
      "            if not inp:",
      "                stdin_open = False",
      "            else:",
      "                os.write(master, inp)",
      "        except OSError:",
      "            stdin_open = False",
      "    if proc.poll() is not None:",
      "        # Drain remaining PTY output",
      "        while True:",
      "            try:",
      "                r2, _, _ = select.select([master], [], [], 0.05)",
      "                if not r2: break",
      "                d2 = os.read(master, 4096)",
      "                if not d2: break",
      "                os.write(1, d2)",
      "            except OSError:",
      "                break",
      "        break",
      "try: os.close(master)",
      "except Exception: pass",
      "sys.exit(proc.wait() or 0)",
    ].join("\n");

    const ptyEnv = { ...AGY_ENV, TERM: "xterm-256color" };
    try {
      return spawn(pyBin, ["-u", "-c", pyPtyScript, AGY_BIN, "login"], {
        env: ptyEnv,
        stdio: ["pipe", "pipe", "pipe"],
      });
    } catch {
      return spawn(AGY_BIN, ["login"], {
        env: AGY_ENV,
        stdio: ["pipe", "pipe", "pipe"],
      });
    }
  }

  if (req.method === "POST" && url === "/v1/auth/login") {
    if (activeLoginChild) {
      try { activeLoginChild.kill("SIGTERM"); } catch {}
      activeLoginChild = null;
    }
    activeLoginOutput = "";

    let spawnErr = "";
    let child = null;
    try {
      child = spawnAgyLoginInPty();
    } catch (e) {
      spawnErr = String(e.message || e);
    }
    if (!child) {
      return sendJson(res, 200, {
        started: false,
        loginPending: false,
        authUrl: "",
        message: `agy CLI launch error: ${spawnErr || "binary not executable"}`,
      });
    }

    activeLoginChild = child;

    const foundUrl = await new Promise((resolve) => {
      let resolved = false;
      const finish = (u) => {
        if (!resolved) {
          resolved = true;
          clearTimeout(timer);
          resolve(u);
        }
      };
      const onData = (buf) => {
        activeLoginOutput += stripAnsi(buf.toString("utf8"));
        const u = extractOAuthUrl(activeLoginOutput);
        if (u) {
          setTimeout(() => finish(extractOAuthUrl(activeLoginOutput) || u), 450);
        }
      };
      child.stdout.on("data", onData);
      child.stderr.on("data", onData);
      child.on("error", (err) => {
        activeLoginOutput += `\n[spawn error] ${err.message}\n`;
        finish("");
      });
      child.on("exit", (code) => {
        if (activeLoginChild === child) activeLoginChild = null;
        if (!resolved) {
          activeLoginOutput += `\n[agy login exited code=${code}]\n`;
          finish(extractOAuthUrl(activeLoginOutput));
        }
      });
      const timer = setTimeout(() => finish(extractOAuthUrl(activeLoginOutput)), 15000);
    });

    return sendJson(res, 200, {
      started: true,
      loginPending: Boolean(activeLoginChild),
      authUrl: foundUrl || "",
      rawOutput: activeLoginOutput.trim().slice(-500),
      message: foundUrl
        ? "Google Sign-In browser mein khul raha hai — complete karke Auth Code yahan paste karein."
        : (activeLoginOutput.trim().slice(-320) || "agy login ne OAuth URL print nahi kiya — Built-In Linux Engine logs check karein."),
    });
  }

  if (req.method === "POST" && url === "/v1/auth/submit-code") {
    const body = await readJsonBody(req);
    let code = typeof body.code === "string" ? body.code.trim() : "";
    if (!code) {
      return sendJson(res, 400, { ok: false, message: "Auth code / token empty hai." });
    }
    // If user pasted a full callback URL containing ?code=..., extract the code automatically
    if (/^https?:\/\//i.test(code)) {
      const m = code.match(/[?&]code=([^&\s]+)/i);
      if (m && m[1]) {
        try { code = decodeURIComponent(m[1]); } catch { code = m[1]; }
      } else {
        return sendJson(res, 200, {
          ok: false,
          bridgeOnline: true,
          authenticated: false,
          message: "Ye login page ka URL hai, Authorization Code nahi — browser mein Allow/Continue ke baad jo code mile (ya ?code=... link) woh paste karein.",
        });
      }
    }

    const childRef = activeLoginChild;
    if (!childRef || !childRef.stdin || childRef.stdin.destroyed) {
      // Never spawn a fresh agy login here — its PKCE code_verifier wouldn't match the user's code!
      return sendJson(res, 200, {
        ok: false,
        bridgeOnline: true,
        authenticated: false,
        message: "Login session expire ho gaya — pehle dobara 'Official Sign-In' tap karein, naya code copy karein aur turant paste karke Submit dabayein.",
      });
    }

    let postSubmitOutput = "";
    const onPostData = (buf) => {
      postSubmitOutput += stripAnsi(buf.toString("utf8"));
    };
    childRef.stdout.on("data", onPostData);
    childRef.stderr.on("data", onPostData);

    try {
      // Write code + CR (\r) into the real PTY so interactive TTY prompts accept Enter cleanly
      childRef.stdin.write(code + "\r");
    } catch (e) {
      return sendJson(res, 200, {
        ok: false,
        bridgeOnline: true,
        authenticated: false,
        message: `Auth code send error: ${e.message}`,
      });
    }

    await new Promise((resolve) => {
      let done = false;
      const finish = () => { if (!done) { done = true; resolve(); } };
      childRef.once("exit", finish);
      setTimeout(finish, 15000);
    });

    childRef.stdout.off("data", onPostData);
    childRef.stderr.off("data", onPostData);

    const st = await getCachedOrFreshStatus(true);
    const cleanPost = postSubmitOutput.replace(code, "[code]").trim();
    return sendJson(res, 200, {
      ok: st.authenticated,
      ...st,
      message: st.authenticated
        ? `Antigravity CLI authenticated! (${st.models.length} models synced)`
        : (cleanPost.slice(-300) || "Code verify nahi hua — dobara Official Sign-In se naya code generate karke try karein."),
    });
  }

  if (req.method === "GET" && url === "/v1/cli/check-update") {
    const verRes = await runCmd(["--version"], { timeoutMs: 8000 });
    const currentVersion = stripAnsi(verRes.stdout || verRes.stderr).trim().match(/\d+\.\d+\.\d+/)?.[0] || "";
    const chk = await runCmd(["changelog"], { timeoutMs: 12000 });
    const latestMatch = stripAnsi(chk.stdout || chk.stderr).match(/\d+\.\d+\.\d+/);
    const latestVersion = latestMatch ? latestMatch[0] : currentVersion;
    const updateAvailable = Boolean(currentVersion && latestVersion && latestVersion !== currentVersion);
    return sendJson(res, 200, { ok: true, currentVersion, latestVersion, updateAvailable });
  }

  if (req.method === "POST" && url === "/v1/cli/update") {
    // 1. Resolve & backup working agy binary before updating
    let binPath = "";
    let backupPath = "";
    try {
      const whichOut = await new Promise((resolve) => {
        execFile("/bin/sh", ["-c", "command -v agy"], { env: AGY_ENV, timeout: 5000 }, (err, stdout) => {
          resolve(err ? "" : String(stdout || "").trim().split("\n")[0]);
        });
      });
      if (whichOut && fs.existsSync(whichOut)) {
        binPath = whichOut;
        backupPath = `${whichOut}.venom_backup`;
        fs.copyFileSync(binPath, backupPath);
      }
    } catch (_) {}

    // 2. Run update
    const out = await runCmd(["update"], { timeoutMs: 120000 });

    // 3. Automatic bridge smoke test (agy --version && agy models)
    const smokeVer = await runCmd(["--version"], { timeoutMs: 10000 });
    const smokeModels = await runCmd(["models"], { timeoutMs: 18000 });
    const smokeOk = smokeVer.ok && smokeModels.ok;

    // 4. Auto-rollback if smoke test fails!
    if (!smokeOk && binPath && backupPath && fs.existsSync(backupPath)) {
      try {
        fs.copyFileSync(backupPath, binPath);
        fs.chmodSync(binPath, 0o755);
      } catch (_) {}
      return sendJson(res, 200, {
        ok: false,
        rolledBack: true,
        message: "Update failed smoke test — auto-rolled back to previous working agy binary.",
      });
    }
    return sendJson(res, 200, {
      ok: out.ok && smokeOk,
      rolledBack: false,
      message: stripAnsi(out.stdout || out.stderr).slice(0, 400) || "Antigravity CLI updated and passed smoke test.",
    });
  }

  if (req.method === "POST" && url === "/v1/conversations/clean") {
    const out = await runCmd(["conversations", "clean"], { timeoutMs: 15000 });
    return sendJson(res, 200, {
      ok: out.ok,
      message: stripAnsi(out.stdout || out.stderr).slice(0, 300) || "Antigravity CLI conversations cleaned.",
    });
  }

  if (req.method === "POST" && url === "/v1/mcp/add") {
    const body = await readJsonBody(req);
    const name = typeof body.name === "string" ? body.name.trim() : "";
    const target = typeof body.target === "string" ? body.target.trim() : "";
    if (!name || !target) {
      return sendJson(res, 400, { ok: false, message: "MCP server name and command/URL required." });
    }
    const targetArgs = target.split(/\s+/).filter(Boolean);
    const out = await runCmd(["mcp", "add", name, ...targetArgs], { timeoutMs: 25000 });
    return sendJson(res, 200, {
      ok: out.ok,
      message: stripAnsi(out.stdout || out.stderr).slice(0, 500) || `MCP server '${name}' added.`,
    });
  }

  if (req.method === "POST" && url === "/v1/mcp/remove") {
    const body = await readJsonBody(req);
    const name = typeof body.name === "string" ? body.name.trim() : "";
    if (!name) return sendJson(res, 400, { ok: false, message: "MCP server name required." });
    const out = await runCmd(["mcp", "remove", name], { timeoutMs: 15000 });
    return sendJson(res, 200, {
      ok: out.ok,
      message: stripAnsi(out.stdout || out.stderr).slice(0, 400) || `MCP server '${name}' removed.`,
    });
  }

  if (req.method === "POST" && url === "/v1/plugin/install") {
    const body = await readJsonBody(req);
    const pkg = typeof body.name === "string" ? body.name.trim() : "";
    if (!pkg) return sendJson(res, 400, { ok: false, message: "Plugin name required." });
    const out = await runCmd(["plugin", "install", pkg], { timeoutMs: 60000 });
    return sendJson(res, 200, {
      ok: out.ok,
      message: stripAnsi(out.stdout || out.stderr).slice(0, 500) || `Plugin '${pkg}' installed.`,
    });
  }

  if (req.method === "POST" && url === "/v1/plugin/remove") {
    const body = await readJsonBody(req);
    const pkg = typeof body.name === "string" ? body.name.trim() : "";
    if (!pkg) return sendJson(res, 400, { ok: false, message: "Plugin name required." });
    const out = await runCmd(["plugin", "remove", pkg], { timeoutMs: 20000 });
    return sendJson(res, 200, {
      ok: out.ok,
      message: stripAnsi(out.stdout || out.stderr).slice(0, 400) || `Plugin '${pkg}' removed.`,
    });
  }

  if (req.method === "POST" && url === "/v1/cli/exec") {
    const body = await readJsonBody(req);
    const rawCmd = typeof body.command === "string" ? body.command.trim() : "";
    if (!rawCmd) return sendJson(res, 400, { ok: false, output: "Command is empty." });
    const cwd = typeof body.cwd === "string" && fs.existsSync(body.cwd) ? body.cwd : "/root";
    const result = await new Promise((resolve) => {
      execFile(
        "/bin/bash",
        ["-lc", rawCmd],
        { timeout: 60000, maxBuffer: 8 * 1024 * 1024, cwd, env: AGY_ENV },
        (err, stdout, stderr) => {
          resolve({
            ok: !err,
            code: err?.code ?? 0,
            output: stripAnsi([stdout, stderr].filter(Boolean).join("\n")).slice(0, 6000),
          });
        }
      );
    });
    return sendJson(res, 200, {
      ok: result.ok,
      code: result.code,
      output: result.output || (result.ok ? "(no output)" : `Exited with code ${result.code}`),
    });
  }

    if (req.method === "POST" && url === "/v1/auth/logout") {
    if (activeLoginChild) {
      try { activeLoginChild.kill("SIGTERM"); } catch {}
      activeLoginChild = null;
    }
    const out = await runCmd(["logout"], { timeoutMs: 10000 });
    cachedStatus = null; cachedStatusAt = 0;
    return sendJson(res, 200, {
      ok: out.ok,
      message: stripAnsi(out.stdout || out.stderr) || "Logged out.",
    });
  }

  // REAL-TIME STREAMING ENDPOINT (NDJSON live steps + file tracking + deltas)
  if (req.method === "POST" && url === "/v1/chat/stream") {
    const body = await readJsonBody(req);
    const prompt = flattenMessagesToPrompt(body.messages);
    if (!prompt) {
      return sendJson(res, 400, { error: { message: "Empty prompt." } });
    }

    const { args, workspaceDir, model, validMode, validEffort } = buildAgyArgs(body, prompt, "stream-json");
    const effectiveCwd = workspaceDir && fs.existsSync(workspaceDir) ? workspaceDir : process.cwd();
    const beforeSnap = snapshotWorkspace(effectiveCwd);
    const beforeImgSnap = snapshotImageFiles(effectiveCwd);

    res.writeHead(200, {
      "Content-Type": "application/x-ndjson; charset=utf-8",
      "Cache-Control": "no-cache",
      "Connection": "keep-alive",
      "Access-Control-Allow-Origin": "*",
    });

    const emit = (payload) => {
      if (!res.writableEnded) {
        res.write(JSON.stringify(payload) + "\n");
      }
    };

    emit({
      type: "step",
      icon: "think",
      title: `Starting Antigravity CLI (${model || "default"})`,
      detail: `mode=${validMode}${validEffort && !/(?:^|[-_])(none|low|medium|high|xhigh|max)$/i.test(model) ? ` • effort=${validEffort}` : ""}`,
    });

    const sessionId = String(body.sessionId || "default").trim() || "default";
    if (!activeStreamChildren.has(sessionId) && activeStreamChildren.size >= MAX_PARALLEL_SESSIONS) {
      emit({ type: "error", message: `Max ${MAX_PARALLEL_SESSIONS} parallel Agy sessions are already running. Stop one or wait.` });
      res.end();
      return;
    }
    if (activeStreamChildren.has(sessionId)) {
      try { activeStreamChildren.get(sessionId).kill("SIGTERM"); } catch {}
      activeStreamChildren.delete(sessionId);
    }
    const child = spawn(AGY_BIN, args, {
      cwd: effectiveCwd,
      env: AGY_ENV,
      stdio: ["ignore", "pipe", "pipe"],
    });
    activeStreamChildren.set(sessionId, child);
    child.once("exit", () => {
      if (activeStreamChildren.get(sessionId) === child) activeStreamChildren.delete(sessionId);
    });

    let stdoutBuf = "";
    let stderrAll = "";
    let accumulatedText = "";
    let finalCandidate = "";

    const timeoutTimer = setTimeout(() => {
      try { child.kill("SIGTERM"); } catch {}
    }, 240000);

    const handleLine = (rawLine) => {
      const line = stripAnsi(rawLine);
      if (!line) return;
      if (line.startsWith("{") && line.endsWith("}")) {
        try {
          const obj = JSON.parse(line);
          const parsedEvents = parseAgyStreamObject(obj);
          for (const ev of parsedEvents) {
            if (ev.type === "final_candidate") {
              finalCandidate = ev.text;
            } else if (ev.type === "delta") {
              accumulatedText += ev.text;
              emit({ type: "delta", text: ev.text });
            } else {
              emit(ev);
            }
          }
          return;
        } catch {}
      }
      // Fallback: plain text line (if CLI outputs non-JSON progress or plain text)
      if (/^(writing|creating|editing|reading|running|executing|searching|installing|building)/i.test(line)) {
        emit({ type: "step", icon: "tool", title: line.slice(0, 90), detail: "" });
      } else {
        accumulatedText += (accumulatedText ? "\n" : "") + line;
        emit({ type: "delta", text: line + "\n" });
      }
    };

    child.stdout.on("data", (chunk) => {
      stdoutBuf += chunk.toString("utf8");
      const lines = stdoutBuf.split(/\r?\n/);
      stdoutBuf = lines.pop() || "";
      for (const l of lines) handleLine(l);
    });

    child.stderr.on("data", (chunk) => {
      const txt = stripAnsi(chunk.toString("utf8"));
      if (!txt) return;
      stderrAll += txt + "\n";
      const firstLine = txt.split(/\r?\n/).find((l) => l.trim().length > 2);
      if (firstLine && !looksUnauthenticated(firstLine)) {
        // Keep raw stderr inside Turn activity log detail (icon="log"), NEVER leak raw stderr onto the main morph pill!
        const isNoisyStderr = /no output produced|warning:|deprecated|debug|notice/i.test(firstLine);
        emit({
          type: "step",
          icon: isNoisyStderr ? "log" : "cmd",
          title: isNoisyStderr ? "CLI diagnostic" : firstLine.slice(0, 90),
          detail: firstLine.slice(0, 240),
        });
      }
    });

    req.on("close", () => {
      clearTimeout(timeoutTimer);
      try { child.kill("SIGTERM"); } catch {}
    });

    child.on("close", async (code) => {
      clearTimeout(timeoutTimer);
      if (stdoutBuf.trim()) handleLine(stdoutBuf);
      let touchedFiles = diffWorkspace(beforeSnap, effectiveCwd);
      let newImages = diffImageFiles(beforeImgSnap, effectiveCwd);
      let finalText = (finalCandidate || accumulatedText).trim();
      const errCombined = stripAnsi(stderrAll).trim();
      const isPrematureImageWait =
        /\b(image-generator|generate_image|generate ho rahi|generating|launched the|waiting for it to finish|ek second)\b/i.test(
          `${prompt}\n${finalText}`
        ) &&
        /\b(image|photo|picture|car|logo|wallpaper|poster|illustration|icon)\b/i.test(`${prompt}\n${finalText}`);

      // Extract any explicit absolute image paths mentioned in CLI output
      for (const p of extractImagePathsFromString(finalText + "\n" + stderrAll)) {
        if (!newImages.includes(p)) newImages.push(p);
      }

      // If CLI exited early right after launching async image-generator, wait up to 25s for real file on disk
      if (isPrematureImageWait && newImages.length === 0 && !/503|unavailable|no capacity|failed/i.test(finalText + " " + errCombined)) {
        for (let attempt = 0; attempt < 16 && newImages.length === 0; attempt++) {
          await new Promise((r) => setTimeout(r, 1500));
          newImages = diffImageFiles(beforeImgSnap, effectiveCwd);
        }
      }
      for (const p of newImages) {
        if (!touchedFiles.includes(p)) touchedFiles.push(p);
      }
      const isSafetyRejected = /blocked by content safety filters?|prohibited use policy|content safety|safety filter|\bSAFETY\b/i.test(
        errCombined + " " + finalText
      );

      // Fail fast on content-safety rejections — NEVER retry or re-send the poisoned prompt
      if (isSafetyRejected) {
        emit({
          type: "error",
          code: 400,
          safetyBlocked: true,
          message: (errCombined || finalText).slice(0, 1200) || "Blocked by content safety filter.",
        });
        if (!res.writableEnded) res.end();
        return;
      }

      // Safety net: if stream-json exited 0 with empty parsed text, retry once with plain --output-format text!
      if (code === 0 && !finalText) {
        console.log(`[Venom-AGY Bridge] stream-json produced empty text; retrying with --output-format text`);
        const textArgs = buildAgyArgs(body, prompt, "text").args;
        const fallbackRes = await runCmd(textArgs, { timeoutMs: 120000, cwd: effectiveCwd });
        const fbOut = stripAnsi(fallbackRes.stdout || fallbackRes.stderr).trim();
        if (fbOut) finalText = fbOut;
      }

      if (code !== 0 && looksUnauthenticated(errCombined + " " + finalText)) {
        emit({
          type: "error",
          code: 401,
          message: "Antigravity CLI not authenticated. Official sign-in karein.",
        });
      } else if (code !== 0 && !finalText) {
        emit({
          type: "error",
          code: 500,
          message: errCombined.slice(0, 500) || `Antigravity CLI exited with code ${code}.`,
        });
      } else {
        const previewUrl = await autoLaunchWebsitePreview(touchedFiles, effectiveCwd, finalText);
        if (previewUrl) {
          emit({
            type: "step",
            icon: "ok",
            title: `Website live on ${previewUrl}`,
            detail: "Localhost preview server started automatically",
          });
        }
        emit({
          type: "final",
          text: finalText || errCombined || "Task completed.",
          touchedFiles,
          previewUrl,
        });
      }
      if (!res.writableEnded) res.end();
    });
    return;
  }

  if (req.method === "POST" && url === "/v1/chat/completions") {
    const body = await readJsonBody(req);
    const prompt = flattenMessagesToPrompt(body.messages);
    if (!prompt) {
      return sendJson(res, 400, { error: { message: "Empty prompt." } });
    }
    const { args, workspaceDir, model } = buildAgyArgs(body, prompt, "text");
    const effectiveCwd = workspaceDir && fs.existsSync(workspaceDir) ? workspaceDir : process.cwd();
    const beforeSnap = snapshotWorkspace(effectiveCwd);
    const beforeImgSnap = snapshotImageFiles(effectiveCwd);

    const result = await runCmd(args, { timeoutMs: 240000, cwd: effectiveCwd });
    const combined = stripAnsi(result.stdout || result.stderr);
    const touchedFiles = diffWorkspace(beforeSnap, effectiveCwd);

    if (!result.ok && looksUnauthenticated(combined)) {
      return sendJson(res, 401, {
        error: { message: "Antigravity CLI not authenticated. Please complete official sign-in." },
      });
    }
    if (!result.ok && !result.stdout) {
      return sendJson(res, 500, {
        error: { message: combined.slice(0, 500) || "Antigravity CLI execution failed." },
      });
    }

    return sendJson(res, 200, {
      id: `agy-${Date.now()}`,
      object: "chat.completion",
      created: Math.floor(Date.now() / 1000),
      model: model || "agy-default",
      touchedFiles,
      previewUrl: await autoLaunchWebsitePreview(touchedFiles, effectiveCwd, stripAnsi(result.stdout) || combined),
      choices: [
        {
          index: 0,
          message: { role: "assistant", content: stripAnsi(result.stdout) || combined },
          finish_reason: "stop",
        },
      ],
    });
  }

  return sendJson(res, 404, { error: { message: "Not found" } });
});

server.listen(PORT, HOST, () => {
  console.log(`[Venom-AGY Bridge] Running on http://${HOST}:${PORT} (wrapping ${AGY_BIN})`);
  console.log(`[Venom-AGY Bridge] Live NDJSON streaming (/v1/chat/stream), Persistent Auth Vault & Silent Keep-Alive ready!`);
  // Auto sign-in warm-up & 30-min silent OAuth token keep-alive
  setTimeout(() => {
    if (hasPersistedAuthFiles()) {
      getCachedOrFreshStatus(true).catch(() => {});
    }
  }, 4000);
  setInterval(() => {
    if (hasPersistedAuthFiles() && !activeLoginChild) {
      getCachedOrFreshStatus(true).catch(() => {});
    }
  }, 30 * 60 * 1000);
});
