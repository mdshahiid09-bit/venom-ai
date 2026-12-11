import { MongoClient } from 'mongodb';

let client = null;
let dbInstance = null;

export const COLLECTIONS = {
  AUTH_STATE: 'wa_auth_state',
  ACCOUNTS: 'wa_accounts',
  RULES: 'wa_rules',
  MEMORIES: 'wa_contacts_memory',
  SCHEDULES: 'wa_schedules',
  LOGS: 'wa_logs',
  GLOBAL_CONFIG: 'wa_global_config'
};

export { DEFAULT_GLOBAL_CONFIG, isFeatureGloballyEnabled } from './configDefaults.js';
import { DEFAULT_GLOBAL_CONFIG } from './configDefaults.js';

export async function connectDatabase(uri, dbName, logger) {
  if (dbInstance) return dbInstance;
  if (!uri) {
    throw new Error('MONGODB_URI is required. Configure MongoDB Atlas Free M0 URI in environment variables.');
  }

  client = new MongoClient(uri, {
    maxPoolSize: 10,
    serverSelectionTimeoutMS: 10000,
    socketTimeoutMS: 45000
  });

  await client.connect();
  dbInstance = client.db(dbName || 'venom_whatsapp_bridge');
  await ensureIndexes(dbInstance, logger);
  await ensureGlobalConfig(dbInstance);
  logger?.info({ dbName: dbInstance.databaseName }, 'Connected to MongoDB Atlas');
  return dbInstance;
}

export function getDb() {
  if (!dbInstance) {
    throw new Error('Database not initialized. Call connectDatabase first.');
  }
  return dbInstance;
}

export function isDbConnected() {
  return Boolean(dbInstance && client);
}

async function ensureIndexes(db, logger) {
  try {
    await Promise.all([
      db.collection(COLLECTIONS.AUTH_STATE).createIndex({ accountId: 1, key: 1 }, { unique: true }),
      db.collection(COLLECTIONS.ACCOUNTS).createIndex({ accountId: 1 }, { unique: true }),
      db.collection(COLLECTIONS.ACCOUNTS).createIndex({ userId: 1 }),
      db.collection(COLLECTIONS.RULES).createIndex({ accountId: 1, priority: 1 }),
      db.collection(COLLECTIONS.MEMORIES).createIndex({ accountId: 1, jid: 1 }, { unique: true }),
      db.collection(COLLECTIONS.SCHEDULES).createIndex({ status: 1, nextRunAt: 1 }),
      db.collection(COLLECTIONS.LOGS).createIndex({ accountId: 1, createdAt: -1 }),
      // Auto-prune logs after 7 days to keep MongoDB Free M0 (512 MB) clean
      db.collection(COLLECTIONS.LOGS).createIndex({ createdAt: 1 }, { expireAfterSeconds: 7 * 24 * 60 * 60 })
    ]);
  } catch (err) {
    logger?.warn({ err: err.message }, 'Index creation warning (non-fatal)');
  }
}

async function ensureGlobalConfig(db) {
  const existing = await db.collection(COLLECTIONS.GLOBAL_CONFIG).findOne({ _id: 'global' });
  if (!existing) {
    await db.collection(COLLECTIONS.GLOBAL_CONFIG).insertOne({
      ...DEFAULT_GLOBAL_CONFIG,
      updatedAt: new Date()
    });
  } else if (!existing.featureToggles) {
    await db.collection(COLLECTIONS.GLOBAL_CONFIG).updateOne(
      { _id: 'global' },
      { $set: { featureToggles: DEFAULT_GLOBAL_CONFIG.featureToggles, updatedAt: new Date() } }
    );
  }
}

export async function getGlobalConfig() {
  const db = getDb();
  const doc = await db.collection(COLLECTIONS.GLOBAL_CONFIG).findOne({ _id: 'global' });
  if (!doc) return DEFAULT_GLOBAL_CONFIG;
  return {
    ...DEFAULT_GLOBAL_CONFIG,
    ...doc,
    featureToggles: {
      ...DEFAULT_GLOBAL_CONFIG.featureToggles,
      ...(doc.featureToggles || {})
    },
    planLimits: {
      ...DEFAULT_GLOBAL_CONFIG.planLimits,
      ...(doc.planLimits || {})
    },
    globalRateLimits: {
      ...DEFAULT_GLOBAL_CONFIG.globalRateLimits,
      ...(doc.globalRateLimits || {})
    }
  };
}

export async function appendLog(entry) {
  try {
    const db = getDb();
    await db.collection(COLLECTIONS.LOGS).insertOne({
      accountId: entry.accountId || 'system',
      level: entry.level || 'info',
      event: entry.event || 'EVENT',
      jid: entry.jid || null,
      detail: entry.detail || '',
      meta: entry.meta || {},
      createdAt: new Date()
    });
  } catch {
    // Logging must never crash message flow
  }
}

export async function closeDatabase() {
  if (client) {
    await client.close();
    client = null;
    dbInstance = null;
  }
}
