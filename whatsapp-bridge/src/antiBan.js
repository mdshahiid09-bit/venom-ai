/**
 * Anti-Ban Sliding-Window Rate Limiter, Per-Contact Cooldown,
 * Human-Like Delay Generator, and Health Score Calculator.
 */

export class AntiBanGuard {
  constructor() {
    // accountId -> array of timestamps (ms) for sent messages in last 24h
    this.sentTimestamps = new Map();
    // `${accountId}::${jid}` -> last reply timestamp (ms)
    this.contactLastReply = new Map();
    // accountId -> count of throttled attempts in last 24h
    this.throttledCount = new Map();
  }

  prune(accountId, now = Date.now()) {
    const dayAgo = now - 24 * 60 * 60 * 1000;
    const list = this.sentTimestamps.get(accountId) || [];
    const fresh = list.filter((ts) => ts >= dayAgo);
    this.sentTimestamps.set(accountId, fresh);
    return fresh;
  }

  canSend(accountId, jid, limits = {}, now = Date.now()) {
    const maxPerMinute = Number(limits.maxPerMinute ?? 6);
    const maxPerDay = Number(limits.maxPerDay ?? 150);
    const cooldownSec = Number(limits.cooldownSeconds ?? 0);

    const fresh = this.prune(accountId, now);
    const minuteAgo = now - 60 * 1000;
    const sentLastMinute = fresh.filter((ts) => ts >= minuteAgo).length;
    const sentLastDay = fresh.length;

    if (sentLastMinute >= maxPerMinute) {
      this.incrementThrottled(accountId);
      return {
        allowed: false,
        reason: 'RATE_LIMIT_MINUTE',
        retryAfterSec: 60,
        sentLastMinute,
        sentLastDay
      };
    }

    if (sentLastDay >= maxPerDay) {
      this.incrementThrottled(accountId);
      return {
        allowed: false,
        reason: 'RATE_LIMIT_DAILY',
        retryAfterSec: 3600,
        sentLastMinute,
        sentLastDay
      };
    }

    if (jid && cooldownSec > 0) {
      const key = `${accountId}::${jid}`;
      const lastTs = this.contactLastReply.get(key) || 0;
      const elapsedMs = now - lastTs;
      if (elapsedMs < cooldownSec * 1000) {
        return {
          allowed: false,
          reason: 'CONTACT_COOLDOWN',
          retryAfterSec: Math.ceil((cooldownSec * 1000 - elapsedMs) / 1000),
          sentLastMinute,
          sentLastDay
        };
      }
    }

    return { allowed: true, reason: 'OK', sentLastMinute, sentLastDay };
  }

  recordSend(accountId, jid, now = Date.now()) {
    const fresh = this.prune(accountId, now);
    fresh.push(now);
    this.sentTimestamps.set(accountId, fresh);
    if (jid) {
      this.contactLastReply.set(`${accountId}::${jid}`, now);
    }
  }

  incrementThrottled(accountId) {
    this.throttledCount.set(accountId, (this.throttledCount.get(accountId) || 0) + 1);
  }

  computeHumanDelayMs(minDelaySec = 2, maxDelaySec = 6) {
    const minMs = Math.max(500, Number(minDelaySec) * 1000);
    const maxMs = Math.max(minMs, Number(maxDelaySec) * 1000);
    return Math.floor(minMs + Math.random() * (maxMs - minMs + 1));
  }

  getHealth(accountId, limits = {}, now = Date.now()) {
    const maxPerMinute = Number(limits.maxPerMinute ?? 6);
    const maxPerDay = Number(limits.maxPerDay ?? 150);
    const fresh = this.prune(accountId, now);
    const sentLastMinute = fresh.filter((ts) => ts >= now - 60 * 1000).length;
    const sentLastDay = fresh.length;
    const throttled = this.throttledCount.get(accountId) || 0;

    const dailyRatio = maxPerDay > 0 ? sentLastDay / maxPerDay : 0;
    const minuteRatio = maxPerMinute > 0 ? sentLastMinute / maxPerMinute : 0;

    let score = 100;
    score -= Math.min(40, Math.round(dailyRatio * 40));
    score -= Math.min(30, Math.round(minuteRatio * 30));
    score -= Math.min(30, throttled * 5);
    score = Math.max(0, Math.min(100, score));

    let status = 'HEALTHY';
    if (score < 45) status = 'THROTTLED';
    else if (score < 75) status = 'CAUTION';

    return {
      score,
      status,
      sentLastMinute,
      maxPerMinute,
      sentLastDay,
      maxPerDay,
      throttledEvents: throttled
    };
  }
}

export function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}
