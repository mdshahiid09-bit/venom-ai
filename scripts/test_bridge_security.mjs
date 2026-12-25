import test from "node:test";
import assert from "node:assert/strict";
import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { spawn } from "node:child_process";

const BRIDGE_PATH = path.resolve("scripts/venom_agy_bridge.mjs");

async function waitForPing(base, timeoutMs = 6000) {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    try {
      const r = await fetch(`${base}/v1/ping`);
      if (r.ok) return r;
    } catch {}
    await new Promise((r) => setTimeout(r, 80));
  }
  throw new Error(`Bridge at ${base} failed to respond to /v1/ping`);
}

function startBridge({ port, previewPort, token, allowedRoots, home }) {
  const env = {
    ...process.env,
    HOME: home,
    VENOM_AGY_PORT: String(port),
    VENOM_PREVIEW_PORT: String(previewPort),
    VENOM_ALLOWED_ROOTS: allowedRoots,
  };
  if (token !== undefined) {
    env.VENOM_BRIDGE_TOKEN = token;
  } else {
    delete env.VENOM_BRIDGE_TOKEN;
  }
  return spawn(process.execPath, [BRIDGE_PATH], {
    env,
    stdio: ["ignore", "pipe", "pipe"],
  });
}

test("AUD-001: bearer auth, no wildcard CORS, allowed roots, secret masking, and symlink protection", async () => {
  const tmpRoot = fs.mkdtempSync(path.join(os.tmpdir(), "venom-sec-test-"));
  const homeDir = path.join(tmpRoot, "home");
  const allowedDir = path.join(tmpRoot, "allowed");
  const siblingEvilDir = path.join(tmpRoot, "allowed_evil");
  const hiddenGeminiDir = path.join(allowedDir, ".gemini");
  fs.mkdirSync(homeDir, { recursive: true });
  fs.mkdirSync(allowedDir, { recursive: true });
  fs.mkdirSync(siblingEvilDir, { recursive: true });
  fs.mkdirSync(hiddenGeminiDir, { recursive: true });

  const secretKey = "AIzaSyDummyTestKey1234567890abcdefghij";
  const okFile = path.join(allowedDir, "app.env");
  fs.writeFileSync(okFile, `GEMINI_API_KEY=${secretKey}\nHELLO=world\n`, "utf8");
  fs.writeFileSync(path.join(allowedDir, "index.html"), "<h1>Safe Preview</h1>", "utf8");
  const siblingFile = path.join(siblingEvilDir, "secret.txt");
  fs.writeFileSync(siblingFile, "SIBLING_SECRET", "utf8");
  const outsideFile = path.join(tmpRoot, "outside.txt");
  fs.writeFileSync(outsideFile, "OUTSIDE_SECRET", "utf8");
  const hiddenCredFile = path.join(hiddenGeminiDir, "oauth_creds.json");
  fs.writeFileSync(hiddenCredFile, '{"token":"secret"}', "utf8");
  const symlinkEscape = path.join(allowedDir, "escape.txt");
  fs.symlinkSync(outsideFile, symlinkEscape);

  const port = 19141;
  const previewPort = 19142;
  const base = `http://127.0.0.1:${port}`;
  const token = crypto.randomBytes(32).toString("hex");
  const authHeader = { Authorization: `Bearer ${token}` };

  const child = startBridge({ port, previewPort, token, allowedRoots: allowedDir, home: homeDir });
  try {
    // 1. /v1/ping works unauthenticated and has no wildcard CORS
    const pingRes = await waitForPing(base);
    assert.equal(pingRes.status, 200);
    assert.equal(pingRes.headers.get("access-control-allow-origin"), null);

    // 2. OPTIONS preflight rejected without wildcard CORS
    const optRes = await fetch(`${base}/v1/file/read`, { method: "OPTIONS" });
    assert.equal(optRes.status, 405);
    assert.equal(optRes.headers.get("access-control-allow-origin"), null);

    // 3. Unauthenticated and wrong-token calls fail with 401 on protected routes
    const protectedChecks = [
      ["GET", "/v1/status", undefined],
      ["GET", "/v1/preview/status", undefined],
      ["GET", "/v1/permissions/state", undefined],
      ["POST", "/v1/file/read", { path: okFile }],
      ["POST", "/v1/permissions/mode", { mode: "full_access" }],
      ["POST", "/v1/preview/start", { dir: allowedDir }],
      ["POST", "/v1/approvals/wait", { sessionId: "s1", toolCall: { name: "run_command", args: {} } }],
      ["POST", "/v1/chat/stream", { messages: [{ role: "user", content: "hi" }] }],
    ];
    for (const [method, route, body] of protectedChecks) {
      const noAuth = await fetch(`${base}${route}`, {
        method,
        headers: body ? { "Content-Type": "application/json" } : {},
        body: body ? JSON.stringify(body) : undefined,
      });
      assert.equal(noAuth.status, 401, `${method} ${route} must reject missing token`);
      assert.equal(noAuth.headers.get("access-control-allow-origin"), null);

      const badAuth = await fetch(`${base}${route}`, {
        method,
        headers: {
          ...(body ? { "Content-Type": "application/json" } : {}),
          Authorization: "Bearer wrong-token",
        },
        body: body ? JSON.stringify(body) : undefined,
      });
      assert.equal(badAuth.status, 401, `${method} ${route} must reject bad token`);
    }

    // 4. /v1/file/read rejects outside, sibling-prefix, hidden .gemini, and symlink escape paths
    for (const blockedPath of [outsideFile, siblingFile, hiddenCredFile, symlinkEscape, "/root/.gemini/oauth_creds.json"]) {
      const r = await fetch(`${base}/v1/file/read`, {
        method: "POST",
        headers: { "Content-Type": "application/json", ...authHeader },
        body: JSON.stringify({ path: blockedPath }),
      });
      assert.equal(r.status, 403, `Expected 403 for ${blockedPath}, got ${r.status}`);
    }

    // 5. /v1/file/read allows file inside allowed root and redacts secrets
    const okRead = await fetch(`${base}/v1/file/read`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...authHeader },
      body: JSON.stringify({ path: okFile }),
    });
    assert.equal(okRead.status, 200);
    const okPayload = await okRead.json();
    assert.equal(okPayload.ok, true);
    assert.equal(okPayload.content.includes(secretKey), false, "Secret must be masked in /v1/file/read");
    assert.equal(okPayload.content.includes("HELLO=world"), true);

    // 6. /v1/preview/start rejects outside & sibling dirs, allows allowedDir without wildcard CORS
    for (const blockedDir of [tmpRoot, siblingEvilDir, hiddenGeminiDir]) {
      const r = await fetch(`${base}/v1/preview/start`, {
        method: "POST",
        headers: { "Content-Type": "application/json", ...authHeader },
        body: JSON.stringify({ dir: blockedDir }),
      });
      assert.equal(r.status, 403, `Expected 403 preview dir for ${blockedDir}, got ${r.status}`);
    }
    const prevOk = await fetch(`${base}/v1/preview/start`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...authHeader },
      body: JSON.stringify({ dir: allowedDir, entryFile: "index.html" }),
    });
    assert.equal(prevOk.status, 200);
    const prevAsset = await fetch(`http://127.0.0.1:${previewPort}/index.html`);
    assert.equal(prevAsset.status, 200);
    assert.equal(prevAsset.headers.get("access-control-allow-origin"), null);

    // 7. Authenticated /v1/permissions/mode succeeds
    const modeRes = await fetch(`${base}/v1/permissions/mode`, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...authHeader },
      body: JSON.stringify({ mode: "ask" }),
    });
    assert.equal(modeRes.status, 200);
  } finally {
    child.kill("SIGTERM");
    fs.rmSync(tmpRoot, { recursive: true, force: true });
  }
});

test("AUD-001: standalone bridge without VENOM_BRIDGE_TOKEN fails closed", async () => {
  const tmpRoot = fs.mkdtempSync(path.join(os.tmpdir(), "venom-sec-standalone-"));
  const port = 19143;
  const previewPort = 19144;
  const base = `http://127.0.0.1:${port}`;
  const child = startBridge({ port, previewPort, token: undefined, allowedRoots: tmpRoot, home: tmpRoot });
  try {
    const pingRes = await waitForPing(base);
    assert.equal(pingRes.status, 200);
    const r = await fetch(`${base}/v1/permissions/mode`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ mode: "full_access" }),
    });
    assert.equal(r.status, 401);
  } finally {
    child.kill("SIGTERM");
    fs.rmSync(tmpRoot, { recursive: true, force: true });
  }
});
