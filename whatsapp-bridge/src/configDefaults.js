export const DEFAULT_GLOBAL_CONFIG = {
  _id: 'global',
  killSwitch: false,
  featureToggles: {
    pairingEnabled: true,
    aiAutoReply: true,
    smartRules: true,
    contactMemory: true,
    humanHandover: true,
    schedulerBroadcast: true,
    crmTracking: true,
    liveVoiceAndTranscriptSend: true
  },
  planLimits: {
    FREE: 1,
    PRO: 3,
    MAX: 100
  },
  globalRateLimits: {
    maxPerMinute: 6,
    maxPerDay: 150,
    minDelaySec: 3,
    maxDelaySec: 8,
    defaultCooldownSec: 15
  }
};

export function isFeatureGloballyEnabled(globalConfig, featureKey) {
  if (!globalConfig) return true;
  if (globalConfig.killSwitch) return false;
  if (!globalConfig.featureToggles) return true;
  return globalConfig.featureToggles[featureKey] !== false;
}
