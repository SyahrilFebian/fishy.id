const express = require('express');
const { sendSuccess, sendError, sendValidationError } = require('../utils/response');
const { findOwnedCycle, findOwnedCycleRecord, buildScopeFilters } = require('../utils/ownership');

function validateFeeding(db, userId, body) {
  const { cycle_id, feed_date, feed_time, feed_type, feed_kg, feed_cost, notes } = body || {};
  const errors = {};
  if (!cycle_id || !findOwnedCycle(db, cycle_id, userId)) {
    errors.cycle_id = ['Siklus tidak ditemukan'];
  }
  if (!feed_date) errors.feed_date = ['Tanggal pemberian pakan wajib diisi'];
  if (!feed_time) errors.feed_time = ['Waktu pemberian pakan wajib diisi'];
  if (!feed_type || String(feed_type).trim().length < 2) {
    errors.feed_type = ['Jenis pakan wajib diisi'];
  }
  const kg = Number(feed_kg);
  if (!Number.isFinite(kg) || kg <= 0) {
    errors.feed_kg = ['Jumlah pakan (kg) harus > 0'];
  }
  const cost = Number(feed_cost ?? 0);
  if (!Number.isFinite(cost) || cost < 0) {
    errors.feed_cost = ['Biaya pakan harus >= 0'];
  }
  return {
    errors,
    values: {
      cycle_id: Number(cycle_id),
      feed_date: String(feed_date || ''),
      feed_time: String(feed_time || ''),
      feed_type: String(feed_type || '').trim(),
      feed_kg: kg,
      feed_cost: cost,
      notes: notes ? String(notes).trim() : null,
    },
  };
}

function getFeedingRow(db, id) {
  return db
    .prepare(
      `SELECT f.id, f.cycle_id, c.cycle_code, c.name AS cycle_name,
              p.id AS pond_id, p.name AS pond_name, p.location_id, l.name AS location_name,
              f.feed_date, f.feed_time, f.feed_type, f.feed_kg, f.feed_cost, f.notes, f.client_uuid, f.version
       FROM feedings f
       JOIN cycles c ON c.id = f.cycle_id
       JOIN ponds p ON p.id = c.pond_id
       JOIN locations l ON l.id = p.location_id
       WHERE f.id = ?`
    )
    .get(Number(id));
}

function createFeedingsRouter(db) {
  const router = express.Router();

  router.get('/', (req, res) => {
    const { whereSql, params } = buildScopeFilters(req.user.id, req.query, 'f.feed_date');
    let extra = '';
    if (req.query.search && String(req.query.search).trim() !== '') {
      extra += ' AND (LOWER(f.feed_type) LIKE ? OR LOWER(COALESCE(f.notes, \'\')) LIKE ?)';
      const term = `%${String(req.query.search).trim().toLowerCase()}%`;
      params.push(term, term);
    }
    const sql = `
      SELECT f.id, f.cycle_id, c.cycle_code, c.name AS cycle_name,
             p.id AS pond_id, p.name AS pond_name, p.location_id, l.name AS location_name,
             f.feed_date, f.feed_time, f.feed_type, f.feed_kg, f.feed_cost, f.notes, f.client_uuid, f.version
      FROM feedings f
      JOIN cycles c ON c.id = f.cycle_id
      JOIN ponds p ON p.id = c.pond_id
      JOIN locations l ON l.id = p.location_id
      WHERE ${whereSql}${extra}
      ORDER BY f.feed_date DESC, f.feed_time DESC, f.id DESC
    `;
    return sendSuccess(res, 'Riwayat pemberian pakan berhasil dimuat', db.prepare(sql).all(...params));
  });

  router.post('/', (req, res) => {
    const { errors, values } = validateFeeding(db, req.user.id, req.body);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    const result = db
      .prepare(
        `INSERT INTO feedings (cycle_id, feed_date, feed_time, feed_type, feed_kg, feed_cost, notes)
         VALUES (?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        values.cycle_id,
        values.feed_date,
        values.feed_time,
        values.feed_type,
        values.feed_kg,
        values.feed_cost,
        values.notes
      );

    return sendSuccess(res, 'Aktivitas pakan berhasil dicatat', getFeedingRow(db, result.lastInsertRowid), 201);
  });

  router.put('/:id', (req, res) => {
    const owned = findOwnedCycleRecord(db, 'feedings', req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Catatan pakan tidak ditemukan', 404);

    const { errors, values } = validateFeeding(db, req.user.id, req.body);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    db.prepare(
      `UPDATE feedings
       SET cycle_id = ?, feed_date = ?, feed_time = ?, feed_type = ?, feed_kg = ?, feed_cost = ?, notes = ?,
           version = version + 1, updated_at = CURRENT_TIMESTAMP
       WHERE id = ?`
    ).run(
      values.cycle_id,
      values.feed_date,
      values.feed_time,
      values.feed_type,
      values.feed_kg,
      values.feed_cost,
      values.notes,
      owned.id
    );

    return sendSuccess(res, 'Catatan pakan berhasil diperbarui', getFeedingRow(db, owned.id));
  });

  router.delete('/:id', (req, res) => {
    const owned = findOwnedCycleRecord(db, 'feedings', req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Catatan pakan tidak ditemukan', 404);

    db.prepare('DELETE FROM feedings WHERE id = ?').run(owned.id);
    return sendSuccess(res, 'Catatan pakan berhasil dihapus', null);
  });

  return router;
}

module.exports = createFeedingsRouter;
