import makeWASocket, {
  Browsers,
  DisconnectReason,
  fetchLatestBaileysVersion,
  jidNormalizedUser,
  makeCacheableSignalKeyStore
} from 'baileys';
import crypto from 'crypto';
import pino from 'pino';
import { COLLECTIONS, appendLog, getDb, getGlobalConfig, isFeatureGloballyEnabled } from './db.js';
import { clearMongoAuthState, useMongoAuthState } from './mongoAuthState.js';
import {
  extractPhoneFromJid,
  isStatusBroadcast,
  isWithinWorkingHours,
  matchSmartRule,
  normalizePhoneDigits,
  shouldProcessContact,
  toWhatsAppJid
} from './rulesEngine.js';
import { AntiBanGuard, sleep } from './antiBan.js';
import { extractQuickMemoryFacts, generateAiReply } from './aiClient.js';

export function buildDefaultAccountDoc({ accountId, userId, label, phoneNumber, plan }) {
  return {
    accountId,
    userId: userId || 'default_user',
    label: label || 'My WhatsApp',
    phoneNumber: normalizePhoneDigits(phoneNumber),
    plan: String(plan || 'FREE').toUpperCase(),
    status: 'PAIRING', // PAIRING | ONLINE | OFFLINE | PAUSED | LOGGED_OUT | ERROR
    paused: false,
    lastPairingCode: null,
    lastError: null,
    toggles: {
      masterEnabled: true,
      aiAutoReply: true,
      smartRules: true,
      contactMemory: true,
      humanHandover: true,
      schedulerEnabled: true,
      crmTracking: true,
      liveVoiceAndTranscriptSend: true
    },
    aiConfig: {
      provider: 'groq',
      apiKey: '',
      model: '' // Zero hardcoded models — user fetches live models in app
    },
    persona: {
      systemPrompt:
        'You are a polite, helpful WhatsApp assistant replying concisely on behalf of the owner.',
      tone: 'Friendly & Professional',
      language: 'Hinglish / Auto-match user',
      cooldownSeconds: 15,
      workingHoursEnabled: false,
      workingHoursStart: '09:00',
      workingHoursEnd: '21:00',
      timezone: process.env.DEFAULT_TIMEZONE || 'Asia/Kolkata'
    },
    handoverConfig: {
      enabled: true,
      pauseMinutes: 30
    },
    filters: {
      mode: 'blacklist', // all | whitelist | blacklist
      whitelist: [],
      blacklist: [],
      replyInGroups: false,
      allowedGroups: [],
      blockedGroups: []
    },
    rateLimits: {
      maxPerMinute: 6,
      maxPerDay: 150,
      minDelaySec: 2,
      maxDelaySec: 6
    },
    stats: {
      totalIncoming: 0,
      totalAutoReplies: 0,
      totalManualSends: 0
    },
    createdAt: new Date(),
    updatedAt: new Date()
  };
}

function extractIncomingText(msg) {
  const m = msg?.message;
  if (!m) return '';
  return (
    m.conversation ||
    m.extendedTextMessage?.text ||
    m.imageMessage?.caption ||
    m.videoMessage?.caption ||
    m.buttonsResponseMessage?.selectedDisplayText ||
    m.listResponseMessage?.title ||
    ''
  ).trim();
}

function formatPairingCode(rawCode) {
  const clean = String(rawCode || '').replace(/[^A-Za-z0-9]/g, '').toUpperCase();
  if (clean.length === 8) {
    return `${clean.slice(0, 4)}-${clean.slice(4)}`;
  }
  return clean;
}

export class WhatsAppManager {
  constructor(logger) {
    this.logger = logger || pino({ level: process.env.LOG_LEVEL || 'info' });
    this.sessions = new Map(); // accountId -> { sock, reconnectTimer, reconnectAttempts, sentByBotIds }
    this.antiBan = new AntiBanGuard();
    this.cachedWaVersion = null;
  }

  async getWaVersion() {
    if (this.cachedWaVersion) return this.cachedWaVersion;
    try {
      const { version } = await fetchLatestBaileysVersion();
      this.cachedWaVersion = version;
      return version;
    } catch {
      return [2, 3000, 1015901307];
    }
  }

  getActiveCount() {
    let count = 0;
    for (const s of this.sessions.values()) {
      if (s.connected) count += 1;
    }
    return count;
  }

  async restoreAllAccounts() {
    const db = getDb();
    const accounts = await db
      .collection(COLLECTIONS.ACCOUNTS)
      .find({ status: { $in: ['ONLINE', 'OFFLINE', 'PAUSED'] } })
      .toArray();

    for (const acc of accounts) {
      const hasCreds = await db
        .collection(COLLECTIONS.AUTH_STATE)
        .findOne({ accountId: acc.accountId, key: 'creds' });
      if (!hasCreds) continue;

      this.logger.info({ accountId: acc.accountId }, 'Restoring WhatsApp session from MongoDB');
      this.connectAccount(acc.accountId).catch((err) => {
        this.logger.error({ accountId: acc.accountId, err: err.message }, 'Restore failed');
      });
    }
  }

  async startPairing({ accountId, userId, label, phoneNumber, plan }) {
    const db = getDb();
    const globalConfig = await getGlobalConfig();
    if (!isFeatureGloballyEnabled(globalConfig, 'pairingEnabled')) {
      throw new Error('WhatsApp pairing is currently disabled by Owner Admin real-time toggle.');
    }

    const digits = normalizePhoneDigits(phoneNumber);
    if (digits.length < 11 || digits.length > 15) {
      throw new Error(
        'Include your country code before the phone number (e.g., 91 before a 10-digit Indian number -> 919876543210).'
      );
    }

    const effectiveUserId = userId || 'default_user';
    const effectivePlan = String(plan || 'FREE').toUpperCase();
    const maxAccounts = globalConfig.planLimits?.[effectivePlan] ?? 1;

    const id = accountId || `wa_${crypto.randomBytes(6).toString('hex')}`;
    const existing = await db.collection(COLLECTIONS.ACCOUNTS).findOne({ accountId: id });

    if (!existing) {
      const userCount = await db.collection(COLLECTIONS.ACCOUNTS).countDocuments({
        userId: effectiveUserId,
        status: { $ne: 'LOGGED_OUT' }
      });
      if (userCount >= maxAccounts) {
        throw new Error(
          `Plan limit reached (${effectivePlan}: max ${maxAccounts} account${maxAccounts > 1 ? 's' : ''}).`
        );
      }

      const doc = buildDefaultAccountDoc({
        accountId: id,
        userId: effectiveUserId,
        label,
        phoneNumber: digits,
        plan: effectivePlan
      });
      await db.collection(COLLECTIONS.ACCOUNTS).insertOne(doc);
    } else {
      await db.collection(COLLECTIONS.ACCOUNTS).updateOne(
        { accountId: id },
        {
          $set: {
            label: label || existing.label,
            phoneNumber: digits,
            status: 'PAIRING',
            lastError: null,
            updatedAt: new Date()
          }
        }
      );
    }

    // Clear stale auth state before requesting a fresh 8-digit pairing code
    await this.stopSession(id, false);
    await clearMongoAuthState(db, id);

    const sock = await this.connectAccount(id, { pairingMode: true });

    // Wait briefly for WebSocket handshake to initialize before requesting pairing code
    await sleep(1800);

    const rawCode = await sock.requestPairingCode(digits);
    const formattedCode = formatPairingCode(rawCode);

    await db.collection(COLLECTIONS.ACCOUNTS).updateOne(
      { accountId: id },
      { $set: { lastPairingCode: formattedCode, status: 'PAIRING', updatedAt: new Date() } }
    );

    await appendLog({
      accountId: id,
      level: 'info',
      event: 'PAIRING_CODE_ISSUED',
      detail: `8-digit pairing code generated for ${digits}`
    });

    return {
      accountId: id,
      phoneNumber: digits,
      pairingCode: formattedCode,
      status: 'PAIRING'
    };
  }

  async connectAccount(accountId, options = {}) {
    const db = getDb();
    await this.stopSession(accountId, false);

    const { state, saveCreds } = await useMongoAuthState(db, accountId);
    const version = await this.getWaVersion();

    const waLogger = pino({ level: 'silent' });
    const sock = makeWASocket({
      version,
      auth: {
        creds: state.creds,
        keys: makeCacheableSignalKeyStore(state.keys, waLogger)
      },
      logger: waLogger,
      printQRInTerminal: false,
      browser: Browsers.ubuntu('Chrome'),
      syncFullHistory: false,
      markOnlineOnConnect: false,
      generateHighQualityLinkPreview: false
    });

    const runtime = {
      sock,
      connected: false,
      reconnectTimer: null,
      reconnectAttempts: 0,
      sentByBotIds: new Set()
    };
    this.sessions.set(accountId, runtime);

    sock.ev.on('creds.update', async () => {
      try {
        await saveCreds();
      } catch (err) {
        this.logger.error({ accountId, err: err.message }, 'Failed saving creds');
      }
    });

    sock.ev.on('connection.update', async (update) => {
      const { connection, lastDisconnect } = update;

      if (connection === 'open') {
        runtime.connected = true;
        runtime.reconnectAttempts = 0;

        const acc = await db.collection(COLLECTIONS.ACCOUNTS).findOne({ accountId });
        const nextStatus = acc?.paused ? 'PAUSED' : 'ONLINE';
        const connectedJid = sock.user?.id || '';
        const connectedPhone = extractPhoneFromJid(connectedJid) || acc?.phoneNumber || '';

        await db.collection(COLLECTIONS.ACCOUNTS).updateOne(
          { accountId },
          {
            $set: {
              status: nextStatus,
              phoneNumber: connectedPhone,
              lastPairingCode: null,
              lastError: null,
              connectedAt: new Date(),
              updatedAt: new Date()
            }
          }
        );

        await appendLog({
          accountId,
          level: 'info',
          event: 'CONNECTED',
          detail: `WhatsApp connected (${connectedPhone})`
        });
      } else if (connection === 'close') {
        runtime.connected = false;
        const statusCode = lastDisconnect?.error?.output?.statusCode;
        const errMessage = lastDisconnect?.error?.message || `Disconnect code ${statusCode || 'unknown'}`;
        const loggedOut = statusCode === DisconnectReason.loggedOut;

        if (loggedOut) {
          await clearMongoAuthState(db, accountId);
          await db.collection(COLLECTIONS.ACCOUNTS).updateOne(
            { accountId },
            {
              $set: {
                status: 'LOGGED_OUT',
                lastError: 'Session logged out from WhatsApp',
                updatedAt: new Date()
              }
            }
          );
          await appendLog({
            accountId,
            level: 'warn',
            event: 'LOGGED_OUT',
            detail: 'WhatsApp session was logged out'
          });
          this.sessions.delete(accountId);
          return;
        }

        // If we are still in initial pairing mode without creds registered, don't loop aggressively
        const currentAcc = await db.collection(COLLECTIONS.ACCOUNTS).findOne({ accountId });
        if (!currentAcc || currentAcc.status === 'LOGGED_OUT') return;

        await db.collection(COLLECTIONS.ACCOUNTS).updateOne(
          { accountId },
          {
            $set: {
              status: options.pairingMode && !state.creds.registered ? 'PAIRING' : 'OFFLINE',
              lastError: errMessage,
              updatedAt: new Date()
            }
          }
        );

        runtime.reconnectAttempts += 1;
        if (runtime.reconnectAttempts <= 8) {
          const delayMs = Math.min(60000, 3000 * Math.pow(2, runtime.reconnectAttempts - 1));
          runtime.reconnectTimer = setTimeout(() => {
            this.connectAccount(accountId).catch((err) => {
              this.logger.error({ accountId, err: err.message }, 'Reconnect failed');
            });
          }, delayMs);
        }
      }
    });

    sock.ev.on('messages.upsert', async ({ messages, type }) => {
      if (type !== 'notify' || !Array.isArray(messages)) return;
      for (const msg of messages) {
        this.handleIncomingMessage(accountId, msg).catch((err) => {
          this.logger.error({ accountId, err: err.message }, 'Incoming message handler error');
        });
      }
    });

    return sock;
  }

  async stopSession(accountId, markOffline = true) {
    const runtime = this.sessions.get(accountId);
    if (runtime) {
      if (runtime.reconnectTimer) clearTimeout(runtime.reconnectTimer);
      try {
        runtime.sock.ev.removeAllListeners();
        runtime.sock.end(undefined);
      } catch {
        // Ignore close errors
      }
      this.sessions.delete(accountId);
    }
    if (markOffline) {
      const db = getDb();
      await db
        .collection(COLLECTIONS.ACCOUNTS)
        .updateOne({ accountId }, { $set: { status: 'OFFLINE', updatedAt: new Date() } });
    }
  }

  async logoutAccount(accountId, reason = 'User requested logout') {
    const db = getDb();
    const runtime = this.sessions.get(accountId);
    if (runtime) {
      if (runtime.reconnectTimer) clearTimeout(runtime.reconnectTimer);
      try {
        await runtime.sock.logout();
      } catch {
        try {
          runtime.sock.end(undefined);
        } catch {
          // Ignore
        }
      }
      this.sessions.delete(accountId);
    }

    await clearMongoAuthState(db, accountId);
    await db.collection(COLLECTIONS.ACCOUNTS).updateOne(
      { accountId },
      {
        $set: {
          status: 'LOGGED_OUT',
          lastPairingCode: null,
          lastError: reason,
          updatedAt: new Date()
        }
      }
    );

    await appendLog({
      accountId,
      level: 'warn',
      event: 'LOGOUT',
      detail: reason
    });
  }

  async handleIncomingMessage(accountId, msg) {
    const jid = msg?.key?.remoteJid;
    if (!jid || isStatusBroadcast(jid)) return;

    const text = extractIncomingText(msg);
    if (!text) return;

    const db = getDb();
    const runtime = this.sessions.get(accountId);
    const account = await db.collection(COLLECTIONS.ACCOUNTS).findOne({ accountId });
    if (!account) return;

    // 1. Detect manual human reply from owner's phone -> trigger Smart Human Handover
    if (msg.key.fromMe) {
      if (runtime?.sentByBotIds.has(msg.key.id)) {
        runtime.sentByBotIds.delete(msg.key.id);
        return;
      }

      const gc = await getGlobalConfig();
      if (isFeatureGloballyEnabled(gc, 'humanHandover') && account.toggles?.humanHandover !== false && account.handoverConfig?.enabled !== false) {
        const pauseMin = Math.max(1, Number(account.handoverConfig?.pauseMinutes ?? 30));
        const pauseUntil = new Date(Date.now() + pauseMin * 60 * 1000);
        await db.collection(COLLECTIONS.MEMORIES).updateOne(
          { accountId, jid },
          {
            $set: {
              manualPauseUntil: pauseUntil,
              lastInteractionAt: new Date(),
              updatedAt: new Date()
            },
            $setOnInsert: {
              accountId,
              jid,
              phone: extractPhoneFromJid(jid),
              name: '',
              facts: [],
              pinnedNotes: [],
              recentMessages: [],
              leadStage: 'NEW',
              createdAt: new Date()
            }
          },
          { upsert: true }
        );

        await appendLog({
          accountId,
          level: 'info',
          event: 'HUMAN_HANDOVER',
          jid,
          detail: `Owner replied manually; AI paused for ${pauseMin} min`
        });
      }
      return;
    }

    // 2. Check global kill-switch & account master toggles
    const globalConfig = await getGlobalConfig();
    if (globalConfig.killSwitch) return;
    if (account.paused || account.toggles?.masterEnabled === false) return;

    // 3. Evaluate Contact Whitelist / Blacklist & Group filters
    const filterResult = shouldProcessContact(account.filters, jid);
    if (!filterResult.allowed) return;

    // 4. Load or initialize Contact Long-Term Memory
    const pushName = msg.pushName || '';
    const existingMem = await db.collection(COLLECTIONS.MEMORIES).findOne({ accountId, jid });
    const isFirstInteraction = !existingMem;

    // Check active Human Handover pause
    if (
      account.toggles?.humanHandover !== false &&
      existingMem?.manualPauseUntil &&
      new Date(existingMem.manualPauseUntil).getTime() > Date.now()
    ) {
      await appendLog({
        accountId,
        level: 'info',
        event: 'SKIPPED_HANDOVER',
        jid,
        detail: 'Skipped auto-reply while Human Handover pause is active'
      });
      return;
    }

    // Extract lightweight local memory facts & append incoming turn
    const newFacts = isFeatureGloballyEnabled(globalConfig, 'contactMemory') && account.toggles?.contactMemory !== false ? extractQuickMemoryFacts(text) : [];
    const mergedFacts = Array.from(new Set([...(existingMem?.facts || []), ...newFacts])).slice(-30);
    const updatedHistory = [
      ...(existingMem?.recentMessages || []),
      { role: 'user', text, at: new Date() }
    ].slice(-16);

    await db.collection(COLLECTIONS.MEMORIES).updateOne(
      { accountId, jid },
      {
        $set: {
          name: existingMem?.name || pushName || '',
          phone: extractPhoneFromJid(jid),
          facts: mergedFacts,
          recentMessages: updatedHistory,
          lastMessageText: text.slice(0, 300),
          lastInteractionAt: new Date(),
          updatedAt: new Date()
        },
        $setOnInsert: {
          accountId,
          jid,
          pinnedNotes: [],
          leadStage: 'NEW',
          leadValue: '',
          followUpAt: null,
          createdAt: new Date()
        }
      },
      { upsert: true }
    );

    await db.collection(COLLECTIONS.ACCOUNTS).updateOne(
      { accountId },
      { $inc: { 'stats.totalIncoming': 1 }, $set: { updatedAt: new Date() } }
    );

    // 5. Anti-Ban rate limit & per-contact cooldown check
    const effectiveLimits = {
      maxPerMinute: Math.min(
        account.rateLimits?.maxPerMinute ?? 6,
        globalConfig.globalRateLimits?.maxPerMinute ?? 6
      ),
      maxPerDay: Math.min(
        account.rateLimits?.maxPerDay ?? 150,
        globalConfig.globalRateLimits?.maxPerDay ?? 150
      ),
      cooldownSeconds: account.persona?.cooldownSeconds ?? 15
    };

    const guardCheck = this.antiBan.canSend(accountId, jid, effectiveLimits);
    if (!guardCheck.allowed) {
      await appendLog({
        accountId,
        level: 'warn',
        event: 'ANTI_BAN_THROTTLED',
        jid,
        detail: `Blocked by ${guardCheck.reason} (retry in ${guardCheck.retryAfterSec}s)`
      });
      return;
    }

    // 6. Smart Rules Engine check first
    let replyText = null;
    let replySource = null;

    if (isFeatureGloballyEnabled(globalConfig, 'smartRules') && account.toggles?.smartRules !== false) {
      const rules = await db
        .collection(COLLECTIONS.RULES)
        .find({ accountId, enabled: { $ne: false } })
        .toArray();

      const withinHours = isWithinWorkingHours(account.persona);
      const matchedRule = matchSmartRule(rules, text, {
        isFirstInteraction,
        withinWorkingHours: withinHours
      });

      if (matchedRule) {
        replyText = matchedRule.replyText;
        replySource = `RULE:${matchedRule.type}:${matchedRule.name || matchedRule.ruleId}`;
        await db.collection(COLLECTIONS.RULES).updateOne(
          { ruleId: matchedRule.ruleId },
          { $inc: { hitCount: 1 }, $set: { lastHitAt: new Date() } }
        );
      }
    }

    // 7. Fallback to AI Persona + Contact Memory reply
    if (!replyText && isFeatureGloballyEnabled(globalConfig, 'aiAutoReply') && account.toggles?.aiAutoReply !== false && account.aiConfig?.apiKey) {
      try {
        const contactMemory = {
          ...(existingMem || {}),
          name: existingMem?.name || pushName,
          facts: mergedFacts,
          recentMessages: updatedHistory.slice(0, -1)
        };

        const aiResult = await generateAiReply({
          aiConfig: account.aiConfig,
          persona: account.persona,
          contactMemory,
          userMessage: text,
          onModelHealed: async (healedModel) => {
            await db.collection(COLLECTIONS.ACCOUNTS).updateOne(
              { accountId },
              { $set: { 'aiConfig.model': healedModel, updatedAt: new Date() } }
            );
            await appendLog({
              accountId,
              level: 'info',
              event: 'AI_MODEL_AUTO_HEALED',
              detail: `Switched retired/blank model to live model: ${healedModel}`
            });
          }
        });
        replyText = aiResult.reply;
        replySource = `AI:${account.aiConfig.provider}:${aiResult.usedModel}`;
      } catch (err) {
        await appendLog({
          accountId,
          level: 'error',
          event: 'AI_REPLY_FAILED',
          jid,
          detail: err.message
        });
        return;
      }
    }

    if (!replyText) return;

    // 8. Human-like typing indicator & randomized anti-ban delay before sending
    const delayMs = this.antiBan.computeHumanDelayMs(
      account.rateLimits?.minDelaySec ?? 2,
      account.rateLimits?.maxDelaySec ?? 6
    );
    try {
      await runtime?.sock.sendPresenceUpdate('composing', jid);
    } catch {
      // Non-fatal
    }
    await sleep(delayMs);

    await this.sendTextMessage(accountId, jid, replyText, replySource || 'AUTO_REPLY', true);
  }

  async sendTextMessage(accountId, phoneOrJid, text, source = 'MANUAL', isAutoReply = false) {
    const db = getDb();
    const globalConfig = await getGlobalConfig();
    if (globalConfig.killSwitch) {
      throw new Error('Blocked by Owner Admin Global Kill-Switch.');
    }

    const runtime = this.sessions.get(accountId);
    if (!runtime || !runtime.connected) {
      throw new Error('WhatsApp account is not online.');
    }

    let jid = toWhatsAppJid(phoneOrJid);
    if (!jid) throw new Error('Invalid recipient phone number or JID.');
    const cleanText = String(text || '').trim();
    if (!cleanText) throw new Error('Message text cannot be empty.');

    if (!jid.endsWith('@g.us')) {
      const targetDigits = extractPhoneFromJid(jid);
      const selfDigits = extractPhoneFromJid(runtime.sock.user?.id || '');
      if (targetDigits && selfDigits && targetDigits === selfDigits && runtime.sock.user?.id) {
        jid = jidNormalizedUser(runtime.sock.user.id);
      } else if (!isAutoReply && targetDigits) {
        try {
          const results = await runtime.sock.onWhatsApp(targetDigits);
          const match = Array.isArray(results) ? results[0] : null;
          if (match && match.exists === false) {
            throw new Error(`Number +${targetDigits} is not registered on WhatsApp.`);
          }
          if (match?.jid) {
            jid = match.jid;
          }
        } catch (lookupErr) {
          if (lookupErr.message?.includes('not registered on WhatsApp')) throw lookupErr;
          this.logger.warn({ accountId, targetDigits, err: lookupErr.message }, 'onWhatsApp lookup skipped');
        }
      }
    }

    const account = await db.collection(COLLECTIONS.ACCOUNTS).findOne({ accountId });
    const limits = {
      maxPerMinute: Math.min(
        account?.rateLimits?.maxPerMinute ?? 6,
        globalConfig.globalRateLimits?.maxPerMinute ?? 6
      ),
      maxPerDay: Math.min(
        account?.rateLimits?.maxPerDay ?? 150,
        globalConfig.globalRateLimits?.maxPerDay ?? 150
      ),
      cooldownSeconds: 0
    };

    const guard = this.antiBan.canSend(accountId, isAutoReply ? jid : null, limits);
    if (!guard.allowed) {
      throw new Error(`Anti-Ban rate limit hit (${guard.reason}). Try again in ${guard.retryAfterSec}s.`);
    }

    let sentMsg;
    try {
      sentMsg = await runtime.sock.sendMessage(jid, { text: cleanText });
    } catch (sendErr) {
      const errMsg = sendErr?.message || String(sendErr);
      this.logger.error({ accountId, jid, err: errMsg }, 'Baileys sendMessage failed');
      await appendLog({
        accountId,
        level: 'error',
        event: 'SEND_FAILED',
        jid,
        detail: `Send failed (${errMsg}). If this persists after bridge upgrade, Logout and re-link once.`
      });
      throw new Error(`WhatsApp delivery failed (${errMsg}).`);
    }
    if (sentMsg?.key?.id) {
      runtime.sentByBotIds.add(sentMsg.key.id);
      setTimeout(() => runtime.sentByBotIds.delete(sentMsg.key.id), 60000);
    }

    try {
      await runtime.sock.sendPresenceUpdate('paused', jid);
    } catch {
      // Non-fatal
    }

    this.antiBan.recordSend(accountId, jid);

    const statField = isAutoReply ? 'stats.totalAutoReplies' : 'stats.totalManualSends';
    await db.collection(COLLECTIONS.ACCOUNTS).updateOne(
      { accountId },
      { $inc: { [statField]: 1 }, $set: { updatedAt: new Date() } }
    );

    await db.collection(COLLECTIONS.MEMORIES).updateOne(
      { accountId, jid },
      {
        $push: {
          recentMessages: {
            $each: [{ role: 'assistant', text: cleanText, at: new Date() }],
            $slice: -16
          }
        },
        $set: { lastInteractionAt: new Date(), updatedAt: new Date() },
        $setOnInsert: {
          accountId,
          jid,
          phone: extractPhoneFromJid(jid),
          name: '',
          facts: [],
          pinnedNotes: [],
          leadStage: 'NEW',
          createdAt: new Date()
        }
      },
      { upsert: true }
    );

    await appendLog({
      accountId,
      level: 'info',
      event: isAutoReply ? 'AUTO_REPLY_SENT' : 'MESSAGE_SENT',
      jid,
      detail: `[${source}] ${cleanText.slice(0, 120)}`
    });

    return {
      ok: true,
      messageId: sentMsg?.key?.id || null,
      jid,
      source
    };
  }

  async deleteAccount(accountId) {
    const db = getDb();
    await this.stopSession(accountId, false);
    await clearMongoAuthState(db, accountId);
    await Promise.all([
      db.collection(COLLECTIONS.ACCOUNTS).deleteOne({ accountId }),
      db.collection(COLLECTIONS.RULES).deleteMany({ accountId }),
      db.collection(COLLECTIONS.MEMORIES).deleteMany({ accountId }),
      db.collection(COLLECTIONS.SCHEDULES).deleteMany({ accountId }),
      db.collection(COLLECTIONS.LOGS).deleteMany({ accountId })
    ]);
    return { ok: true, deleted: accountId };
  }

  getAccountHealth(accountId, account) {
    return this.antiBan.getHealth(accountId, account?.rateLimits || {});
  }
}
