#!/usr/bin/env node
/**
 * Real end-to-end verification test against `scripts/venom_agy_bridge.mjs`.
 * Spawns the bridge in an isolated temp HOME & port with a harmless sleep stub
 * as `AGY_BIN` so `/v1/chat/stream` keeps a live session stream open and we
 * can test REAL paused approvals, Allow once, Always allow, Deny, and
 * mid-session switch to `full_access` auto-resolving paused prompts!
 */
import assert from "node:assert/strict";
import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { spawn } from "node:child_process";

const PORT = 18944;
const BASE = `http://127.0.0.1:${PORT}`;
const TEST_TOKEN = crypto.randomBytes(32).toString("hex");
const AUTH_HEADERS = { Authorization: `Bearer ${TEST_TOKEN}` };
const TMP_HOME = fs.mkdtempSync(path.join(os.tmpdir(), "venom-perm-test-"));
const WORKSPACE = path.join(TMP_HOME, "ws");
fs.mkdirSync(WORKSPACE, { recursive: true });
const STUB_AGY = path.join(TMP_HOME, "stub-agy.sh");
fs.writeFileSync(STUB_AGY, "#!/usr/bin/env sh\nsleep 8\n", { mode: 0o755 });
const BRIDGE_PATH = path.resolve("scripts/venom_agy_bridge.mjs");

async function waitForPing(timeoutMs = 6000) {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    try {
      const r = await fetch(`${BASE}/v1/ping`);
      if (r.ok) return true;
    } catch {}
    await new Promise((r) => setTimeout(r, 120));
  }
  throw new Error("Bridge failed to start within timeout");
}

async function postJson(urlPath, body) {
  const res = await fetch(`${BASE}${urlPath}`, {
    method: "POST",
    headers: { "Content-Type": "application/json", ...AUTH_HEADERS },
    body: JSON.stringify(body),
  });
  return { status: res.status, data: await res.json() };
}

async function getJson(urlPath) {
  const res = await fetch(`${BASE}${urlPath}`, { headers: { ...AUTH_HEADERS } });
  return { status: res.status, data: await res.json() };
}

function readSettings() {
  const p = path.join(TMP_HOME, ".gemini", "antigravity-cli", "settings.json");
  return fs.existsSync(p) ? JSON.parse(fs.readFileSync(p, "utf8")) : {};
}

async function callWait(sessionId, toolName, args, cwd = WORKSPACE) {
  const res = await fetch(`${BASE}/v1/approvals/wait`, {
    method: "POST",
    headers: { "Content-Type": "application/json", ...AUTH_HEADERS },
    body: JSON.stringify({ sessionId, toolCall: { name: toolName, args }, cwd }),
  });
  return res.json();
}

function startStreamSession(sessionId, approvalMode, onEvent) {
  const controller = new AbortController();
  const promise = fetch(`${BASE}/v1/chat/stream`, {
    method: "POST",
    headers: { "Content-Type": "application/json", ...AUTH_HEADERS },
    body: JSON.stringify({
      sessionId,
      approval_mode: approvalMode,
      workspace_dir: WORKSPACE,
      messages: [{ role: "user", content: "test permission policy" }],
    }),
    signal: controller.signal,
  }).then(async (res) => {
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
  }).catch(() => {});
  return { stop: () => { controller.abort(); return postJson("/v1/chat/stop", { sessionId }).catch(() => {}); }, promise };
}

const child = spawn(process.execPath, [BRIDGE_PATH], {
  env: {
    ...process.env,
    HOME: TMP_HOME,
    PORT: String(PORT),
    VENOM_AGY_PORT: String(PORT),
    VENOM_AGY_BRIDGE_PORT: String(PORT),
    VENOM_BRIDGE_TOKEN: TEST_TOKEN,
    VENOM_ALLOWED_ROOTS: WORKSPACE,
    VENOM_AGY_BIN: STUB_AGY,
  },
  stdio: ["ignore", "pipe", "pipe"],
});

const waitForApprovalEvent = async (events, prevCount, timeoutMs = 4000) => {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    for (let i = prevCount; i < events.length; i++) {
      if (events[i].type === "approval_request") return events[i];
    }
    await new Promise((r) => setTimeout(r, 30));
  }
  throw new Error("Timed out waiting for approval_request SSE/NDJSON event");
};

try {
  await waitForPing();
  console.log("[PASS] Bridge booted in isolated temp HOME");

  // 1. Full Access: run_command & edit_file return allow with 0 prompts + syncs settings.json
  {
    const setRes = await postJson("/v1/permissions/mode", { mode: "full_access", rules: [] });
    assert.equal(setRes.status, 200);
    assert.equal(setRes.data.mode, "full_access");
    const settings = readSettings();
    assert.equal(settings.venomPermissionMode, "full_access");
    assert.equal(settings.toolPermission, "full-access");

    const cmdRes = await callWait("s_full", "run_command", { CommandLine: "echo hi" });
    assert.equal(cmdRes.decision, "allow");
    const editRes = await callWait("s_full", "edit_file", { Path: "/tmp/x.txt" });
    assert.equal(editRes.decision, "allow");
    console.log("[PASS] 1. full_access: run_command & edit_file allow immediately (0 prompts) + settings.json synced");
  }

  // 2. Ask mode with live stream: edit_file & run_command BOTH pause; test Deny, Allow once, Always allow, Revoke, and mid-session Full Access!
  const events = [];
  const stream = startStreamSession("s_live", "ask", (ev) => events.push(ev));
  await new Promise((r) => setTimeout(r, 250));
  assert.equal(fs.existsSync(path.join(WORKSPACE, ".agents", "venom-pre-tool-gate.mjs")), true, "PreToolUse hook must be installed in ask mode");

  // 2a. Deny edit_file
  {
    const before = events.length;
    const waitP = callWait("s_live", "edit_file", { Path: path.join(WORKSPACE, "a.txt") });
    const reqEv = await waitForApprovalEvent(events, before);
    assert.equal(reqEv.toolName, "edit_file");
    const dec = await postJson("/v1/approvals/decide", { id: reqEv.id, decision: "deny" });
    assert.equal(dec.status, 200);
    const waitRes = await waitP;
    assert.equal(waitRes.decision, "deny");
    assert.match(waitRes.reason, /Denied by user/i);
    console.log("[PASS] 2. ask + deny: edit_file paused and returned { decision: 'deny' }");
  }

  // 2b. Allow once on run_command -> next identical call pauses again
  {
    const before1 = events.length;
    const waitP1 = callWait("s_live", "run_command", { CommandLine: "echo once" });
    const reqEv1 = await waitForApprovalEvent(events, before1);
    await postJson("/v1/approvals/decide", { id: reqEv1.id, decision: "allow_once" });
    const waitRes1 = await waitP1;
    assert.equal(waitRes1.decision, "allow");

    const before2 = events.length;
    const waitP2 = callWait("s_live", "run_command", { CommandLine: "echo once" });
    const reqEv2 = await waitForApprovalEvent(events, before2);
    await postJson("/v1/approvals/decide", { id: reqEv2.id, decision: "deny" });
    const waitRes2 = await waitP2;
    assert.equal(waitRes2.decision, "deny");
    console.log("[PASS] 3. allow_once: approves single call only; next call pauses again");
  }

  // 2c. Always allow persists rule -> subsequent matching call returns allow immediately without pausing -> revoke restores gate
  {
    const before = events.length;
    const waitP = callWait("s_live", "run_command", { CommandLine: "git status" });
    const reqEv = await waitForApprovalEvent(events, before);
    await postJson("/v1/approvals/decide", { id: reqEv.id, decision: "always_allow" });
    assert.equal((await waitP).decision, "allow");

    const eventsBeforeAuto = events.length;
    const autoRes = await callWait("s_live", "run_command", { CommandLine: "git status" });
    assert.equal(autoRes.decision, "allow");
    assert.equal(events.slice(eventsBeforeAuto).filter((e) => e.type === "approval_request").length, 0);

    const st = await getJson("/v1/permissions/state");
    assert.equal(st.data.rules.length, 1);
    const ruleId = st.data.rules[0].id;
    await postJson("/v1/permissions/rules", { action: "remove", id: ruleId });

    const beforeRevoked = events.length;
    const revokedP = callWait("s_live", "run_command", { CommandLine: "git status" });
    const reqRevoked = await waitForApprovalEvent(events, beforeRevoked);
    await postJson("/v1/approvals/decide", { id: reqRevoked.id, decision: "deny" });
    assert.equal((await revokedP).decision, "deny");
    console.log("[PASS] 4. always_allow: persists rule (0 prompts next time) & revoke restores gate");
  }

  // 2d. Switch to auto_edit mid-session -> edit_file returns allow with 0 prompts; run_command still pauses
  {
    await postJson("/v1/permissions/mode", { mode: "auto_edit" });
    const settings = readSettings();
    assert.equal(settings.venomPermissionMode, "auto_edit");
    assert.equal(settings.toolPermission, "proceed-in-sandbox");

    const beforeEdit = events.length;
    const editRes = await callWait("s_live", "edit_file", { Path: path.join(WORKSPACE, "b.txt") });
    assert.equal(editRes.decision, "allow");
    assert.equal(events.slice(beforeEdit).filter((e) => e.type === "approval_request").length, 0);

    const beforeCmd = events.length;
    const cmdP = callWait("s_live", "run_command", { CommandLine: "ls -la" });
    const cmdEv = await waitForApprovalEvent(events, beforeCmd);
    // 2e. Mid-session switch to full_access immediately auto-resolves pending command approval!
    await postJson("/v1/permissions/mode", { mode: "full_access" });
    const resolvedBySwitch = await cmdP;
    assert.equal(resolvedBySwitch.decision, "allow");
    assert.match(resolvedBySwitch.reason, /Full Access/i);
    console.log("[PASS] 5. auto_edit allows edit_file & pauses run_command; mid-session switch to full_access auto-resolves paused prompt!");
  }

  await stream.stop();
  await new Promise((r) => setTimeout(r, 200));

  // 3. Starting a stream in full_access removes any leftover hook file
  const fakeAgents = path.join(WORKSPACE, ".agents");
  fs.mkdirSync(fakeAgents, { recursive: true });
  fs.writeFileSync(path.join(fakeAgents, "venom-pre-tool-gate.mjs"), "// stale\n");
  fs.writeFileSync(path.join(fakeAgents, "hooks.json"), JSON.stringify({ "venom-command-approval": { enabled: true } }));
  const fullStream = startStreamSession("s_full_cleanup", "full_access", () => {});
  await new Promise((r) => setTimeout(r, 250));
  assert.equal(fs.existsSync(path.join(fakeAgents, "venom-pre-tool-gate.mjs")), false, "Stale hook must be deleted in full_access");
  assert.equal(fs.existsSync(path.join(fakeAgents, "hooks.json")), false, "Stale hooks.json entry must be deleted in full_access");
  await fullStream.stop();
  console.log("[PASS] 6. full_access removes any stale PreToolUse hook files on run start");

  console.log("\nALL 6 END-TO-END PERMISSION POLICY TESTS PASSED!");
} finally {
  child.kill("SIGTERM");
  await new Promise((r) => setTimeout(r, 250));
  fs.rmSync(TMP_HOME, { recursive: true, force: true });
}
