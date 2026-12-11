import test from 'node:test';
import assert from 'node:assert/strict';

import {
  extractPhoneFromJid,
  isGroupJid,
  isWithinWorkingHours,
  matchSmartRule,
  normalizePhoneDigits,
  shouldProcessContact,
  toWhatsAppJid
} from '../src/rulesEngine.js';
import { AntiBanGuard } from '../src/antiBan.js';
import { buildSystemPrompt, extractQuickMemoryFacts } from '../src/aiClient.js';
import { DEFAULT_GLOBAL_CONFIG, isFeatureGloballyEnabled } from '../src/configDefaults.js';

test('Phone & JID normalization handles Indian and international formats', () => {
  assert.equal(normalizePhoneDigits('+91 98765-43210'), '919876543210');
  assert.equal(toWhatsAppJid('+91 98765 43210'), '919876543210@s.whatsapp.net');
  assert.equal(extractPhoneFromJid('919876543210:12@s.whatsapp.net'), '919876543210');
  assert.equal(isGroupJid('120363041234567890@g.us'), true);
  assert.equal(isGroupJid('919876543210@s.whatsapp.net'), false);
});

test('Smart Rules Engine evaluates away, welcome, exact, keyword, and regex in priority order', () => {
  const rules = [
    { ruleId: 'r1', type: 'keyword', pattern: 'price, rate', replyText: 'Price list here', priority: 20, enabled: true },
    { ruleId: 'r2', type: 'exact', pattern: 'hi', replyText: 'Hello exact!', priority: 10, enabled: true },
    { ruleId: 'r3', type: 'regex', pattern: 'order\\s*#\\d+', replyText: 'Checking order', priority: 15, enabled: true },
    { ruleId: 'r4', type: 'welcome', pattern: '', replyText: 'Welcome first time!', priority: 5, enabled: true },
    { ruleId: 'r5', type: 'away', pattern: '', replyText: 'Currently away', priority: 1, enabled: true }
  ];

  // Away takes precedence outside working hours
  const awayMatch = matchSmartRule(rules, 'hi', { isFirstInteraction: true, withinWorkingHours: false });
  assert.equal(awayMatch?.ruleId, 'r5');

  // Welcome triggers for first-ever interaction during working hours
  const welcomeMatch = matchSmartRule(rules, 'hi', { isFirstInteraction: true, withinWorkingHours: true });
  assert.equal(welcomeMatch?.ruleId, 'r4');

  // Exact match
  const exactMatch = matchSmartRule(rules, 'HI', { isFirstInteraction: false, withinWorkingHours: true });
  assert.equal(exactMatch?.ruleId, 'r2');

  // Regex match
  const regexMatch = matchSmartRule(rules, 'Please check Order #4521', { isFirstInteraction: false, withinWorkingHours: true });
  assert.equal(regexMatch?.ruleId, 'r3');

  // Keyword match
  const kwMatch = matchSmartRule(rules, 'What is the rate today?', { isFirstInteraction: false, withinWorkingHours: true });
  assert.equal(kwMatch?.ruleId, 'r1');

  // No match falls through to AI
  const none = matchSmartRule(rules, 'How is the weather?', { isFirstInteraction: false, withinWorkingHours: true });
  assert.equal(none, null);
});

test('Contact Whitelist, Blacklist, and Group filters work strictly', () => {
  const blacklistFilter = { mode: 'blacklist', blacklist: ['+91 99999 00000'], replyInGroups: false };
  assert.equal(shouldProcessContact(blacklistFilter, '919999900000@s.whatsapp.net').allowed, false);
  assert.equal(shouldProcessContact(blacklistFilter, '918888800000@s.whatsapp.net').allowed, true);
  assert.equal(shouldProcessContact(blacklistFilter, '12036304@g.us').allowed, false);
  assert.equal(shouldProcessContact(blacklistFilter, 'status@broadcast').allowed, false);

  const whitelistFilter = { mode: 'whitelist', whitelist: ['918888800000'], replyInGroups: true, allowedGroups: ['12036304@g.us'] };
  assert.equal(shouldProcessContact(whitelistFilter, '918888800000@s.whatsapp.net').allowed, true);
  assert.equal(shouldProcessContact(whitelistFilter, '917777700000@s.whatsapp.net').allowed, false);
  assert.equal(shouldProcessContact(whitelistFilter, '12036304@g.us').allowed, true);
  assert.equal(shouldProcessContact(whitelistFilter, '99999999@g.us').allowed, false);
});

test('Working hours evaluator handles enabled/disabled states cleanly', () => {
  assert.equal(isWithinWorkingHours({ workingHoursEnabled: false }), true);
  // 12:00 UTC is within 09:00..21:00 UTC
  const noonUtc = new Date('2026-12-11T12:00:00Z');
  assert.equal(
    isWithinWorkingHours({
      workingHoursEnabled: true,
      workingHoursStart: '09:00',
      workingHoursEnd: '21:00',
      timezone: 'UTC'
    }, noonUtc),
    true
  );
  // 23:30 UTC is outside 09:00..21:00 UTC
  const lateUtc = new Date('2026-12-11T23:30:00Z');
  assert.equal(
    isWithinWorkingHours({
      workingHoursEnabled: true,
      workingHoursStart: '09:00',
      workingHoursEnd: '21:00',
      timezone: 'UTC'
    }, lateUtc),
    false
  );
});

test('AntiBanGuard enforces per-minute, per-day, and per-contact cooldown limits', () => {
  const guard = new AntiBanGuard();
  const t0 = 1_700_000_000_000;
  const limits = { maxPerMinute: 2, maxPerDay: 5, cooldownSeconds: 10 };

  assert.equal(guard.canSend('acc1', 'u1@s.whatsapp.net', limits, t0).allowed, true);
  guard.recordSend('acc1', 'u1@s.whatsapp.net', t0);

  // Cooldown active for same contact within 10s
  const cooldownRes = guard.canSend('acc1', 'u1@s.whatsapp.net', limits, t0 + 3000);
  assert.equal(cooldownRes.allowed, false);
  assert.equal(cooldownRes.reason, 'CONTACT_COOLDOWN');

  // Different contact allowed
  assert.equal(guard.canSend('acc1', 'u2@s.whatsapp.net', limits, t0 + 3000).allowed, true);
  guard.recordSend('acc1', 'u2@s.whatsapp.net', t0 + 3000);

  // Third message in same minute blocked by RATE_LIMIT_MINUTE
  const minRes = guard.canSend('acc1', 'u3@s.whatsapp.net', limits, t0 + 4000);
  assert.equal(minRes.allowed, false);
  assert.equal(minRes.reason, 'RATE_LIMIT_MINUTE');

  const health = guard.getHealth('acc1', limits, t0 + 4000);
  assert.equal(health.sentLastMinute, 2);
  assert.equal(health.throttledEvents, 1);
  assert.ok(health.score >= 0 && health.score <= 100);
});

test('Quick memory extraction & system prompt builder preserve contact memory', () => {
  const facts = extractQuickMemoryFacts('Hi, my name is Rahul Kumar and my email is rahul@example.com, budget is 5000');
  assert.ok(facts.some((f) => f.includes('Rahul Kumar')));
  assert.ok(facts.some((f) => f.includes('rahul@example.com')));
  assert.ok(facts.some((f) => f.includes('5000')));

  const prompt = buildSystemPrompt(
    { systemPrompt: 'Be concise.', tone: 'Warm', language: 'Hinglish' },
    { name: 'Rahul', pinnedNotes: ['VIP client'], facts }
  );
  assert.ok(prompt.includes('VIP client'));
  assert.ok(prompt.includes('Rahul'));
});

test('Real-time Admin Panel global toggles & kill-switch enforce immediately', () => {
  assert.equal(isFeatureGloballyEnabled(DEFAULT_GLOBAL_CONFIG, 'aiAutoReply'), true);

  const disabledAi = {
    ...DEFAULT_GLOBAL_CONFIG,
    featureToggles: { ...DEFAULT_GLOBAL_CONFIG.featureToggles, aiAutoReply: false }
  };
  assert.equal(isFeatureGloballyEnabled(disabledAi, 'aiAutoReply'), false);
  assert.equal(isFeatureGloballyEnabled(disabledAi, 'smartRules'), true);

  const killed = { ...DEFAULT_GLOBAL_CONFIG, killSwitch: true };
  assert.equal(isFeatureGloballyEnabled(killed, 'smartRules'), false);
  assert.equal(isFeatureGloballyEnabled(killed, 'pairingEnabled'), false);
});
