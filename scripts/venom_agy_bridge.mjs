#!/usr/bin/env node
/**
 * Venom AI <-> Antigravity CLI (agy 1.5.29+) Local Termux Bridge
 * Zero external npm dependencies (pure Node.js built-in http & child_process).
 *
 * Endpoints:
 *   GET  /v1/status            -> { bridgeOnline, authenticated, loginPending, cliVersion, quotaText, models }
 *   GET  /v1/models            -> OpenAI-compatible { data: [{ id, active: true }] }
 *   POST /v1/auth/login        -> Spawns interactive `agy login` (stdin kept open) & returns OAuth URL
 *   POST /v1/auth/submit-code  -> Submits pasted OAuth code/token directly into `agy login` stdin
 *   POST /v1/auth/logout       -> Runs `agy logout`
 *   POST /v1/chat/completions  -> Runs `agy -p <prompt> --model <model> --output-format text --mode accept-edits`
 *
 * Start in Termux:
 *   node "/storage/emulated/0/Venom Ai/venom-ai/scripts/venom_agy_bridge.mjs"
 */

import http from "node:http";
import { execFile, spawn } from "node:child_process";
import fs from "node:fs";

const PORT = Number(process.env.VENOM_AGY_PORT || 8787);
const HOST = "127.0.0.1";
const AGY_BIN = process.env.AGY_BIN || "agy";

let activeLoginChild = null;
let activeLoginOutput = "";

function runCmd(args, opts = {}) {
  return new Promise((resolve) => {
    execFile(
      AGY_BIN,
      args,
      {
        timeout: opts.timeoutMs || 25000,
        maxBuffer: 10 * 1024 * 1024,
        cwd: opts.cwd && fs.existsSync(opts.cwd) ? opts.cwd : process.cwd(),
        env: { ...process.env, NO_COLOR: "1", TERM: "dumb" },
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

function parseModels(raw) {
  const clean = stripAnsi(raw);
  const out = [];
  for (const line of clean.split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed) continue;
    if (/^(available|models|name|id|---|===|usage|error|not logged)/i.test(trimmed)) continue;
    const m = trimmed.replace(/^[\*\-•>]\s*/, "").match(/^([a-zA-Z0-9._\/:-]{3,80})/);
    if (m && /[a-zA-Z]/.test(m[1]) && !out.includes(m[1])) {
      out.push(m[1]);
    }
  }
  return out;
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
      if (data.length > 5 * 1024 * 1024) req.destroy();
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

async function collectAgyStatus() {
  const [verRes, usageRes, modelsRes] = await Promise.all([
    runCmd(["--version"], { timeoutMs: 8000 }),
    runCmd(["usage"], { timeoutMs: 15000 }),
    runCmd(["models"], { timeoutMs: 15000 }),
  ]);
  const cliVersion = stripAnsi(verRes.stdout || verRes.stderr).split(/\r?\n/)[0] || "unknown";
  const usageText = stripAnsi(usageRes.stdout || usageRes.stderr);
  const modelsRaw = stripAnsi(modelsRes.stdout || modelsRes.stderr);
  const models = parseModels(modelsRaw);
  const unauth =
    looksUnauthenticated(usageText) ||
    looksUnauthenticated(modelsRaw) ||
    (!usageRes.ok && !modelsRes.ok);

  return {
    bridgeOnline: true,
    authenticated: !unauth,
    loginPending: Boolean(activeLoginChild),
    cliVersion,
    quotaText: usageText.slice(0, 1200),
    models,
  };
}

function flattenMessagesToPrompt(messages) {
  if (!Array.isArray(messages) || messages.length === 0) return "";
  const parts = [];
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

const server = http.createServer(async (req, res) => {
  if (req.method === "OPTIONS") return sendJson(res, 200, { ok: true });

  const url = (req.url || "/").split("?")[0];

  if (req.method === "GET" && (url === "/" || url === "/v1/status")) {
    const st = await collectAgyStatus();
    return sendJson(res, 200, st);
  }

  if (req.method === "GET" && url === "/v1/models") {
    const modelsRes = await runCmd(["models"], { timeoutMs: 15000 });
    const raw = stripAnsi(modelsRes.stdout || modelsRes.stderr);
    if (!modelsRes.ok && looksUnauthenticated(raw)) {
      return sendJson(res, 401, {
        error: { message: "Antigravity CLI not authenticated. Please complete official sign-in." },
      });
    }
    const models = parseModels(raw);
    return sendJson(res, 200, {
      object: "list",
      data: models.map((id) => ({ id, object: "model", active: true })),
    });
  }

  if (req.method === "POST" && url === "/v1/auth/login") {
    // Clean up any stale previous login child
    if (activeLoginChild) {
      try { activeLoginChild.kill("SIGTERM"); } catch {}
      activeLoginChild = null;
    }
    activeLoginOutput = "";

    const child = spawn(AGY_BIN, ["login"], {
      env: { ...process.env, NO_COLOR: "1", BROWSER: "echo" },
      stdio: ["pipe", "pipe", "pipe"],
    });
    activeLoginChild = child;

    const onData = (buf) => {
      activeLoginOutput += stripAnsi(buf.toString("utf8")) + "\n";
    };
    child.stdout.on("data", onData);
    child.stderr.on("data", onData);
    child.on("exit", () => {
      if (activeLoginChild === child) activeLoginChild = null;
    });

    await new Promise((r) => setTimeout(r, 3200));
    const urlMatch = activeLoginOutput.match(/https?:\/\/[^\s"'<>]+/);
    return sendJson(res, 200, {
      started: true,
      loginPending: Boolean(activeLoginChild),
      authUrl: urlMatch ? urlMatch[0] : "",
      message: urlMatch
        ? "Browser mein sign-in complete karein, phir jo Auth Code / Token mile use neeche Paste Auth Code box mein dal kar Submit karein."
        : activeLoginOutput.trim().slice(0, 400) || "Official `agy login` ready — sign-in ke baad Auth Code / Token paste karein.",
    });
  }

  if (req.method === "POST" && url === "/v1/auth/submit-code") {
    const body = await readJsonBody(req);
    const code = typeof body.code === "string" ? body.code.trim() : "";
    if (!code) {
      return sendJson(res, 400, { ok: false, message: "Auth code / token empty hai." });
    }

    if (!activeLoginChild || !activeLoginChild.stdin || activeLoginChild.stdin.destroyed) {
      // Spawn a fresh login process and feed the code directly if user copied it from an earlier browser session
      const child = spawn(AGY_BIN, ["login"], {
        env: { ...process.env, NO_COLOR: "1", BROWSER: "echo" },
        stdio: ["pipe", "pipe", "pipe"],
      });
      activeLoginChild = child;
      activeLoginOutput = "";
      child.stdout.on("data", (b) => { activeLoginOutput += stripAnsi(b.toString("utf8")) + "\n"; });
      child.stderr.on("data", (b) => { activeLoginOutput += stripAnsi(b.toString("utf8")) + "\n"; });
      child.on("exit", () => { if (activeLoginChild === child) activeLoginChild = null; });
      await new Promise((r) => setTimeout(r, 1500));
    }

    const childRef = activeLoginChild;
    try {
      childRef.stdin.write(code + "\n");
      childRef.stdin.end();
    } catch (e) {
      return sendJson(res, 500, { ok: false, message: `Could not send token to agy login: ${e.message}` });
    }

    // Wait up to 6s for `agy login` to verify the code and exit
    await new Promise((resolve) => {
      let done = false;
      const finish = () => { if (!done) { done = true; resolve(); } };
      childRef.once("exit", finish);
      setTimeout(finish, 6000);
    });

    const st = await collectAgyStatus();
    return sendJson(res, 200, {
      ok: st.authenticated,
      ...st,
      message: st.authenticated
        ? `Antigravity CLI authenticated! (${st.models.length} models synced)`
        : stripAnsi(activeLoginOutput).slice(-320) || "Token submit ho gaya — agar auth pending ho toh dobara Official Sign-In karein.",
    });
  }

  if (req.method === "POST" && url === "/v1/auth/logout") {
    if (activeLoginChild) {
      try { activeLoginChild.kill("SIGTERM"); } catch {}
      activeLoginChild = null;
    }
    const out = await runCmd(["logout"], { timeoutMs: 10000 });
    return sendJson(res, 200, {
      ok: out.ok,
      message: stripAnsi(out.stdout || out.stderr) || "Logged out.",
    });
  }

  if (req.method === "POST" && url === "/v1/chat/completions") {
    const body = await readJsonBody(req);
    const model = typeof body.model === "string" ? body.model.trim() : "";
    const workspaceDir = typeof body.workspace_dir === "string" ? body.workspace_dir.trim() : "";
    const sandboxMode = body.sandbox_mode !== false;
    const prompt = flattenMessagesToPrompt(body.messages);

    if (!prompt) {
      return sendJson(res, 400, { error: { message: "Empty prompt." } });
    }

    const args = ["-p", prompt, "--output-format", "text", "--mode", "accept-edits"];
    if (model) args.push("--model", model);
    if (sandboxMode) args.push("--sandbox");
    if (workspaceDir && fs.existsSync(workspaceDir)) {
      args.push("--add-dir", workspaceDir);
    }

    const result = await runCmd(args, {
      timeoutMs: 170000,
      cwd: workspaceDir && fs.existsSync(workspaceDir) ? workspaceDir : process.cwd(),
    });
    const combined = stripAnsi(result.stdout || result.stderr);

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
  console.log(`[Venom-AGY Bridge] Supports interactive OAuth token submit (/v1/auth/submit-code)!`);
});
