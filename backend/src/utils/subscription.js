const { ensureUserSubscription } = require('../db');
const { sendError } = require('./response');

const FREE_MAX_PONDS = 2;

const SUBSCRIPTION_PACKAGES = [
  {
    code: 'free',
    name: 'Paket Free',
    price: 0,
    duration_days: null,
    description: 'Gratis selamanya hingga 2 kolam + uji coba fitur lengkap 2 bulan awal.',
    features: [
      'Maksimal 2 kolam budidaya',
      'Pencatatan biaya, pakan, sampling & kematian',
      'Manajemen siklus & mode offline sinkronisasi',
      'Bonus uji coba Chatbot & Laporan Lengkap 2 bulan pertama',
    ],
  },
  {
    code: 'premium_monthly',
    name: 'Premium Bulanan',
    price: 49000,
    duration_days: 30,
    description: 'Tanpa batas kolam, Chatbot otomatis + WhatsApp, Laporan & Ekspor lengkap.',
    features: [
      'Kelola kolam tanpa batas',
      'Chatbot pencatatan otomatis dalam aplikasi',
      'Laporan lengkap, PDF/Excel & cetak',
      'Analisis & perbandingan kinerja antarkolam/siklus',
    ],
  },
  {
    code: 'premium_yearly',
    name: 'Premium Tahunan',
    price: 490000,
    duration_days: 365,
    description: 'Hemat 2 bulan langganan untuk budidaya multi-lokasi skala penuh.',
    features: [
      'Semua fitur Premium Bulanan',
      'Hemat Rp 98.000 per tahun',
      'Prioritas sinkronisasi & analisis multi-siklus',
    ],
  },
];

function getUserPondCount(db, userId) {
  const row = db
    .prepare(
      `SELECT COUNT(*) AS cnt
       FROM ponds p
       JOIN locations l ON l.id = p.location_id
       WHERE l.user_id = ?`
    )
    .get(Number(userId));
  return Number(row?.cnt || 0);
}

function getUserSubscriptionSummary(db, userId, nowDate = new Date()) {
  const sub = ensureUserSubscription(db, userId);
  const nowMs = nowDate.getTime();
  const trialEndMs = Date.parse(sub.trial_ends_at);
  const premiumExpMs = sub.premium_expires_at ? Date.parse(sub.premium_expires_at) : null;

  let plan = sub.plan || 'free';
  let status = sub.status || 'active';

  // Auto-downgrade expired premium plans
  if (plan === 'premium' && premiumExpMs !== null && Number.isFinite(premiumExpMs) && nowMs > premiumExpMs) {
    plan = 'free';
    status = 'active';
    db.prepare(
      `UPDATE subscriptions
       SET plan = 'free', status = 'active', updated_at = CURRENT_TIMESTAMP
       WHERE user_id = ?`
    ).run(Number(userId));
  }

  const inTrial = plan === 'free' && Number.isFinite(trialEndMs) && nowMs <= trialEndMs;
  const trialDaysRemaining = Number.isFinite(trialEndMs)
    ? Math.max(0, Math.ceil((trialEndMs - nowMs) / (24 * 60 * 60 * 1000)))
    : 0;

  const isPremium = plan === 'premium';
  const hasTrialOrPremium = isPremium || inTrial;
  const pondsUsed = getUserPondCount(db, userId);
  const maxPonds = isPremium ? null : FREE_MAX_PONDS;

  const effectiveTier = isPremium ? 'premium' : inTrial ? 'trial' : 'free';

  return {
    plan,
    effective_tier: effectiveTier,
    status,
    in_trial: inTrial,
    trial_started_at: sub.trial_started_at,
    trial_ends_at: sub.trial_ends_at,
    trial_days_remaining: trialDaysRemaining,
    premium_started_at: sub.premium_started_at,
    premium_expires_at: sub.premium_expires_at,
    ponds_used: pondsUsed,
    max_ponds: maxPonds,
    entitlements: {
      can_create_pond: maxPonds === null || pondsUsed < maxPonds,
      can_use_chatbot: hasTrialOrPremium,
      can_use_full_reports: hasTrialOrPremium,
      can_export_reports: hasTrialOrPremium,
      can_compare_cycles: hasTrialOrPremium,
    },
  };
}

function enforcePremiumFeature(db, res, userId, featureKey, errorMessage) {
  const summary = getUserSubscriptionSummary(db, userId);
  if (!summary.entitlements[featureKey]) {
    sendError(res, errorMessage, 403, {
      subscription: [errorMessage],
      code: ['PREMIUM_REQUIRED'],
    });
    return { allowed: false, summary };
  }
  return { allowed: true, summary };
}

module.exports = {
  FREE_MAX_PONDS,
  SUBSCRIPTION_PACKAGES,
  getUserPondCount,
  getUserSubscriptionSummary,
  enforcePremiumFeature,
};
