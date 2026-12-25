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

function readNdjsonStream(res, onEvent) {
  return (async () => {
    const reader = res.body.getReader();
    const decoder = new TextDecoder();
    let buf = "";
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buf += decoder.decode(value, { stream: true });
      let idx;
      while ((idx = buf.indexOf("\n")) >= 0) {
        const line = buf.slice(0, idx).trim();
        buf = buf.slice(idx + 1);
        if (line) {
          try { onEvent(JSON.parse(line)); } catch {}
        }
      }
    }
  })();
}

test("AUD-003: parallel ask sessions ref-count hook, escape POSIX chars, route VENOM_SESSION_ID, and guard fallback retry", async () => {
  const tmpRoot = fs.mkdtempSync(path.join(os.tmpdir(), "venom-p2-hooks-"));
  const homeDir = path.join(tmpRoot, "home");
  const wsDir = path.join(tmpRoot, "ws 'a' $(echo BAD) `id`");
  fs.mkdirSync(homeDir, { recursive: true });
  fs.mkdirSync(wsDir, { recursive: true });

  const logFile = path.join(tmpRoot, "agy-invocations.jsonl");
  const stubAgy = path.join(tmpRoot, "stub-agy.mjs");
  fs.writeFileSync(
    stubAgy,
    `#!/usr/bin/env node
import fs from "node:fs";
const args = process.argv.slice(2);
const fmtIdx = args.indexOf("--output-format");
const fmt = fmtIdx >= 0 ? args[fmtIdx + 1] : "";
const hookExists = fs.existsSync(${JSON.stringify(path.join(wsDir, ".agents", "venom-pre-tool-gate.mjs"))});
fs.appendFileSync(${JSON.stringify(logFile)}, JSON.stringify({
  fmt,
  sessionId: process.env.VENOM_SESSION_ID || "",
  hookExists,
  hasSkipPerms: args.includes("--dangerously-skip-permissions"),
  args,
}) + "\\n");
if (process.env.VENOM_SESSION_ID === "empty_retry") {
  if (fmt === "text") {
    process.stdout.write("fallback reply ok\\n");
  }
  process.exit(0);
}
process.stdout.write(JSON.stringify({ event: "step_update", step_update: { state: "ACTIVE", step_type: "thinking", text_delta: "working..." } }) + "\\n");
setTimeout(() => process.exit(0), 6000);
`,
    { mode: 0o755 }
  );

  const port = 19241;
  const previewPort = 19242;
  const base = `http://127.0.0.1:${port}`;
  const token = crypto.randomBytes(32).toString("hex");
  const auth = { Authorization: `Bearer ${token}`, "Content-Type": "application/json" };

  const child = spawn(process.execPath, [BRIDGE_PATH], {
    env: {
      ...process.env,
      HOME: homeDir,
      VENOM_AGY_PORT: String(port),
      VENOM_PREVIEW_PORT: String(previewPort),
      VENOM_BRIDGE_TOKEN: token,
      VENOM_ALLOWED_ROOTS: tmpRoot,
      AGY_BIN: stubAgy,
    },
    stdio: ["ignore", "pipe", "pipe"],
  });

  try {
    await waitForPing(base);

    // 1. Start two parallel ask-mode sessions in the same weirdly-named workspace
    const c1 = new AbortController();
    const c2 = new AbortController();
    const events2 = [];
    const p1 = fetch(`${base}/v1/chat/stream`, {
      method: "POST",
      headers: auth,
      body: JSON.stringify({ sessionId: "sess_A", approval_mode: "ask", workspace_dir: wsDir, messages: [{ role: "user", content: "a" }] }),
      signal: c1.signal,
    }).then((res) => readNdjsonStream(res, () => {})).catch(() => {});
    const p2 = fetch(`${base}/v1/chat/stream`, {
      method: "POST",
      headers: auth,
      body: JSON.stringify({ sessionId: "sess_B", approval_mode: "ask", workspace_dir: wsDir, messages: [{ role: "user", content: "b" }] }),
      signal: c2.signal,
    }).then((res) => readNdjsonStream(res, (ev) => events2.push(ev))).catch(() => {});
    await new Promise((r) => setTimeout(r, 400));

    const hookScriptPath = path.join(wsDir, ".agents", "venom-pre-tool-gate.mjs");
    const hooksJsonPath = path.join(wsDir, ".agents", "hooks.json");
    assert.equal(fs.existsSync(hookScriptPath), true);
    assert.equal(fs.existsSync(hooksJsonPath), true);

    // Check POSIX single-quote escaping in hooks.json command
    const hooksObj = JSON.parse(fs.readFileSync(hooksJsonPath, "utf8"));
    const cmdStr = hooksObj["venom-command-approval"].PreToolUse[0].hooks[0].command;
    assert.equal(cmdStr.startsWith("node '"), true, `Expected POSIX single-quoted command, got: ${cmdStr}`);
    assert.equal(cmdStr.includes("'\\''"), true, "Expected escaped single quote inside POSIX string");
    assert.equal(cmdStr.endsWith("'"), true);

    // Stop session A — hook MUST stay alive for session B!
    await fetch(`${base}/v1/chat/stop`, { method: "POST", headers: auth, body: JSON.stringify({ sessionId: "sess_A" }) });
    c1.abort();
    await p1;
    await new Promise((r) => setTimeout(r, 200));
    assert.equal(fs.existsSync(hookScriptPath), true, "Hook must stay installed while sess_B is active");
    assert.equal(fs.existsSync(hooksJsonPath), true, "hooks.json must stay installed while sess_B is active");

    // Verify approval routed to sess_B works
    const waitP = fetch(`${base}/v1/approvals/wait`, {
      method: "POST",
      headers: auth,
      body: JSON.stringify({ sessionId: "sess_B", toolCall: { name: "run_command", args: { CommandLine: "ls" } }, cwd: wsDir }),
    }).then((r) => r.json());
    await new Promise((r) => setTimeout(r, 150));
    const apprEv = events2.find((e) => e.type === "approval_request");
    assert.ok(apprEv, "sess_B must still receive approval_request after sess_A finishes");
    await fetch(`${base}/v1/approvals/decide`, {
      method: "POST",
      headers: auth,
      body: JSON.stringify({ id: apprEv.id, decision: "allow_once" }),
    });
    const waitRes = await waitP;
    assert.equal(waitRes.decision, "allow");

    // Stop session B — now hook MUST be cleaned up!
    await fetch(`${base}/v1/chat/stop`, { method: "POST", headers: auth, body: JSON.stringify({ sessionId: "sess_B" }) });
    c2.abort();
    await p2;
    await new Promise((r) => setTimeout(r, 250));
    assert.equal(fs.existsSync(hookScriptPath), false, "Hook script must be removed once ref-count reaches 0");
    assert.equal(fs.existsSync(hooksJsonPath), false, "hooks.json must be removed once ref-count reaches 0");

    // 2. Fallback retry (--output-format text) preserves hook + VENOM_SESSION_ID + printTimeoutSec
    const fbEvents = [];
    const fbRes = await fetch(`${base}/v1/chat/stream`, {
      method: "POST",
      headers: auth,
      body: JSON.stringify({
        sessionId: "empty_retry",
        approval_mode: "ask",
        print_timeout_sec: 600,
        workspace_dir: wsDir,
        messages: [{ role: "user", content: "trigger empty stream-json" }],
      }),
    });
    await readNdjsonStream(fbRes, (ev) => fbEvents.push(ev));
    const finalEv = fbEvents.find((e) => e.type === "final");
    assert.ok(finalEv && finalEv.text.includes("fallback reply ok"));
    const invocations = fs.readFileSync(logFile, "utf8").trim().split("\n").map((l) => JSON.parse(l));
    const textRetry = invocations.find((i) => i.sessionId === "empty_retry" && i.fmt === "text");
    assert.ok(textRetry, "Fallback text retry must execute with VENOM_SESSION_ID");
    assert.equal(textRetry.hookExists, true, "PreToolUse hook must be installed during fallback retry");
    const streamRun = invocations.find((i) => i.sessionId === "empty_retry" && i.fmt === "stream-json");
    assert.ok(streamRun.args.includes("600s"), "print_timeout_sec=600 must be forwarded to CLI");
    assert.equal(fs.existsSync(hookScriptPath), false, "Hook must be cleaned up after fallback retry");
  } finally {
    child.kill("SIGTERM");
    fs.rmSync(tmpRoot, { recursive: true, force: true });
  }
});

test("AUD-004 & AUD-005: dynamic stream timeout wiring and preview server 400/403 hardening", async () => {
  const src = fs.readFileSync(BRIDGE_PATH, "utf8");
  assert.equal(src.includes("printTimeoutSec * 1000 + 15000"), true, "streamTimeoutMs must match printTimeoutSec + 15s");
  assert.equal(src.includes("}, 240000);"), false, "Hardcoded 240000ms kill timer must be removed from /v1/chat/stream");

  const tmpRoot = fs.mkdtempSync(path.join(os.tmpdir(), "venom-p2-prev-"));
  const homeDir = path.join(tmpRoot, "home");
  const prevDir = path.join(tmpRoot, "site");
  const siblingDir = path.join(tmpRoot, "site_secret");
  fs.mkdirSync(homeDir, { recursive: true });
  fs.mkdirSync(prevDir, { recursive: true });
  fs.mkdirSync(siblingDir, { recursive: true });
  fs.writeFileSync(path.join(prevDir, "index.html"), "<h1>OK</h1>", "utf8");
  fs.writeFileSync(path.join(siblingDir, "secret.txt"), "TOP_SECRET", "utf8");

  const port = 19243;
  const previewPort = 19244;
  const base = `http://127.0.0.1:${port}`;
  const token = crypto.randomBytes(32).toString("hex");
  const child = spawn(process.execPath, [BRIDGE_PATH], {
    env: {
      ...process.env,
      HOME: homeDir,
      VENOM_AGY_PORT: String(port),
      VENOM_PREVIEW_PORT: String(previewPort),
      VENOM_BRIDGE_TOKEN: token,
      VENOM_ALLOWED_ROOTS: tmpRoot,
    },
    stdio: ["ignore", "pipe", "pipe"],
  });

  try {
    await waitForPing(base);
    const startRes = await fetch(`${base}/v1/preview/start`, {
      method: "POST",
      headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: JSON.stringify({ dir: prevDir, entryFile: "index.html" }),
    });
    assert.equal(startRes.status, 200);

    // Malformed percent encoding -> HTTP 400 without crash
    const badEnc = await fetch(`http://127.0.0.1:${previewPort}/%E0%A4%A`);
    assert.equal(badEnc.status, 400);

    // Sibling prefix traversal -> HTTP 403
    const sibRes = await fetch(`http://127.0.0.1:${previewPort}/..%2Fsite_secret%2Fsecret.txt`);
    assert.equal(sibRes.status, 403);

    // Server still alive and serves valid page
    const okRes = await fetch(`http://127.0.0.1:${previewPort}/index.html`);
    assert.equal(okRes.status, 200);
    assert.equal(await okRes.text(), "<h1>OK</h1>");
  } finally {
    child.kill("SIGTERM");
    fs.rmSync(tmpRoot, { recursive: true, force: true });
  }
});
