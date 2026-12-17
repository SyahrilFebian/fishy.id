const express = require('express');
const { sendSuccess } = require('../utils/response');
const { buildScopeFilters } = require('../utils/ownership');
const { queryCycleMetrics, round2 } = require('../utils/metrics');

function createDashboardRouter(db) {
  const router = express.Router();

  router.get('/summary', (req, res) => {
    const userId = req.user.id;
    const totalLocations = db
      .prepare('SELECT COUNT(*) AS cnt FROM locations WHERE user_id = ?')
      .get(userId).cnt;

    const pondWhere = ['l.user_id = ?'];
    const pondParams = [userId];
    if (req.query.location_id) {
      pondWhere.push('p.location_id = ?');
      pondParams.push(Number(req.query.location_id));
    }
    if (req.query.pond_id) {
      pondWhere.push('p.id = ?');
      pondParams.push(Number(req.query.pond_id));
    }
    const totalPonds = db
      .prepare(
        `SELECT COUNT(*) AS cnt FROM ponds p
         JOIN locations l ON l.id = p.location_id
         WHERE ${pondWhere.join(' AND ')}`
      )
      .get(...pondParams).cnt;

    const cycleScope = buildScopeFilters(userId, req.query);
    const activeCycles = db
      .prepare(
        `SELECT COUNT(*) AS cnt FROM cycles c
         JOIN ponds p ON p.id = c.pond_id
         JOIN locations l ON l.id = p.location_id
         WHERE ${cycleScope.whereSql} AND c.status = 'active'`
      )
      .get(...cycleScope.params).cnt;

    const pondPerformances = queryCycleMetrics(db, userId, req.query);

    let totalCost = 0;
    let totalRevenue = 0;
    let totalSalesRevenue = 0;
    let totalHarvestKg = 0;

    for (const item of pondPerformances) {
      totalCost += item.total_cost;
      totalRevenue += item.total_revenue;
      totalSalesRevenue += item.total_sales_revenue;
      totalHarvestKg += item.total_harvest_kg;
    }

    const averageHppPerKg = totalHarvestKg > 0 ? round2(totalCost / totalHarvestKg) : null;

    // Cost breakdown by category
    const costScope = buildScopeFilters(userId, req.query, 'pc.cost_date');
    const costByCategory = db
      .prepare(
        `SELECT pc.category, COALESCE(SUM(pc.total_amount), 0) AS total_amount
         FROM production_costs pc
         JOIN cycles c ON c.id = pc.cycle_id
         JOIN ponds p ON p.id = c.pond_id
         JOIN locations l ON l.id = p.location_id
         WHERE ${costScope.whereSql}
         GROUP BY pc.category
         ORDER BY total_amount DESC`
      )
      .all(...costScope.params)
      .map((r) => ({ category: r.category, total_amount: round2(r.total_amount) }));

    // Growth chart series from samplings
    const sampScope = buildScopeFilters(userId, req.query, 's.sampling_date');
    const growthSeries = db
      .prepare(
        `SELECT s.sampling_date, s.avg_weight_gram, s.avg_length_cm, c.cycle_code, p.name AS pond_name
         FROM samplings s
         JOIN cycles c ON c.id = s.cycle_id
         JOIN ponds p ON p.id = c.pond_id
         JOIN locations l ON l.id = p.location_id
         WHERE ${sampScope.whereSql}
         ORDER BY s.sampling_date ASC, s.id ASC`
      )
      .all(...sampScope.params);

    return sendSuccess(res, 'Ringkasan dashboard berhasil dimuat', {
      total_locations: totalLocations,
      total_ponds: totalPonds,
      active_cycles: activeCycles,
      total_cost: round2(totalCost),
      total_revenue: round2(totalRevenue),
      total_sales_revenue: round2(totalSalesRevenue),
      total_harvest_kg: round2(totalHarvestKg),
      average_hpp_per_kg: averageHppPerKg,
      net_profit: round2(totalRevenue - totalCost),
      cost_by_category: costByCategory,
      growth_series: growthSeries,
      pond_performances: pondPerformances,
    });
  });

  return router;
}

module.exports = createDashboardRouter;
