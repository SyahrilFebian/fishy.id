const { buildScopeFilters } = require('./ownership');

function round2(value) {
  return Number((Number(value) || 0).toFixed(2));
}

/**
 * Computes aggregated production, cost, mortality, harvest, sales, and profit metrics per cycle.
 */
function queryCycleMetrics(db, userId, query = {}, specificCycleIds = null) {
  const { whereSql, params } = buildScopeFilters(userId, query);
  let extraSql = '';
  if (Array.isArray(specificCycleIds) && specificCycleIds.length > 0) {
    const placeholders = specificCycleIds.map(() => '?').join(', ');
    extraSql = ` AND c.id IN (${placeholders})`;
    params.push(...specificCycleIds.map(Number));
  }

  const dateCost = buildDateSubclause('pc.cost_date', query);
  const dateFeed = buildDateSubclause('f.feed_date', query);
  const dateMort = buildDateSubclause('m.mortality_date', query);
  const dateHarv = buildDateSubclause('h.harvest_date', query);
  const dateSale = buildDateSubclause('s.sale_date', query);

  const sql = `
    SELECT c.id AS cycle_id, c.cycle_code, c.name AS cycle_name, c.start_date, c.end_date,
           c.initial_stock_count, c.initial_seed_weight_kg, c.status,
           p.id AS pond_id, p.code AS pond_code, p.name AS pond_name,
           l.id AS location_id, l.name AS location_name,
           COALESCE((SELECT SUM(pc.total_amount) FROM production_costs pc WHERE pc.cycle_id = c.id${dateCost.sql}), 0) AS total_cost,
           COALESCE((SELECT SUM(f.feed_kg) FROM feedings f WHERE f.cycle_id = c.id${dateFeed.sql}), 0) AS total_feed_kg,
           COALESCE((SELECT SUM(m.dead_count) FROM mortalities m WHERE m.cycle_id = c.id${dateMort.sql}), 0) AS total_mortality,
           COALESCE((SELECT SUM(h.total_weight_kg) FROM harvests h WHERE h.cycle_id = c.id${dateHarv.sql}), 0) AS total_harvest_kg,
           COALESCE((SELECT SUM(h.fish_count) FROM harvests h WHERE h.cycle_id = c.id${dateHarv.sql}), 0) AS total_harvest_fish,
           COALESCE((SELECT SUM(h.total_revenue) FROM harvests h WHERE h.cycle_id = c.id${dateHarv.sql}), 0) AS total_harvest_value,
           COALESCE((SELECT SUM(s.total_payment) FROM sales s WHERE s.cycle_id = c.id${dateSale.sql}), 0) AS total_sales_revenue,
           COALESCE((SELECT SUM(s.weight_kg) FROM sales s WHERE s.cycle_id = c.id${dateSale.sql}), 0) AS total_sales_kg
    FROM cycles c
    JOIN ponds p ON p.id = c.pond_id
    JOIN locations l ON l.id = p.location_id
    WHERE ${whereSql}${extraSql}
    ORDER BY c.id DESC
  `;

  const allParams = [
    ...dateCost.params,
    ...dateFeed.params,
    ...dateMort.params,
    ...dateHarv.params,
    ...dateHarv.params,
    ...dateHarv.params,
    ...dateSale.params,
    ...dateSale.params,
    ...params,
  ];

  const rows = db.prepare(sql).all(...allParams);
  return rows.map((row) => {
    const totalCost = round2(row.total_cost);
    const totalFeedKg = round2(row.total_feed_kg);
    const totalMortality = Number(row.total_mortality) || 0;
    const totalHarvestKg = round2(row.total_harvest_kg);
    const totalHarvestValue = round2(row.total_harvest_value);
    const totalSalesRevenue = round2(row.total_sales_revenue);
    // Use actual recorded sales revenue when present, fallback to harvest value if sales not yet logged separately
    const effectiveRevenue = totalSalesRevenue > 0 ? totalSalesRevenue : totalHarvestValue;
    const hppPerKg = totalHarvestKg > 0 ? round2(totalCost / totalHarvestKg) : null;
    const weightGain = totalHarvestKg - (Number(row.initial_seed_weight_kg) || 0);
    const fcr = totalFeedKg > 0 && weightGain > 0 ? round2(totalFeedKg / weightGain) : null;
    const mortalityRatePct =
      row.initial_stock_count > 0 ? round2((totalMortality / row.initial_stock_count) * 100) : 0;
    const survivalRatePct =
      row.initial_stock_count > 0
        ? round2(Math.max(0, ((row.initial_stock_count - totalMortality) / row.initial_stock_count) * 100))
        : null;

    return {
      cycle_id: row.cycle_id,
      cycle_code: row.cycle_code,
      cycle_name: row.cycle_name || row.cycle_code,
      start_date: row.start_date,
      end_date: row.end_date,
      status: row.status,
      initial_stock_count: row.initial_stock_count,
      pond_id: row.pond_id,
      pond_code: row.pond_code,
      pond_name: row.pond_name,
      location_id: row.location_id,
      location_name: row.location_name,
      total_cost: totalCost,
      total_feed_kg: totalFeedKg,
      total_mortality: totalMortality,
      remaining_population: Math.max(0, row.initial_stock_count - totalMortality),
      mortality_rate_pct: mortalityRatePct,
      survival_rate_pct: survivalRatePct,
      total_harvest_kg: totalHarvestKg,
      total_harvest_fish: Number(row.total_harvest_fish) || 0,
      total_harvest_value: totalHarvestValue,
      total_sales_revenue: totalSalesRevenue,
      total_revenue: effectiveRevenue,
      estimated_profit: round2(effectiveRevenue - totalCost),
      hpp_per_kg: hppPerKg,
      fcr,
    };
  });
}

function buildDateSubclause(col, query) {
  let sql = '';
  const params = [];
  if (query.start_date) {
    sql += ` AND ${col} >= ?`;
    params.push(String(query.start_date));
  }
  if (query.end_date) {
    sql += ` AND ${col} <= ?`;
    params.push(String(query.end_date));
  }
  return { sql, params };
}

module.exports = {
  round2,
  queryCycleMetrics,
};
