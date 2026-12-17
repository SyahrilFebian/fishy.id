const express = require('express');
const { sendSuccess, sendError, sendValidationError } = require('../utils/response');
const { findOwnedCycle, findOwnedCycleRecord, buildScopeFilters } = require('../utils/ownership');

function validateHarvest(db, userId, body) {
  const { cycle_id, harvest_date, fish_count, total_weight_kg, price_per_kg, buyer_name, notes } =
    body || {};
  const errors = {};
  if (!cycle_id || !findOwnedCycle(db, cycle_id, userId)) {
    errors.cycle_id = ['Siklus tidak ditemukan'];
  }
  if (!harvest_date) errors.harvest_date = ['Tanggal panen wajib diisi'];
  const fish = Number(fish_count ?? 0);
  if (!Number.isInteger(fish) || fish < 0) {
    errors.fish_count = ['Jumlah ikan panen harus bilangan bulat >= 0'];
  }
  const weight = Number(total_weight_kg);
  if (!Number.isFinite(weight) || weight <= 0) {
    errors.total_weight_kg = ['Berat panen harus > 0 kg'];
  }
  const price = Number(price_per_kg);
  if (!Number.isFinite(price) || price <= 0) {
    errors.price_per_kg = ['Harga per kg harus > 0'];
  }
  return {
    errors,
    values: {
      cycle_id: Number(cycle_id),
      harvest_date: String(harvest_date || ''),
      fish_count: fish,
      total_weight_kg: weight,
      price_per_kg: price,
      total_revenue: Number(((weight || 0) * (price || 0)).toFixed(2)),
      buyer_name: buyer_name ? String(buyer_name).trim() : null,
      notes: notes ? String(notes).trim() : null,
    },
  };
}

function getHarvestRow(db, id) {
  return db
    .prepare(
      `SELECT h.id, h.cycle_id, c.cycle_code, c.name AS cycle_name,
              p.id AS pond_id, p.name AS pond_name, p.location_id, l.name AS location_name,
              h.harvest_date, h.fish_count, h.total_weight_kg, h.price_per_kg,
              h.total_revenue, h.buyer_name, h.notes
       FROM harvests h
       JOIN cycles c ON c.id = h.cycle_id
       JOIN ponds p ON p.id = c.pond_id
       JOIN locations l ON l.id = p.location_id
       WHERE h.id = ?`
    )
    .get(Number(id));
}

function createHarvestsRouter(db) {
  const router = express.Router();

  router.get('/', (req, res) => {
    const { whereSql, params } = buildScopeFilters(req.user.id, req.query, 'h.harvest_date');
    const sql = `
      SELECT h.id, h.cycle_id, c.cycle_code, c.name AS cycle_name,
             p.id AS pond_id, p.name AS pond_name, p.location_id, l.name AS location_name,
             h.harvest_date, h.fish_count, h.total_weight_kg, h.price_per_kg,
             h.total_revenue, h.buyer_name, h.notes
      FROM harvests h
      JOIN cycles c ON c.id = h.cycle_id
      JOIN ponds p ON p.id = c.pond_id
      JOIN locations l ON l.id = p.location_id
      WHERE ${whereSql}
      ORDER BY h.harvest_date DESC, h.id DESC
    `;
    return sendSuccess(res, 'Riwayat hasil panen berhasil dimuat', db.prepare(sql).all(...params));
  });

  router.post('/', (req, res) => {
    const { errors, values } = validateHarvest(db, req.user.id, req.body);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    const result = db
      .prepare(
        `INSERT INTO harvests (cycle_id, harvest_date, fish_count, total_weight_kg, price_per_kg, total_revenue, buyer_name, notes)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        values.cycle_id,
        values.harvest_date,
        values.fish_count,
        values.total_weight_kg,
        values.price_per_kg,
        values.total_revenue,
        values.buyer_name,
        values.notes
      );

    return sendSuccess(res, 'Hasil panen berhasil dicatat', getHarvestRow(db, result.lastInsertRowid), 201);
  });

  router.put('/:id', (req, res) => {
    const owned = findOwnedCycleRecord(db, 'harvests', req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Data panen tidak ditemukan', 404);

    const { errors, values } = validateHarvest(db, req.user.id, req.body);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    db.prepare(
      `UPDATE harvests
       SET cycle_id = ?, harvest_date = ?, fish_count = ?, total_weight_kg = ?, price_per_kg = ?,
           total_revenue = ?, buyer_name = ?, notes = ?, updated_at = CURRENT_TIMESTAMP
       WHERE id = ?`
    ).run(
      values.cycle_id,
      values.harvest_date,
      values.fish_count,
      values.total_weight_kg,
      values.price_per_kg,
      values.total_revenue,
      values.buyer_name,
      values.notes,
      owned.id
    );

    return sendSuccess(res, 'Data panen berhasil diperbarui', getHarvestRow(db, owned.id));
  });

  router.delete('/:id', (req, res) => {
    const owned = findOwnedCycleRecord(db, 'harvests', req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Data panen tidak ditemukan', 404);
    db.prepare('DELETE FROM harvests WHERE id = ?').run(owned.id);
    return sendSuccess(res, 'Data panen berhasil dihapus', null);
  });

  return router;
}

module.exports = createHarvestsRouter;
