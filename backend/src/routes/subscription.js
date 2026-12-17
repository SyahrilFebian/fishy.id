const express = require('express');
const { sendSuccess, sendValidationError } = require('../utils/response');
const { SUBSCRIPTION_PACKAGES, getUserSubscriptionSummary } = require('../utils/subscription');

function createSubscriptionRouter(db) {
  const router = express.Router();

  router.get('/', (req, res) => {
    const summary = getUserSubscriptionSummary(db, req.user.id);
    const transactions = db
      .prepare(
        `SELECT id, plan_code, amount, status, notes, created_at
         FROM subscription_transactions
         WHERE user_id = ?
         ORDER BY id DESC
         LIMIT 20`
      )
      .all(req.user.id);

    return sendSuccess(res, 'Informasi paket langganan berhasil dimuat', {
      subscription: summary,
      packages: SUBSCRIPTION_PACKAGES,
      transactions,
    });
  });

  router.post('/upgrade', (req, res) => {
    const planCode = String(req.body?.plan_code || 'premium_monthly');
    const selectedPkg = SUBSCRIPTION_PACKAGES.find(
      (p) => p.code === planCode && p.code !== 'free'
    );
    if (!selectedPkg) {
      return sendValidationError(res, {
        plan_code: ['Pilih paket premium_monthly atau premium_yearly'],
      });
    }

    const now = new Date();
    const expires = new Date(now.getTime() + selectedPkg.duration_days * 24 * 60 * 60 * 1000);

    db.exec('BEGIN;');
    try {
      db.prepare(
        `UPDATE subscriptions
         SET plan = 'premium',
             status = 'active',
             premium_started_at = ?,
             premium_expires_at = ?,
             updated_at = CURRENT_TIMESTAMP
         WHERE user_id = ?`
      ).run(now.toISOString(), expires.toISOString(), req.user.id);

      db.prepare(
        `INSERT INTO subscription_transactions (user_id, plan_code, amount, status, notes)
         VALUES (?, ?, ?, 'paid', ?)`
      ).run(
        req.user.id,
        selectedPkg.code,
        selectedPkg.price,
        `Aktivasi ${selectedPkg.name} via Fishy.id`
      );
      db.exec('COMMIT;');
    } catch (err) {
      db.exec('ROLLBACK;');
      throw err;
    }

    const summary = getUserSubscriptionSummary(db, req.user.id);
    return sendSuccess(res, `Berhasil upgrade ke ${selectedPkg.name}`, summary);
  });

  router.post('/downgrade', (req, res) => {
    db.prepare(
      `UPDATE subscriptions
       SET plan = 'free',
           status = 'active',
           premium_started_at = NULL,
           premium_expires_at = NULL,
           updated_at = CURRENT_TIMESTAMP
       WHERE user_id = ?`
    ).run(req.user.id);

    const summary = getUserSubscriptionSummary(db, req.user.id);
    return sendSuccess(res, 'Paket diubah ke Free', summary);
  });

  return router;
}

module.exports = createSubscriptionRouter;
