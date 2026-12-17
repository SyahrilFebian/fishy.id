const express = require('express');
const { sendSuccess, sendError, sendValidationError } = require('../utils/response');
const { findOwnedPond, findOwnedCycle, buildScopeFilters } = require('../utils/ownership');
const { queryCycleMetrics } = require('../utils/metrics');
const { enforcePremiumFeature } = require('../utils/subscription');

const VALID_STATUSES = new Set(['preparation', 'active', 'harvested', 'closed']);

function getCycleRow(db, cycleId) {
  return db
    .prepare(
      `SELECT c.id, c.pond_id, p.code AS pond_code, p.name AS pond_name,
              p.location_id, l.name AS location_name,
              c.cycle_code, c.name, c.start_date, c.end_date,
              c.initial_stock_count, c.initial_seed_weight_kg, c.pond_condition, c.status
       FROM cycles c
       JOIN ponds p ON p.id = c.pond_id
       JOIN locations l ON l.id = p.location_id
       WHERE c.id = ?`
    )
    .get(Number(cycleId));
}

function validateCyclePayload(db, userId, body) {
  const {
    pond_id,
    cycle_code,
    name,
    start_date,
    end_date,
    initial_stock_count,
    initial_seed_weight_kg,
    pond_condition,
    status,
  } = body || {};
  const errors = {};
  if (!pond_id || !findOwnedPond(db, pond_id, userId)) {
    errors.pond_id = ['Kolam tidak ditemukan'];
  }
  if (!cycle_code || String(cycle_code).trim().length < 2) {
    errors.cycle_code = ['Kode siklus wajib diisi'];
  }
  if (!name || String(name).trim().length < 2) {
    errors.name = ['Nama siklus wajib diisi'];
  }
  if (!start_date) errors.start_date = ['Tanggal mulai budidaya wajib diisi'];
  const stockCount = Number(initial_stock_count);
  if (!Number.isInteger(stockCount) || stockCount <= 0) {
    errors.initial_stock_count = ['Jumlah benih awal harus > 0'];
  }
  const seedWeight = Number(initial_seed_weight_kg || 0);
  if (!Number.isFinite(seedWeight) || seedWeight < 0) {
    errors.initial_seed_weight_kg = ['Berat benih awal harus >= 0'];
  }
  const cycleStatus = status ? String(status) : 'active';
  if (!VALID_STATUSES.has(cycleStatus)) {
    errors.status = ['Status siklus harus preparation, active, harvested, atau closed'];
  }
  return {
    errors,
    values: {
      pond_id: Number(pond_id),
      cycle_code: String(cycle_code || '').trim(),
      name: String(name || '').trim(),
      start_date: String(start_date || ''),
      end_date: end_date ? String(end_date) : null,
      initial_stock_count: stockCount,
      initial_seed_weight_kg: seedWeight,
      pond_condition: pond_condition ? String(pond_condition).trim() : 'Baik',
      status: cycleStatus,
    },
  };
}

function createCyclesRouter(db) {
  const router = express.Router();

  router.get('/', (req, res) => {
    const { whereSql, params } = buildScopeFilters(req.user.id, req.query, 'c.start_date');
    let extra = '';
    if (req.query.status && VALID_STATUSES.has(String(req.query.status))) {
      extra += ' AND c.status = ?';
      params.push(String(req.query.status));
    }
    if (req.query.search && String(req.query.search).trim() !== '') {
      extra += ' AND (LOWER(c.cycle_code) LIKE ? OR LOWER(c.name) LIKE ? OR LOWER(p.name) LIKE ?)';
      const term = `%${String(req.query.search).trim().toLowerCase()}%`;
      params.push(term, term, term);
    }

    const sql = `
      SELECT c.id, c.pond_id, p.code AS pond_code, p.name AS pond_name,
             p.location_id, l.name AS location_name,
             c.cycle_code, c.name, c.start_date, c.end_date,
             c.initial_stock_count, c.initial_seed_weight_kg, c.pond_condition, c.status
      FROM cycles c
      JOIN ponds p ON p.id = c.pond_id
      JOIN locations l ON l.id = p.location_id
      WHERE ${whereSql}${extra}
      ORDER BY c.id DESC
    `;
    return sendSuccess(res, 'Daftar siklus berhasil dimuat', db.prepare(sql).all(...params));
  });

  router.get('/compare', (req, res) => {
    const check = enforcePremiumFeature(
      db,
      res,
      req.user.id,
      'can_compare_cycles',
      'Analisis dan perbandingan kinerja antarsiklus memerlukan Paket Premium (masa uji coba 2 bulan telah berakhir).'
    );
    if (!check.allowed) return;

    const rawIds = String(req.query.cycle_ids || '').trim();
    const ids = rawIds
      ? rawIds
          .split(',')
          .map((s) => Number(s.trim()))
          .filter((n) => Number.isInteger(n) && n > 0)
      : null;

    const metrics = queryCycleMetrics(db, req.user.id, req.query, ids);
    return sendSuccess(res, 'Perbandingan siklus berhasil dimuat', metrics);
  });

  router.get('/:id', (req, res) => {
    const owned = findOwnedCycle(db, req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Siklus tidak ditemukan', 404);
    const metrics = queryCycleMetrics(db, req.user.id, {}, [owned.id])[0];
    return sendSuccess(res, 'Detail siklus berhasil dimuat', {
      ...getCycleRow(db, owned.id),
      metrics,
    });
  });

  router.post('/', (req, res) => {
    const payload = {
      ...req.body,
      name: req.body?.name || req.body?.cycle_code,
    };
    const { errors, values } = validateCyclePayload(db, req.user.id, payload);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    const result = db
      .prepare(
        `INSERT INTO cycles (pond_id, cycle_code, name, start_date, end_date, initial_stock_count, initial_seed_weight_kg, pond_condition, status)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        values.pond_id,
        values.cycle_code,
        values.name,
        values.start_date,
        values.end_date,
        values.initial_stock_count,
        values.initial_seed_weight_kg,
        values.pond_condition,
        values.status
      );

    return sendSuccess(res, 'Siklus budidaya berhasil dibuat', getCycleRow(db, result.lastInsertRowid), 201);
  });

  router.put('/:id', (req, res) => {
    const owned = findOwnedCycle(db, req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Siklus tidak ditemukan', 404);

    const payload = {
      ...req.body,
      name: req.body?.name || req.body?.cycle_code || owned.name,
    };
    const { errors, values } = validateCyclePayload(db, req.user.id, payload);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    db.prepare(
      `UPDATE cycles
       SET pond_id = ?, cycle_code = ?, name = ?, start_date = ?, end_date = ?,
           initial_stock_count = ?, initial_seed_weight_kg = ?, pond_condition = ?, status = ?,
           updated_at = CURRENT_TIMESTAMP
       WHERE id = ?`
    ).run(
      values.pond_id,
      values.cycle_code,
      values.name,
      values.start_date,
      values.end_date,
      values.initial_stock_count,
      values.initial_seed_weight_kg,
      values.pond_condition,
      values.status,
      owned.id
    );

    return sendSuccess(res, 'Siklus budidaya berhasil diperbarui', getCycleRow(db, owned.id));
  });

  router.patch('/:id/status', (req, res) => {
    const owned = findOwnedCycle(db, req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Siklus tidak ditemukan', 404);

    const { status, end_date } = req.body || {};
    if (!status || !VALID_STATUSES.has(String(status))) {
      return sendValidationError(res, { status: ['Status harus preparation, active, harvested, atau closed'] });
    }

    const resolvedEndDate =
      status === 'active' || status === 'preparation'
        ? null
        : end_date || owned.end_date || new Date().toISOString().slice(0, 10);

    db.prepare(
      'UPDATE cycles SET status = ?, end_date = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?'
    ).run(String(status), resolvedEndDate, owned.id);

    return sendSuccess(res, 'Status siklus berhasil diperbarui', getCycleRow(db, owned.id));
  });

  router.delete('/:id', (req, res) => {
    const owned = findOwnedCycle(db, req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Siklus tidak ditemukan', 404);

    db.prepare('DELETE FROM cycles WHERE id = ?').run(owned.id);
    return sendSuccess(res, 'Siklus budidaya berhasil dihapus', null);
  });

  return router;
}

module.exports = createCyclesRouter;
