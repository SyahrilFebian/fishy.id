const express = require('express');
const { sendSuccess, sendError, sendValidationError } = require('../utils/response');
const { findOwnedCycle, findOwnedCycleRecord, buildScopeFilters } = require('../utils/ownership');

function validateMortality(db, userId, body) {
  const { cycle_id, mortality_date, dead_count, cause, notes } = body || {};
  const errors = {};
  if (!cycle_id || !findOwnedCycle(db, cycle_id, userId)) {
    errors.cycle_id = ['Siklus tidak ditemukan'];
  }
  if (!mortality_date) errors.mortality_date = ['Tanggal kematian wajib diisi'];
  const dead = Number(dead_count);
  if (!Number.isInteger(dead) || dead <= 0) {
    errors.dead_count = ['Jumlah ikan mati harus bilangan bulat > 0'];
  }
  return {
    errors,
    values: {
      cycle_id: Number(cycle_id),
      mortality_date: String(mortality_date || ''),
      dead_count: dead,
      cause: cause ? String(cause).trim() : null,
      notes: notes ? String(notes).trim() : null,
    },
  };
}

function getMortalityRow(db, id) {
  return db
    .prepare(
      `SELECT m.id, m.cycle_id, c.cycle_code, c.name AS cycle_name,
              p.id AS pond_id, p.name AS pond_name, p.location_id, l.name AS location_name,
              m.mortality_date, m.dead_count, m.cause, m.notes, m.client_uuid, m.version
       FROM mortalities m
       JOIN cycles c ON c.id = m.cycle_id
       JOIN ponds p ON p.id = c.pond_id
       JOIN locations l ON l.id = p.location_id
       WHERE m.id = ?`
    )
    .get(Number(id));
}

function createMortalitiesRouter(db) {
  const router = express.Router();

  router.get('/', (req, res) => {
    const { whereSql, params } = buildScopeFilters(req.user.id, req.query, 'm.mortality_date');
    let extra = '';
    if (req.query.search && String(req.query.search).trim() !== '') {
      extra += ' AND (LOWER(COALESCE(m.cause, \'\')) LIKE ? OR LOWER(COALESCE(m.notes, \'\')) LIKE ?)';
      const term = `%${String(req.query.search).trim().toLowerCase()}%`;
      params.push(term, term);
    }

    const sql = `
      SELECT m.id, m.cycle_id, c.cycle_code, c.name AS cycle_name,
             p.id AS pond_id, p.name AS pond_name, p.location_id, l.name AS location_name,
             m.mortality_date, m.dead_count, m.cause, m.notes, m.client_uuid, m.version
      FROM mortalities m
      JOIN cycles c ON c.id = m.cycle_id
      JOIN ponds p ON p.id = c.pond_id
      JOIN locations l ON l.id = p.location_id
      WHERE ${whereSql}${extra}
      ORDER BY m.mortality_date DESC, m.id DESC
    `;
    const items = db.prepare(sql).all(...params);

    const scopeOnly = buildScopeFilters(req.user.id, req.query);
    const stockRow = db
      .prepare(
        `SELECT COALESCE(SUM(c.initial_stock_count), 0) AS initial_stock
         FROM cycles c
         JOIN ponds p ON p.id = c.pond_id
         JOIN locations l ON l.id = p.location_id
         WHERE ${scopeOnly.whereSql}`
      )
      .get(...scopeOnly.params);

    const totalDeadRow = db
      .prepare(
        `SELECT COALESCE(SUM(m.dead_count), 0) AS total_dead
         FROM mortalities m
         JOIN cycles c ON c.id = m.cycle_id
         JOIN ponds p ON p.id = c.pond_id
         JOIN locations l ON l.id = p.location_id
         WHERE ${scopeOnly.whereSql}`
      )
      .get(...scopeOnly.params);

    const initialStock = Number(stockRow.initial_stock) || 0;
    const totalMortality = Number(totalDeadRow.total_dead) || 0;
    const remainingPopulation = Math.max(0, initialStock - totalMortality);
    const mortalityRatePct =
      initialStock > 0 ? Number(((totalMortality / initialStock) * 100).toFixed(2)) : 0;

    return sendSuccess(res, 'Data kematian ikan berhasil dimuat', {
      items,
      summary: {
        initial_stock_count: initialStock,
        total_mortality: totalMortality,
        remaining_population: remainingPopulation,
        mortality_rate_pct: mortalityRatePct,
      },
    });
  });

  router.post('/', (req, res) => {
    const { errors, values } = validateMortality(db, req.user.id, req.body);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    const result = db
      .prepare(
        `INSERT INTO mortalities (cycle_id, mortality_date, dead_count, cause, notes)
         VALUES (?, ?, ?, ?, ?)`
      )
      .run(
        values.cycle_id,
        values.mortality_date,
        values.dead_count,
        values.cause,
        values.notes
      );

    return sendSuccess(res, 'Kematian ikan berhasil dicatat', getMortalityRow(db, result.lastInsertRowid), 201);
  });

  router.put('/:id', (req, res) => {
    const owned = findOwnedCycleRecord(db, 'mortalities', req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Catatan kematian tidak ditemukan', 404);

    const { errors, values } = validateMortality(db, req.user.id, req.body);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    db.prepare(
      `UPDATE mortalities
       SET cycle_id = ?, mortality_date = ?, dead_count = ?, cause = ?, notes = ?,
           version = version + 1, updated_at = CURRENT_TIMESTAMP
       WHERE id = ?`
    ).run(
      values.cycle_id,
      values.mortality_date,
      values.dead_count,
      values.cause,
      values.notes,
      owned.id
    );

    return sendSuccess(res, 'Catatan kematian berhasil diperbarui', getMortalityRow(db, owned.id));
  });

  router.delete('/:id', (req, res) => {
    const owned = findOwnedCycleRecord(db, 'mortalities', req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Catatan kematian tidak ditemukan', 404);

    db.prepare('DELETE FROM mortalities WHERE id = ?').run(owned.id);
    return sendSuccess(res, 'Catatan kematian berhasil dihapus', null);
  });

  return router;
}

module.exports = createMortalitiesRouter;
