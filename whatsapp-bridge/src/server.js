import 'dotenv/config';
import express from 'express';
import cors from 'cors';
import crypto from 'crypto';
import pino from 'pino';
import {
  COLLECTIONS,
  appendLog,
  closeDatabase,
  connectDatabase,
  getDb,
  getGlobalConfig,
  isDbConnected,
  isFeatureGloballyEnabled
} from './db.js';
import { WhatsAppManager } from './whatsappManager.js';
import { BroadcastScheduler } from './scheduler.js';
import { fetchLiveModels } from './aiClient.js';
import { toWhatsAppJid } from './rulesEngine.js';

const PORT = Number(process.env.PORT || 3000);
const BRIDGE_AUTH_TOKEN = process.env.BRIDGE_AUTH_TOKEN || '';
const OWNER_ADMIN_TOKEN = process.env.OWNER_ADMIN_TOKEN || BRIDGE_AUTH_TOKEN;

const logger = pino({ level: process.env.LOG_LEVEL || 'info' });
const app = express();
app.use(cors());
app.use(express.json({ limit: '1mb' }));

const startedAt = Date.now();
const waManager = new WhatsAppManager(logger);
const scheduler = new BroadcastScheduler(waManager, logger);

function extractBearer(req) {
  const header = req.headers.authorization || '';
  if (header.toLowerCase().startsWith('bearer ')) {
    return header.slice(7).trim();
  }
  return String(req.headers['x-bridge-token'] || '').trim();
}

function requireBridgeAuth(req, res, next) {
  if (!BRIDGE_AUTH_TOKEN) {
    return res.status(503).json({
      ok: false,
      error: 'BRIDGE_AUTH_TOKEN is not configured on the server.'
    });
  }
  const token = extractBearer(req);
  if (token !== BRIDGE_AUTH_TOKEN && token !== OWNER_ADMIN_TOKEN) {
    return res.status(401).json({ ok: false, error: 'Unauthorized bridge token.' });
  }
  next();
}

function requireAdminAuth(req, res, next) {
  if (!OWNER_ADMIN_TOKEN) {
    return res.status(503).json({
      ok: false,
      error: 'OWNER_ADMIN_TOKEN is not configured on the server.'
    });
  }
  const token = extractBearer(req);
  if (token !== OWNER_ADMIN_TOKEN) {
    return res.status(403).json({ ok: false, error: 'Forbidden: Owner Admin token required.' });
  }
  next();
}

function sanitizeAccountForClient(acc) {
  if (!acc) return null;
  return {
    ...acc,
    aiConfig: {
      provider: acc.aiConfig?.provider || 'groq',
      model: acc.aiConfig?.model || '',
      hasApiKey: Boolean(acc.aiConfig?.apiKey)
    }
  };
}

// ============================================================
// PUBLIC HEALTH CHECK (Cron-job.org 24/7 Keep-Alive Endpoint)
// ============================================================
app.get('/health', async (_req, res) => {
  res.json({
    ok: true,
    service: 'venom-whatsapp-bridge',
    status: 'alive',
    dbConnected: isDbConnected(),
    activeSessions: waManager.getActiveCount(),
    uptimeSec: Math.floor((Date.now() - startedAt) / 1000),
    timestamp: new Date().toISOString()
  });
});

// ============================================================
// SCREEN 1: CONNECTED ACCOUNTS & 8-DIGIT PAIRING HUB
// ============================================================
app.get('/api/accounts', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const filter = req.query.userId ? { userId: String(req.query.userId) } : {};
    const accounts = await db
      .collection(COLLECTIONS.ACCOUNTS)
      .find(filter)
      .sort({ createdAt: -1 })
      .toArray();

    const globalConfig = await getGlobalConfig();
    res.json({
      ok: true,
      killSwitch: Boolean(globalConfig.killSwitch),
      planLimits: globalConfig.planLimits,
      accounts: accounts.map(sanitizeAccountForClient)
    });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.post('/api/accounts/pair', requireBridgeAuth, async (req, res) => {
  try {
    const { accountId, userId, label, phoneNumber, plan } = req.body || {};
    const result = await waManager.startPairing({
      accountId,
      userId,
      label,
      phoneNumber,
      plan
    });
    res.json({ ok: true, ...result });
  } catch (err) {
    res.status(400).json({ ok: false, error: err.message });
  }
});

app.get('/api/accounts/:accountId/status', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const acc = await db
      .collection(COLLECTIONS.ACCOUNTS)
      .findOne({ accountId: req.params.accountId });
    if (!acc) return res.status(404).json({ ok: false, error: 'Account not found.' });
    res.json({
      ok: true,
      account: sanitizeAccountForClient(acc),
      health: waManager.getAccountHealth(acc.accountId, acc)
    });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.patch('/api/accounts/:accountId/config', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const { accountId } = req.params;
    const acc = await db.collection(COLLECTIONS.ACCOUNTS).findOne({ accountId });
    if (!acc) return res.status(404).json({ ok: false, error: 'Account not found.' });

    const body = req.body || {};
    const updates = { updatedAt: new Date() };

    if (typeof body.label === 'string' && body.label.trim()) updates.label = body.label.trim();
    if (body.toggles && typeof body.toggles === 'object') {
      updates.toggles = { ...(acc.toggles || {}), ...body.toggles };
    }
    if (body.persona && typeof body.persona === 'object') {
      updates.persona = { ...(acc.persona || {}), ...body.persona };
    }
    if (body.handoverConfig && typeof body.handoverConfig === 'object') {
      updates.handoverConfig = { ...(acc.handoverConfig || {}), ...body.handoverConfig };
    }
    if (body.filters && typeof body.filters === 'object') {
      updates.filters = { ...(acc.filters || {}), ...body.filters };
    }
    if (body.rateLimits && typeof body.rateLimits === 'object') {
      updates.rateLimits = { ...(acc.rateLimits || {}), ...body.rateLimits };
    }
    if (body.aiConfig && typeof body.aiConfig === 'object') {
      updates.aiConfig = {
        ...(acc.aiConfig || {}),
        provider: body.aiConfig.provider ?? acc.aiConfig?.provider ?? 'groq',
        model: body.aiConfig.model ?? acc.aiConfig?.model ?? '',
        apiKey:
          body.aiConfig.apiKey !== undefined && body.aiConfig.apiKey !== ''
            ? body.aiConfig.apiKey
            : acc.aiConfig?.apiKey || ''
      };
    }

    await db.collection(COLLECTIONS.ACCOUNTS).updateOne({ accountId }, { $set: updates });
    const updated = await db.collection(COLLECTIONS.ACCOUNTS).findOne({ accountId });
    res.json({ ok: true, account: sanitizeAccountForClient(updated) });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.post('/api/accounts/:accountId/pause', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const { accountId } = req.params;
    await db
      .collection(COLLECTIONS.ACCOUNTS)
      .updateOne({ accountId }, { $set: { paused: true, status: 'PAUSED', updatedAt: new Date() } });
    await appendLog({ accountId, event: 'PAUSED', detail: 'Account automation paused' });
    res.json({ ok: true, status: 'PAUSED' });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.post('/api/accounts/:accountId/resume', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const { accountId } = req.params;
    const isOnline = Boolean(waManager.sessions.get(accountId)?.connected);
    const nextStatus = isOnline ? 'ONLINE' : 'OFFLINE';
    await db
      .collection(COLLECTIONS.ACCOUNTS)
      .updateOne({ accountId }, { $set: { paused: false, status: nextStatus, updatedAt: new Date() } });
    if (!isOnline) {
      waManager.connectAccount(accountId).catch(() => {});
    }
    await appendLog({ accountId, event: 'RESUMED', detail: 'Account automation resumed' });
    res.json({ ok: true, status: nextStatus });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.delete('/api/accounts/:accountId', requireBridgeAuth, async (req, res) => {
  try {
    const result = await waManager.deleteAccount(req.params.accountId);
    res.json(result);
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.post('/api/accounts/:accountId/logout', requireBridgeAuth, async (req, res) => {
  try {
    await waManager.logoutAccount(req.params.accountId, 'Logged out by user');
    res.json({ ok: true, status: 'LOGGED_OUT' });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

// ============================================================
// SCREEN 3: SMART RULES ENGINE
// ============================================================
app.get('/api/accounts/:accountId/rules', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const rules = await db
      .collection(COLLECTIONS.RULES)
      .find({ accountId: req.params.accountId })
      .sort({ priority: 1, createdAt: -1 })
      .toArray();
    res.json({ ok: true, rules });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.post('/api/accounts/:accountId/rules', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const { name, type, pattern, replyText, enabled = true, priority = 100 } = req.body || {};
    const validTypes = ['keyword', 'exact', 'regex', 'welcome', 'away'];
    if (!validTypes.includes(String(type || '').toLowerCase())) {
      return res.status(400).json({ ok: false, error: `Invalid rule type. Use: ${validTypes.join(', ')}` });
    }
    if (!replyText || !String(replyText).trim()) {
      return res.status(400).json({ ok: false, error: 'replyText is required.' });
    }

    const rule = {
      ruleId: `rule_${crypto.randomBytes(5).toString('hex')}`,
      accountId: req.params.accountId,
      name: String(name || `${type} rule`).trim(),
      type: String(type).toLowerCase(),
      pattern: String(pattern || '').trim(),
      replyText: String(replyText).trim(),
      enabled: Boolean(enabled),
      priority: Number(priority),
      hitCount: 0,
      createdAt: new Date(),
      updatedAt: new Date()
    };

    await db.collection(COLLECTIONS.RULES).insertOne(rule);
    res.json({ ok: true, rule });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.patch('/api/accounts/:accountId/rules/:ruleId', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const allowed = ['name', 'type', 'pattern', 'replyText', 'enabled', 'priority'];
    const updates = { updatedAt: new Date() };
    for (const k of allowed) {
      if (req.body?.[k] !== undefined) updates[k] = req.body[k];
    }
    await db
      .collection(COLLECTIONS.RULES)
      .updateOne({ accountId: req.params.accountId, ruleId: req.params.ruleId }, { $set: updates });
    const rule = await db
      .collection(COLLECTIONS.RULES)
      .findOne({ accountId: req.params.accountId, ruleId: req.params.ruleId });
    res.json({ ok: true, rule });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.delete('/api/accounts/:accountId/rules/:ruleId', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    await db
      .collection(COLLECTIONS.RULES)
      .deleteOne({ accountId: req.params.accountId, ruleId: req.params.ruleId });
    res.json({ ok: true });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

// ============================================================
// SCREEN 4 & 8: CONTACT LONG-TERM MEMORY & LEAD/ORDER CRM
// ============================================================
app.get('/api/accounts/:accountId/memories', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const limit = Math.min(200, Number(req.query.limit || 100));
    const memories = await db
      .collection(COLLECTIONS.MEMORIES)
      .find({ accountId: req.params.accountId })
      .sort({ lastInteractionAt: -1 })
      .limit(limit)
      .toArray();
    res.json({ ok: true, memories });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.patch('/api/accounts/:accountId/memories/:jid', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const jid = toWhatsAppJid(decodeURIComponent(req.params.jid));
    const allowed = ['name', 'facts', 'pinnedNotes', 'leadStage', 'leadValue', 'followUpAt', 'manualPauseUntil'];
    const updates = { updatedAt: new Date() };
    for (const k of allowed) {
      if (req.body?.[k] !== undefined) updates[k] = req.body[k];
    }
    await db
      .collection(COLLECTIONS.MEMORIES)
      .updateOne({ accountId: req.params.accountId, jid }, { $set: updates }, { upsert: true });
    const memory = await db
      .collection(COLLECTIONS.MEMORIES)
      .findOne({ accountId: req.params.accountId, jid });
    res.json({ ok: true, memory });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.delete('/api/accounts/:accountId/memories/:jid', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const jid = toWhatsAppJid(decodeURIComponent(req.params.jid));
    await db.collection(COLLECTIONS.MEMORIES).deleteOne({ accountId: req.params.accountId, jid });
    res.json({ ok: true });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

// ============================================================
// SCREEN 5: SCHEDULER & SAFE BULK BROADCAST
// ============================================================
app.get('/api/accounts/:accountId/schedules', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const schedules = await db
      .collection(COLLECTIONS.SCHEDULES)
      .find({ accountId: req.params.accountId })
      .sort({ createdAt: -1 })
      .limit(50)
      .toArray();
    res.json({ ok: true, schedules });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.post('/api/accounts/:accountId/schedules', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const { recipients, message, scheduledAt, minDelaySec = 12, maxDelaySec = 25 } = req.body || {};
    const list = (Array.isArray(recipients) ? recipients : [recipients])
      .map((r) => String(r || '').trim())
      .filter(Boolean);
    if (list.length === 0) {
      return res.status(400).json({ ok: false, error: 'At least one recipient is required.' });
    }
    if (!message || !String(message).trim()) {
      return res.status(400).json({ ok: false, error: 'message is required.' });
    }

    const runDate = scheduledAt ? new Date(scheduledAt) : new Date();
    const job = {
      scheduleId: `sch_${crypto.randomBytes(5).toString('hex')}`,
      accountId: req.params.accountId,
      recipients: list,
      message: String(message).trim(),
      minDelaySec: Math.max(5, Number(minDelaySec)),
      maxDelaySec: Math.max(8, Number(maxDelaySec)),
      nextRunAt: Number.isNaN(runDate.getTime()) ? new Date() : runDate,
      status: 'PENDING',
      sentCount: 0,
      failedCount: 0,
      errors: [],
      createdAt: new Date(),
      updatedAt: new Date()
    };

    await db.collection(COLLECTIONS.SCHEDULES).insertOne(job);
    res.json({ ok: true, schedule: job });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.delete('/api/accounts/:accountId/schedules/:scheduleId', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    await db
      .collection(COLLECTIONS.SCHEDULES)
      .deleteOne({ accountId: req.params.accountId, scheduleId: req.params.scheduleId });
    res.json({ ok: true });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

// ============================================================
// SCREEN 9: LIVE ACTIVITY LOGS & ANTI-BAN HEALTH
// ============================================================
app.get('/api/accounts/:accountId/logs', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const limit = Math.min(200, Number(req.query.limit || 80));
    const logs = await db
      .collection(COLLECTIONS.LOGS)
      .find({ accountId: req.params.accountId })
      .sort({ createdAt: -1 })
      .limit(limit)
      .toArray();
    res.json({ ok: true, logs });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

// ============================================================
// DIRECT SEND & READ CHATS (App + Live Voice / Transcript Gateway)
// ============================================================
app.post('/api/accounts/:accountId/send', requireBridgeAuth, async (req, res) => {
  try {
    const { to, message, source = 'APP' } = req.body || {};
    const db = getDb();
    const acc = await db
      .collection(COLLECTIONS.ACCOUNTS)
      .findOne({ accountId: req.params.accountId });
    if (!acc) return res.status(404).json({ ok: false, error: 'Account not found.' });

    const globalConfig = await getGlobalConfig();
    if (
      (source === 'LIVE_VOICE' || source === 'LIVE_TRANSCRIPT') &&
      (!isFeatureGloballyEnabled(globalConfig, 'liveVoiceAndTranscriptSend') ||
        acc.toggles?.liveVoiceAndTranscriptSend === false)
    ) {
      return res.status(403).json({
        ok: false,
        error: 'Live Voice & Transcript WhatsApp Send toggle is turned OFF for this account.'
      });
    }

    const result = await waManager.sendTextMessage(req.params.accountId, to, message, source, false);
    res.json(result);
  } catch (err) {
    res.status(400).json({ ok: false, error: err.message });
  }
});

app.get('/api/accounts/:accountId/chats', requireBridgeAuth, async (req, res) => {
  try {
    const db = getDb();
    const limit = Math.min(50, Number(req.query.limit || 20));
    const chats = await db
      .collection(COLLECTIONS.MEMORIES)
      .find({ accountId: req.params.accountId })
      .sort({ lastInteractionAt: -1 })
      .limit(limit)
      .project({ jid: 1, name: 1, phone: 1, lastMessageText: 1, lastInteractionAt: 1, recentMessages: { $slice: -5 } })
      .toArray();
    res.json({ ok: true, chats });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

// Live AI Model Fetcher (zero hardcoded models)
app.post('/api/ai/models', requireBridgeAuth, async (req, res) => {
  try {
    const { provider, apiKey } = req.body || {};
    const models = await fetchLiveModels(provider, apiKey);
    res.json({ ok: true, provider, models });
  } catch (err) {
    res.status(400).json({ ok: false, error: err.message });
  }
});

// ============================================================
// OWNER ADMIN PANEL ENDPOINTS
// ============================================================
app.get('/api/admin/overview', requireAdminAuth, async (_req, res) => {
  try {
    const db = getDb();
    const [globalConfig, accounts, recentLogs] = await Promise.all([
      getGlobalConfig(),
      db.collection(COLLECTIONS.ACCOUNTS).find({}).sort({ updatedAt: -1 }).toArray(),
      db.collection(COLLECTIONS.LOGS).find({}).sort({ createdAt: -1 }).limit(100).toArray()
    ]);

    res.json({
      ok: true,
      uptimeSec: Math.floor((Date.now() - startedAt) / 1000),
      activeSessions: waManager.getActiveCount(),
      globalConfig,
      accounts: accounts.map((a) => ({
        ...sanitizeAccountForClient(a),
        health: waManager.getAccountHealth(a.accountId, a)
      })),
      recentLogs
    });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});


// Real-time SSE client registry for Owner Admin Panel live toggle & status sync
const adminSseClients = new Set();

function broadcastAdminEvent(eventName, payload) {
  const data = `event: ${eventName}\ndata: ${JSON.stringify(payload)}\n\n`;
  for (const res of adminSseClients) {
    try {
      res.write(data);
    } catch {
      adminSseClients.delete(res);
    }
  }
}

app.get('/api/admin/stream', requireAdminAuth, async (req, res) => {
  res.setHeader('Content-Type', 'text/event-stream');
  res.setHeader('Cache-Control', 'no-cache');
  res.setHeader('Connection', 'keep-alive');
  res.flushHeaders?.();

  adminSseClients.add(res);
  const globalConfig = await getGlobalConfig();
  res.write(`event: snapshot\ndata: ${JSON.stringify({ globalConfig, activeSessions: waManager.getActiveCount() })}\n\n`);

  const keepAlive = setInterval(() => {
    try {
      res.write(': ping\n\n');
    } catch {
      clearInterval(keepAlive);
      adminSseClients.delete(res);
    }
  }, 25000);

  req.on('close', () => {
    clearInterval(keepAlive);
    adminSseClients.delete(res);
  });
});

app.get('/api/admin/toggles', requireAdminAuth, async (_req, res) => {
  try {
    const globalConfig = await getGlobalConfig();
    res.json({
      ok: true,
      killSwitch: Boolean(globalConfig.killSwitch),
      featureToggles: globalConfig.featureToggles
    });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.patch('/api/admin/toggles', requireAdminAuth, async (req, res) => {
  try {
    const db = getDb();
    const current = await getGlobalConfig();
    const updates = { updatedAt: new Date() };

    if (typeof req.body?.killSwitch === 'boolean') {
      updates.killSwitch = req.body.killSwitch;
    }
    if (req.body?.featureToggles && typeof req.body.featureToggles === 'object') {
      updates.featureToggles = {
        ...current.featureToggles,
        ...req.body.featureToggles
      };
    }

    await db
      .collection(COLLECTIONS.GLOBAL_CONFIG)
      .updateOne({ _id: 'global' }, { $set: updates }, { upsert: true });

    const updated = await getGlobalConfig();
    await appendLog({
      accountId: 'system',
      level: 'warn',
      event: 'ADMIN_TOGGLES_UPDATED',
      detail: `Admin updated real-time toggles (killSwitch=${updated.killSwitch})`
    });

    broadcastAdminEvent('toggles_updated', {
      killSwitch: updated.killSwitch,
      featureToggles: updated.featureToggles
    });

    res.json({
      ok: true,
      killSwitch: updated.killSwitch,
      featureToggles: updated.featureToggles
    });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.patch('/api/admin/accounts/:accountId/toggles', requireAdminAuth, async (req, res) => {
  try {
    const db = getDb();
    const { accountId } = req.params;
    const acc = await db.collection(COLLECTIONS.ACCOUNTS).findOne({ accountId });
    if (!acc) return res.status(404).json({ ok: false, error: 'Account not found.' });

    const updates = { updatedAt: new Date() };
    if (typeof req.body?.paused === 'boolean') {
      updates.paused = req.body.paused;
      updates.status = req.body.paused
        ? 'PAUSED'
        : waManager.sessions.get(accountId)?.connected
          ? 'ONLINE'
          : 'OFFLINE';
    }
    if (req.body?.toggles && typeof req.body.toggles === 'object') {
      updates.toggles = { ...(acc.toggles || {}), ...req.body.toggles };
    }

    await db.collection(COLLECTIONS.ACCOUNTS).updateOne({ accountId }, { $set: updates });
    const updated = await db.collection(COLLECTIONS.ACCOUNTS).findOne({ accountId });
    await appendLog({
      accountId,
      level: 'warn',
      event: 'ADMIN_ACCOUNT_TOGGLES_UPDATED',
      detail: 'Owner Admin updated account real-time toggles'
    });

    broadcastAdminEvent('account_updated', { accountId, status: updated.status, toggles: updated.toggles });
    res.json({ ok: true, account: sanitizeAccountForClient(updated) });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.post('/api/admin/kill-switch', requireAdminAuth, async (req, res) => {
  try {
    const enabled = Boolean(req.body?.enabled);
    const db = getDb();
    await db
      .collection(COLLECTIONS.GLOBAL_CONFIG)
      .updateOne({ _id: 'global' }, { $set: { killSwitch: enabled, updatedAt: new Date() } }, { upsert: true });
    await appendLog({
      accountId: 'system',
      level: 'warn',
      event: 'ADMIN_KILL_SWITCH',
      detail: `Global Kill-Switch turned ${enabled ? 'ON' : 'OFF'}`
    });
    broadcastAdminEvent('toggles_updated', { killSwitch: enabled });
    res.json({ ok: true, killSwitch: enabled });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.patch('/api/admin/limits', requireAdminAuth, async (req, res) => {
  try {
    const db = getDb();
    const current = await getGlobalConfig();
    const updates = { updatedAt: new Date() };
    if (req.body?.planLimits) {
      updates.planLimits = { ...current.planLimits, ...req.body.planLimits };
    }
    if (req.body?.globalRateLimits) {
      updates.globalRateLimits = { ...current.globalRateLimits, ...req.body.globalRateLimits };
    }
    await db
      .collection(COLLECTIONS.GLOBAL_CONFIG)
      .updateOne({ _id: 'global' }, { $set: updates }, { upsert: true });
    const updated = await getGlobalConfig();
    res.json({ ok: true, globalConfig: updated });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

app.post('/api/admin/accounts/:accountId/force-disconnect', requireAdminAuth, async (req, res) => {
  try {
    await waManager.logoutAccount(req.params.accountId, 'Force disconnected by Owner Admin');
    res.json({ ok: true, status: 'LOGGED_OUT' });
  } catch (err) {
    res.status(500).json({ ok: false, error: err.message });
  }
});

// ============================================================
// BOOTSTRAP & GRACEFUL SHUTDOWN
// ============================================================
async function start() {
  await connectDatabase(process.env.MONGODB_URI, process.env.MONGODB_DB_NAME, logger);
  await waManager.restoreAllAccounts();
  scheduler.start(15000);

  app.listen(PORT, () => {
    logger.info({ port: PORT }, 'Venom WhatsApp Bridge listening');
  });
}

process.on('SIGTERM', async () => {
  logger.info('Received SIGTERM, shutting down cleanly...');
  scheduler.stop();
  await closeDatabase();
  process.exit(0);
});

start().catch((err) => {
  logger.error({ err: err.message }, 'Fatal startup error');
  process.exit(1);
});
