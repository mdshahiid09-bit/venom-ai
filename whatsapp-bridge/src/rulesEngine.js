/**
 * Pure, deterministic Smart Rules Engine, Working Hours evaluator,
 * Contact/Group Filter, and Phone/JID utilities.
 */

export function normalizePhoneDigits(input) {
  if (!input) return '';
  return String(input).replace(/[^\d]/g, '');
}

export function toWhatsAppJid(phoneOrJid) {
  if (!phoneOrJid) return '';
  const trimmed = String(phoneOrJid).trim();
  if (trimmed.includes('@')) return trimmed;
  const digits = normalizePhoneDigits(trimmed);
  if (!digits) return '';
  return `${digits}@s.whatsapp.net`;
}

export function extractPhoneFromJid(jid) {
  if (!jid) return '';
  const left = String(jid).split('@')[0];
  return normalizePhoneDigits(left.split(':')[0]);
}

export function isGroupJid(jid) {
  return Boolean(jid && String(jid).endsWith('@g.us'));
}

export function isStatusBroadcast(jid) {
  return Boolean(jid && String(jid) === 'status@broadcast');
}

/**
 * Checks whether `now` falls inside configured working hours (HH:MM in timezone).
 * If workingHoursEnabled is false, always returns true.
 */
export function isWithinWorkingHours(persona = {}, now = new Date()) {
  if (!persona || !persona.workingHoursEnabled) return true;
  const startStr = persona.workingHoursStart || '09:00';
  const endStr = persona.workingHoursEnd || '21:00';
  const tz = persona.timezone || process.env.DEFAULT_TIMEZONE || 'Asia/Kolkata';

  const startMin = parseHhMm(startStr);
  const endMin = parseHhMm(endStr);
  if (startMin === null || endMin === null) return true;

  let currentMin;
  try {
    const parts = new Intl.DateTimeFormat('en-GB', {
      timeZone: tz,
      hour: '2-digit',
      minute: '2-digit',
      hour12: false
    }).formatToParts(now);
    const hh = Number(parts.find((p) => p.type === 'hour')?.value ?? 0);
    const mm = Number(parts.find((p) => p.type === 'minute')?.value ?? 0);
    currentMin = hh * 60 + mm;
  } catch {
    currentMin = now.getUTCHours() * 60 + now.getUTCMinutes();
  }

  if (startMin <= endMin) {
    return currentMin >= startMin && currentMin <= endMin;
  }
  // Overnight shift (e.g., 22:00 to 06:00)
  return currentMin >= startMin || currentMin <= endMin;
}

function parseHhMm(str) {
  const match = /^(\d{1,2}):(\d{2})$/.exec(String(str).trim());
  if (!match) return null;
  const hh = Number(match[1]);
  const mm = Number(match[2]);
  if (hh < 0 || hh > 23 || mm < 0 || mm > 59) return null;
  return hh * 60 + mm;
}

/**
 * Evaluates Whitelist / Blacklist & Group filters for an incoming JID.
 */
export function shouldProcessContact(filters = {}, jid) {
  if (!jid || isStatusBroadcast(jid)) {
    return { allowed: false, reason: 'STATUS_BROADCAST_IGNORED' };
  }

  const group = isGroupJid(jid);
  if (group) {
    if (!filters.replyInGroups) {
      return { allowed: false, reason: 'GROUPS_DISABLED' };
    }
    const blockedGroups = new Set((filters.blockedGroups || []).map((g) => String(g).trim()));
    if (blockedGroups.has(jid)) {
      return { allowed: false, reason: 'GROUP_BLACKLISTED' };
    }
    const allowedGroups = (filters.allowedGroups || []).map((g) => String(g).trim()).filter(Boolean);
    if (allowedGroups.length > 0 && !allowedGroups.includes(jid)) {
      return { allowed: false, reason: 'GROUP_NOT_WHITELISTED' };
    }
    return { allowed: true, reason: 'GROUP_ALLOWED' };
  }

  const phone = extractPhoneFromJid(jid);
  const mode = (filters.mode || 'blacklist').toLowerCase(); // 'all' | 'whitelist' | 'blacklist'
  const whitelist = new Set((filters.whitelist || []).map(normalizePhoneDigits).filter(Boolean));
  const blacklist = new Set((filters.blacklist || []).map(normalizePhoneDigits).filter(Boolean));

  if (mode === 'whitelist') {
    if (!whitelist.has(phone)) {
      return { allowed: false, reason: 'NOT_IN_WHITELIST' };
    }
    return { allowed: true, reason: 'WHITELISTED' };
  }

  if (mode === 'blacklist' && blacklist.has(phone)) {
    return { allowed: false, reason: 'BLACKLISTED' };
  }

  return { allowed: true, reason: 'ALLOWED' };
}

/**
 * Evaluates enabled Smart Rules in priority order (lowest number = highest priority).
 * Supported rule types: exact, keyword, regex, welcome, away.
 */
export function matchSmartRule(rules = [], messageText = '', context = {}) {
  const { isFirstInteraction = false, withinWorkingHours = true } = context;
  const cleanText = String(messageText || '').trim();
  const lowerText = cleanText.toLowerCase();

  const sorted = [...rules]
    .filter((r) => r && r.enabled !== false && r.replyText && String(r.replyText).trim())
    .sort((a, b) => (a.priority ?? 100) - (b.priority ?? 100));

  // 1. Check Away rules first if outside working hours
  if (!withinWorkingHours) {
    const awayRule = sorted.find((r) => String(r.type).toLowerCase() === 'away');
    if (awayRule) return awayRule;
  }

  // 2. Check Welcome rule if this is the contact's first message
  if (isFirstInteraction) {
    const welcomeRule = sorted.find((r) => String(r.type).toLowerCase() === 'welcome');
    if (welcomeRule) return welcomeRule;
  }

  // 3. Check exact / keyword / regex rules in priority order
  for (const rule of sorted) {
    const type = String(rule.type || '').toLowerCase();
    const pattern = String(rule.pattern || '').trim();
    if (!pattern) continue;

    if (type === 'exact') {
      if (lowerText === pattern.toLowerCase()) return rule;
    } else if (type === 'keyword') {
      const keywords = pattern
        .split(',')
        .map((k) => k.trim().toLowerCase())
        .filter(Boolean);
      if (keywords.some((kw) => lowerText.includes(kw))) return rule;
    } else if (type === 'regex') {
      try {
        const re = new RegExp(pattern, 'i');
        if (re.test(cleanText)) return rule;
      } catch {
        // Ignore invalid user regex safely
      }
    }
  }

  return null;
}
