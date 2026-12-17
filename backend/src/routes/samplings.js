const express = require('express');
const { sendSuccess, sendError, sendValidationError } = require('../utils/response');
const { findOwnedCycle, findOwnedCycleRecord, buildScopeFilters } = require('../utils/ownership');

function validateSampling(db, userId, body) {
  const { cycle_id, sampling_date, sample_count, avg_weight_gram, avg_length_cm, notes } = body || {};
  const errors = {};
  if (!cycle_id || !findOwnedCycle(db, cycle_id, userId)) {
    errors.cycle_id = ['Siklus tidak ditemukan'];
  }
  if (!sampling_date) errors.sampling_date = ['Tanggal sampling wajib diisi'];
  const count = Number(sample_count);
  if (!Number.isInteger(count) || count <= 0) {
    errors.sample_count = ['Jumlah ikan sampling harus bilangan bulat > 0'];
  }
  const weight = Number(avg_weight_gram);
  if (!Number.isFinite(weight) || weight <= 0) {
    errors.avg_weight_gram = ['Berat rata-rata ikan (gram) harus > 0'];
  }
  const length = Number(avg_length_cm ?? 0);
  if (!Number.isFinite(length) || length < 0) {
    errors.avg_length_cm = ['Panjang rata-rata ikan (cm) harus >= 0'];
  }
  return {
    errors,
    values: {
      cycle_id: Number(cycle_id),
      sampling_date: String(sampling_date || ''),
      sample_count: count,
      avg_weight_gram: weight,
      avg_length_cm: length,
      notes: notes ? String(notes).trim() : null,
    },
  };
}

function getSamplingRow(db, id) {
  return db
    .prepare(
      `SELECT s.id, s.cycle_id, c.cycle_code, c.name AS cycle_name,
              p.id AS pond_id, p.name AS pond_name, p.location_id, l.name AS location_name,
              s.sampling_date, s.sample_count, s.avg_weight_gram, s.avg_length_cm, s.notes, s.client_uuid, s.version
       FROM samplings s
       JOIN cycles c ON c.id = s.cycle_id
       JOIN ponds p ON p.id = c.pond_id
       JOIN locations l ON l.id = p.location_id
       WHERE s.id = ?`
    )
    .get(Number(id));
}

function createSamplingsRouter(db) {
  const router = express.Router();

  router.get('/', (req, res) => {
    const { whereSql, params } = buildScopeFilters(req.user.id, req.query, 's.sampling_date');
    const sql = `
      SELECT s.id, s.cycle_id, c.cycle_code, c.name AS cycle_name,
             p.id AS pond_id, p.name AS pond_name, p.location_id, l.name AS location_name,
             s.sampling_date, s.sample_count, s.avg_weight_gram, s.avg_length_cm, s.notes, s.client_uuid, s.version
      FROM samplings s
      JOIN cycles c ON c.id = s.cycle_id
      JOIN ponds p ON p.id = c.pond_id
      JOIN locations l ON l.id = p.location_id
      WHERE ${whereSql}
      ORDER BY s.sampling_date ASC, s.id ASC
    `;
    return sendSuccess(res, 'Riwayat sampling pertumbuhan berhasil dimuat', db.prepare(sql).all(...params));
  });

  router.post('/', (req, res) => {
    const { errors, values } = validateSampling(db, req.user.id, req.body);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    const result = db
      .prepare(
        `INSERT INTO samplings (cycle_id, sampling_date, sample_count, avg_weight_gram, avg_length_cm, notes)
         VALUES (?, ?, ?, ?, ?, ?)`
      )
      .run(
        values.cycle_id,
        values.sampling_date,
        values.sample_count,
        values.avg_weight_gram,
        values.avg_length_cm,
        values.notes
      );

    return sendSuccess(res, 'Data sampling berhasil dicatat', getSamplingRow(db, result.lastInsertRowid), 201);
  });

  router.put('/:id', (req, res) => {
    const owned = findOwnedCycleRecord(db, 'samplings', req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Data sampling tidak ditemukan', 404);

    const { errors, values } = validateSampling(db, req.user.id, req.body);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    db.prepare(
      `UPDATE samplings
       SET cycle_id = ?, sampling_date = ?, sample_count = ?, avg_weight_gram = ?, avg_length_cm = ?,
           notes = ?, version = version + 1, updated_at = CURRENT_TIMESTAMP
       WHERE id = ?`
    ).run(
      values.cycle_id,
      values.sampling_date,
      values.sample_count,
      values.avg_weight_gram,
      values.avg_length_cm,
      values.notes,
      owned.id
    );

    return sendSuccess(res, 'Data sampling berhasil diperbarui', getSamplingRow(db, owned.id));
  });

  router.delete('/:id', (req, res) => {
    const owned = findOwnedCycleRecord(db, 'samplings', req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Data sampling tidak ditemukan', 404);

    db.prepare('DELETE FROM samplings WHERE id = ?').run(owned.id);
    return sendSuccess(res, 'Data sampling berhasil dihapus', null);
  });

  return router;
}

module.exports = createSamplingsRouter;
