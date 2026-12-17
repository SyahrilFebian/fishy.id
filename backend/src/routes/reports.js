const express = require('express');
const { sendSuccess } = require('../utils/response');
const { buildScopeFilters } = require('../utils/ownership');
const { queryCycleMetrics } = require('../utils/metrics');
const { enforcePremiumFeature } = require('../utils/subscription');

function createReportsRouter(db) {
  const router = express.Router();

  router.get('/', (req, res) => {
    const userId = req.user.id;
    const type = String(req.query.type || 'all');

    if (type !== 'basic') {
      const check = enforcePremiumFeature(
        db,
        res,
        userId,
        'can_use_full_reports',
        'Laporan budidaya lengkap, ekspor PDF/Excel, dan analisis perbandingan memerlukan Paket Premium.'
      );
      if (!check.allowed) return;
    }

    const costScope = buildScopeFilters(userId, req.query, 'pc.cost_date');
    let costCatSql = '';
    if (req.query.category) {
      costCatSql = ' AND pc.category = ?';
      costScope.params.push(String(req.query.category));
    }
    const costs = db
      .prepare(
        `SELECT pc.id, pc.cost_date, pc.category, pc.item_name, pc.quantity, pc.unit,
                pc.unit_price, pc.total_amount, pc.notes, c.cycle_code, p.name AS pond_name, l.name AS location_name
         FROM production_costs pc
         JOIN cycles c ON c.id = pc.cycle_id
         JOIN ponds p ON p.id = c.pond_id
         JOIN locations l ON l.id = p.location_id
         WHERE ${costScope.whereSql}${costCatSql}
         ORDER BY pc.cost_date DESC, pc.id DESC`
      )
      .all(...costScope.params);

    const feedScope = buildScopeFilters(userId, req.query, 'f.feed_date');
    const feedings = db
      .prepare(
        `SELECT f.id, f.feed_date, f.feed_time, f.feed_type, f.feed_kg, f.notes,
                c.cycle_code, p.name AS pond_name, l.name AS location_name
         FROM feedings f
         JOIN cycles c ON c.id = f.cycle_id
         JOIN ponds p ON p.id = c.pond_id
         JOIN locations l ON l.id = p.location_id
         WHERE ${feedScope.whereSql}
         ORDER BY f.feed_date DESC, f.feed_time DESC`
      )
      .all(...feedScope.params);

    const sampScope = buildScopeFilters(userId, req.query, 's.sampling_date');
    const samplings = db
      .prepare(
        `SELECT s.id, s.sampling_date, s.sample_count, s.avg_weight_gram, s.avg_length_cm, s.notes,
                c.cycle_code, p.name AS pond_name, l.name AS location_name
         FROM samplings s
         JOIN cycles c ON c.id = s.cycle_id
         JOIN ponds p ON p.id = c.pond_id
         JOIN locations l ON l.id = p.location_id
         WHERE ${sampScope.whereSql}
         ORDER BY s.sampling_date ASC`
      )
      .all(...sampScope.params);

    const mortScope = buildScopeFilters(userId, req.query, 'm.mortality_date');
    const mortalities = db
      .prepare(
        `SELECT m.id, m.mortality_date, m.dead_count, m.cause, m.notes,
                c.cycle_code, p.name AS pond_name, l.name AS location_name
         FROM mortalities m
         JOIN cycles c ON c.id = m.cycle_id
         JOIN ponds p ON p.id = c.pond_id
         JOIN locations l ON l.id = p.location_id
         WHERE ${mortScope.whereSql}
         ORDER BY m.mortality_date DESC`
      )
      .all(...mortScope.params);

    const harvScope = buildScopeFilters(userId, req.query, 'h.harvest_date');
    const harvests = db
      .prepare(
        `SELECT h.id, h.harvest_date, h.fish_count, h.total_weight_kg, h.price_per_kg,
                h.total_revenue, h.notes, c.cycle_code, p.name AS pond_name, l.name AS location_name
         FROM harvests h
         JOIN cycles c ON c.id = h.cycle_id
         JOIN ponds p ON p.id = c.pond_id
         JOIN locations l ON l.id = p.location_id
         WHERE ${harvScope.whereSql}
         ORDER BY h.harvest_date DESC`
      )
      .all(...harvScope.params);

    const saleScope = buildScopeFilters(userId, req.query, 's.sale_date');
    const sales = db
      .prepare(
        `SELECT s.id, s.sale_date, s.buyer_name, s.fish_count, s.weight_kg, s.price_per_kg,
                s.total_payment, s.notes, c.cycle_code, p.name AS pond_name, l.name AS location_name
         FROM sales s
         JOIN cycles c ON c.id = s.cycle_id
         JOIN ponds p ON p.id = c.pond_id
         JOIN locations l ON l.id = p.location_id
         WHERE ${saleScope.whereSql}
         ORDER BY s.sale_date DESC`
      )
      .all(...saleScope.params);

    const comparisons = queryCycleMetrics(db, userId, req.query);

    return sendSuccess(res, 'Laporan evaluasi kinerja berhasil dimuat', {
      report_type: type,
      generated_at: new Date().toISOString(),
      comparisons,
      costs,
      feedings,
      samplings,
      mortalities,
      harvests,
      sales,
    });
  });

  return router;
}

module.exports = createReportsRouter;
