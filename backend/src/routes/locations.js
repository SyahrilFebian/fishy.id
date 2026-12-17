const express = require('express');
const { sendSuccess, sendError, sendValidationError } = require('../utils/response');
const { findOwnedLocation } = require('../utils/ownership');

function getLocationWithCounts(db, locationId) {
  return db
    .prepare(
      `SELECT l.id, l.name, l.address, l.description,
              (SELECT COUNT(*) FROM ponds p WHERE p.location_id = l.id) AS pond_count,
              (SELECT COUNT(*) FROM cycles c
               JOIN ponds p ON p.id = c.pond_id
               WHERE p.location_id = l.id AND c.status = 'active') AS active_cycle_count
       FROM locations l
       WHERE l.id = ?`
    )
    .get(Number(locationId));
}

function createLocationsRouter(db) {
  const router = express.Router();

  router.get('/', (req, res) => {
    const { search } = req.query;
    let sql = `
      SELECT l.id, l.name, l.address, l.description,
             (SELECT COUNT(*) FROM ponds p WHERE p.location_id = l.id) AS pond_count,
             (SELECT COUNT(*) FROM cycles c
              JOIN ponds p ON p.id = c.pond_id
              WHERE p.location_id = l.id AND c.status = 'active') AS active_cycle_count
      FROM locations l
      WHERE l.user_id = ?
    `;
    const params = [req.user.id];
    if (search && String(search).trim() !== '') {
      sql += ' AND (LOWER(l.name) LIKE ? OR LOWER(COALESCE(l.address, \'\')) LIKE ?)';
      const term = `%${String(search).trim().toLowerCase()}%`;
      params.push(term, term);
    }
    sql += ' ORDER BY l.id ASC';
    return sendSuccess(res, 'Daftar lokasi berhasil dimuat', db.prepare(sql).all(...params));
  });

  router.get('/:id', (req, res) => {
    const existing = findOwnedLocation(db, req.params.id, req.user.id);
    if (!existing) return sendError(res, 'Lokasi tidak ditemukan', 404);
    return sendSuccess(res, 'Detail lokasi berhasil dimuat', getLocationWithCounts(db, existing.id));
  });

  router.post('/', (req, res) => {
    const { name, address, description } = req.body || {};
    if (!name || String(name).trim().length < 2) {
      return sendValidationError(res, { name: ['Nama lokasi minimal 2 karakter'] });
    }
    const result = db
      .prepare('INSERT INTO locations (user_id, name, address, description) VALUES (?, ?, ?, ?)')
      .run(
        req.user.id,
        String(name).trim(),
        address ? String(address).trim() : null,
        description ? String(description).trim() : null
      );

    return sendSuccess(
      res,
      'Lokasi berhasil ditambahkan',
      getLocationWithCounts(db, result.lastInsertRowid),
      201
    );
  });

  router.put('/:id', (req, res) => {
    const existing = findOwnedLocation(db, req.params.id, req.user.id);
    if (!existing) return sendError(res, 'Lokasi tidak ditemukan', 404);

    const { name, address, description } = req.body || {};
    if (!name || String(name).trim().length < 2) {
      return sendValidationError(res, { name: ['Nama lokasi minimal 2 karakter'] });
    }
    db.prepare(
      'UPDATE locations SET name = ?, address = ?, description = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?'
    ).run(
      String(name).trim(),
      address ? String(address).trim() : null,
      description ? String(description).trim() : null,
      existing.id
    );

    return sendSuccess(
      res,
      'Lokasi berhasil diperbarui',
      getLocationWithCounts(db, existing.id)
    );
  });

  router.delete('/:id', (req, res) => {
    const existing = findOwnedLocation(db, req.params.id, req.user.id);
    if (!existing) return sendError(res, 'Lokasi tidak ditemukan', 404);

    db.prepare('DELETE FROM locations WHERE id = ?').run(existing.id);
    return sendSuccess(res, 'Lokasi berhasil dihapus', null);
  });

  return router;
}

module.exports = createLocationsRouter;
