import { COLLECTIONS, appendLog, getDb, getGlobalConfig, isFeatureGloballyEnabled } from './db.js';
import { sleep } from './antiBan.js';

/**
 * Background worker for scheduled single messages and safe bulk broadcasts.
 * Enforces real-time Admin Kill-Switch, global schedulerBroadcast toggle, and anti-ban delays.
 */
export class BroadcastScheduler {
  constructor(waManager, logger) {
    this.waManager = waManager;
    this.logger = logger;
    this.timer = null;
    this.running = false;
  }

  start(intervalMs = 15000) {
    if (this.timer) return;
    this.timer = setInterval(() => {
      this.tick().catch((err) => {
        this.logger?.error({ err: err.message }, 'Scheduler tick error');
      });
    }, intervalMs);
  }

  stop() {
    if (this.timer) {
      clearInterval(this.timer);
      this.timer = null;
    }
  }

  async tick() {
    if (this.running) return;
    this.running = true;

    try {
      const globalConfig = await getGlobalConfig();
      if (!isFeatureGloballyEnabled(globalConfig, 'schedulerBroadcast')) return;

      const db = getDb();
      const now = new Date();
      const dueJobs = await db
        .collection(COLLECTIONS.SCHEDULES)
        .find({
          status: 'PENDING',
          nextRunAt: { $lte: now }
        })
        .sort({ nextRunAt: 1 })
        .limit(5)
        .toArray();

      for (const job of dueJobs) {
        await this.executeJob(job);
      }
    } finally {
      this.running = false;
    }
  }

  async executeJob(job) {
    const db = getDb();
    const account = await db
      .collection(COLLECTIONS.ACCOUNTS)
      .findOne({ accountId: job.accountId });

    if (!account || account.paused || account.toggles?.schedulerEnabled === false) {
      return;
    }

    await db.collection(COLLECTIONS.SCHEDULES).updateOne(
      { scheduleId: job.scheduleId },
      { $set: { status: 'RUNNING', startedAt: new Date(), updatedAt: new Date() } }
    );

    const recipients = Array.isArray(job.recipients) ? job.recipients : [];
    const minDelaySec = Math.max(5, Number(job.minDelaySec ?? 12));
    const maxDelaySec = Math.max(minDelaySec, Number(job.maxDelaySec ?? 25));

    let sentCount = 0;
    let failedCount = 0;
    const errors = [];

    for (let i = 0; i < recipients.length; i += 1) {
      const globalConfig = await getGlobalConfig();
      if (!isFeatureGloballyEnabled(globalConfig, 'schedulerBroadcast')) {
        errors.push('Aborted by Owner Admin real-time toggle / Kill-Switch');
        break;
      }

      const recipient = recipients[i];
      try {
        await this.waManager.sendTextMessage(
          job.accountId,
          recipient,
          job.message,
          `SCHEDULE:${job.scheduleId}`,
          false
        );
        sentCount += 1;
      } catch (err) {
        failedCount += 1;
        errors.push(`${recipient}: ${err.message}`);
      }

      await db.collection(COLLECTIONS.SCHEDULES).updateOne(
        { scheduleId: job.scheduleId },
        { $set: { sentCount, failedCount, updatedAt: new Date() } }
      );

      if (i < recipients.length - 1) {
        const delayMs = Math.floor(
          (minDelaySec + Math.random() * (maxDelaySec - minDelaySec)) * 1000
        );
        await sleep(delayMs);
      }
    }

    const finalStatus = failedCount > 0 && sentCount === 0 ? 'FAILED' : 'COMPLETED';
    await db.collection(COLLECTIONS.SCHEDULES).updateOne(
      { scheduleId: job.scheduleId },
      {
        $set: {
          status: finalStatus,
          sentCount,
          failedCount,
          errors: errors.slice(0, 20),
          completedAt: new Date(),
          updatedAt: new Date()
        }
      }
    );

    await appendLog({
      accountId: job.accountId,
      level: finalStatus === 'FAILED' ? 'error' : 'info',
      event: 'SCHEDULE_FINISHED',
      detail: `Job ${job.scheduleId} finished: ${sentCount} sent, ${failedCount} failed`
    });
  }
}
