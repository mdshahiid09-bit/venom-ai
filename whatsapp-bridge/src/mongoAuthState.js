import { BufferJSON, initAuthCreds, proto } from 'baileys';
import { COLLECTIONS } from './db.js';

/**
 * MongoDB-backed Baileys v7 AuthenticationState so WhatsApp multi-device sessions
 * survive Render Free container restarts without requiring re-pairing.
 */
export async function useMongoAuthState(db, accountId) {
  const collection = db.collection(COLLECTIONS.AUTH_STATE);

  const writeData = async (key, data) => {
    const serialized = JSON.stringify(data, BufferJSON.replacer);
    await collection.updateOne(
      { accountId, key },
      { $set: { accountId, key, value: serialized, updatedAt: new Date() } },
      { upsert: true }
    );
  };

  const readData = async (key) => {
    const doc = await collection.findOne({ accountId, key });
    if (!doc || !doc.value) return null;
    try {
      return JSON.parse(doc.value, BufferJSON.reviver);
    } catch {
      return null;
    }
  };

  const creds = (await readData('creds')) || initAuthCreds();

  return {
    state: {
      creds,
      keys: {
        get: async (type, ids) => {
          const data = {};
          if (!ids || ids.length === 0) return data;
          const dbKeys = ids.map((id) => `${type}-${id}`);
          const docs = await collection
            .find({ accountId, key: { $in: dbKeys } })
            .toArray();

          const byKey = new Map(docs.map((d) => [d.key, d.value]));
          for (const id of ids) {
            const raw = byKey.get(`${type}-${id}`);
            if (!raw) continue;
            try {
              let value = JSON.parse(raw, BufferJSON.reviver);
              if (type === 'app-state-sync-key' && value && proto?.Message?.AppStateSyncKeyData?.fromObject) {
                value = proto.Message.AppStateSyncKeyData.fromObject(value);
              }
              data[id] = value;
            } catch {
              // Skip corrupted key entry safely
            }
          }
          return data;
        },
        set: async (data) => {
          const ops = [];
          for (const category of Object.keys(data)) {
            for (const id of Object.keys(data[category])) {
              const value = data[category][id];
              const key = `${category}-${id}`;
              if (value) {
                ops.push({
                  updateOne: {
                    filter: { accountId, key },
                    update: {
                      $set: {
                        accountId,
                        key,
                        value: JSON.stringify(value, BufferJSON.replacer),
                        updatedAt: new Date()
                      }
                    },
                    upsert: true
                  }
                });
              } else {
                ops.push({
                  deleteOne: {
                    filter: { accountId, key }
                  }
                });
              }
            }
          }
          if (ops.length > 0) {
            await collection.bulkWrite(ops, { ordered: false });
          }
        },
        clear: async () => {
          await collection.deleteMany({ accountId, key: { $ne: 'creds' } });
        }
      }
    },
    saveCreds: async () => {
      await writeData('creds', creds);
    },
    clearState: async () => {
      await clearMongoAuthState(db, accountId);
    }
  };
}

export async function clearMongoAuthState(db, accountId) {
  await db.collection(COLLECTIONS.AUTH_STATE).deleteMany({ accountId });
}
