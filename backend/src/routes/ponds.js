const express = require('express');
const { sendSuccess, sendError, sendValidationError } = require('../utils/response');
const { findOwnedLocation, findOwnedPond } = require('../utils/ownership');
const { getUserSubscriptionSummary } = require('../utils/subscription');

const VALID_TYPES = new Set(['terpal', 'beton', 'tanah', 'bioflok']);
const VALID_STATUSES = new Set(['active', 'maintenance', 'empty']);

function validatePondPayload(db, userId, body) {
  const { location_id, code, name, pond_type, area_m2, capacity_fish, status } = body || {};
  const errors = {};

  if (!location_id || !findOwnedLocation(db, location_id, userId)) {
    errors.location_id = ['Lokasi tidak valid atau bukan milik Anda'];
  }
  if (!code || String(code).trim().length < 2) {
    errors.code = ['Kode kolam wajib diisi (minimal 2 karakter)'];
  }
  if (!name || String(name).trim().length < 2) {
    errors.name = ['Nama kolam wajib diisi (minimal 2 karakter)'];
  }
  if (!pond_type || !VALID_TYPES.has(String(pond_type))) {
    errors.pond_type = ['Jenis kolam harus salah satu dari: terpal, beton, tanah, bioflok'];
  }
  const area = Number(area_m2);
  if (!Number.isFinite(area) || area <= 0) {
    errors.area_m2 = ['Luas kolam harus lebih besar dari 0'];
  }
  const capacity = Number(capacity_fish);
  if (!Number.isInteger(capacity) || capacity < 0) {
    errors.capacity_fish = ['Kapasitas tebar harus bilangan bulat >= 0'];
  }
  const normalizedStatus = status ? String(status) : 'empty';
  if (!VALID_STATUSES.has(normalizedStatus)) {
    errors.status = ['Status kolam harus: active, maintenance, atau empty'];
  }

  return {
    errors,
    values: {
      location_id: Number(location_id),
      code: String(code || '').trim().toUpperCase(),
      name: String(name || '').trim(),
      pond_type: String(pond_type || ''),
      area_m2: area,
      capacity_fish: capacity,
      status: normalizedStatus,
    },
  };
}

function getPondRowById(db, pondId) {
  return db
    .prepare(
      `SELECT p.id, p.location_id, l.name AS location_name, p.code, p.name, p.pond_type,
              p.area_m2, p.capacity_fish, p.status,
              (SELECT c.cycle_code FROM cycles c
               WHERE c.pond_id = p.id AND c.status = 'active'
               ORDER BY c.id DESC LIMIT 1) AS active_cycle_code
       FROM ponds p
       JOIN locations l ON l.id = p.location_id
       WHERE p.id = ?`
    )
    .get(Number(pondId));
}

function createPondsRouter(db) {
  const router = express.Router();

  router.get('/', (req, res) => {
    const { location_id, search } = req.query;
    let sql = `
      SELECT p.id, p.location_id, l.name AS location_name, p.code, p.name, p.pond_type,
             p.area_m2, p.capacity_fish, p.status,
             (SELECT c.cycle_code FROM cycles c
              WHERE c.pond_id = p.id AND c.status = 'active'
              ORDER BY c.id DESC LIMIT 1) AS active_cycle_code
      FROM ponds p
      JOIN locations l ON l.id = p.location_id
      WHERE l.user_id = ?
    `;
    const params = [req.user.id];

    if (location_id) {
      sql += ' AND p.location_id = ?';
      params.push(Number(location_id));
    }
    if (search && String(search).trim() !== '') {
      sql += ' AND (LOWER(p.name) LIKE ? OR LOWER(p.code) LIKE ? OR LOWER(p.pond_type) LIKE ?)';
      const term = `%${String(search).trim().toLowerCase()}%`;
      params.push(term, term, term);
    }
    sql += ' ORDER BY p.id DESC';

    const rows = db.prepare(sql).all(...params);
    return sendSuccess(res, 'Daftar kolam berhasil dimuat', rows);
  });

  router.post('/', (req, res) => {
    const sub = getUserSubscriptionSummary(db, req.user.id);
    if (!sub.entitlements.can_create_pond) {
      return sendError(
        res,
        `Batas maksimal Paket Free tercapai (${sub.ponds_used}/${sub.max_ponds} kolam). Upgrade ke Premium untuk menambah kolam tanpa batas.`,
        403,
        {
          pond: ['Batas kolam Paket Free tercapai'],
          code: ['POND_LIMIT_REACHED'],
        }
      );
    }

    const payload = {
      ...req.body,
      code: req.body?.code || `KLM-${Date.now().toString().slice(-4)}`,
    };
    const { errors, values } = validatePondPayload(db, req.user.id, payload);
    if (Object.keys(errors).length > 0) {
      return sendValidationError(res, errors);
    }

    const result = db
      .prepare(
        `INSERT INTO ponds (location_id, code, name, pond_type, area_m2, capacity_fish, status)
         VALUES (?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        values.location_id,
        values.code,
        values.name,
        values.pond_type,
        values.area_m2,
        values.capacity_fish,
        values.status
      );

    return sendSuccess(res, 'Kolam berhasil ditambahkan', getPondRowById(db, result.lastInsertRowid), 201);
  });

  router.get('/:id', (req, res) => {
    const owned = findOwnedPond(db, req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Kolam tidak ditemukan', 404);
    return sendSuccess(res, 'Detail kolam berhasil dimuat', getPondRowById(db, owned.id));
  });

  router.put('/:id', (req, res) => {
    const owned = findOwnedPond(db, req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Kolam tidak ditemukan', 404);

    const payload = { ...req.body, code: req.body?.code || owned.code };
    const { errors, values } = validatePondPayload(db, req.user.id, payload);
    if (Object.keys(errors).length > 0) {
      return sendValidationError(res, errors);
    }

    db.prepare(
      `UPDATE ponds
       SET location_id = ?, code = ?, name = ?, pond_type = ?, area_m2 = ?, capacity_fish = ?, status = ?,
           updated_at = CURRENT_TIMESTAMP
       WHERE id = ?`
    ).run(
      values.location_id,
      values.code,
      values.name,
      values.pond_type,
      values.area_m2,
      values.capacity_fish,
      values.status,
      owned.id
    );

    return sendSuccess(res, 'Kolam berhasil diperbarui', getPondRowById(db, owned.id));
  });

  router.delete('/:id', (req, res) => {
    const owned = findOwnedPond(db, req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Kolam tidak ditemukan', 404);

    db.prepare('DELETE FROM ponds WHERE id = ?').run(owned.id);
    return sendSuccess(res, 'Kolam berhasil dihapus', null);
  });

  return router;
}

module.exports = createPondsRouter;
