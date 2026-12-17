const express = require('express');
const { sendSuccess, sendError, sendValidationError } = require('../utils/response');
const { findOwnedCycle, findOwnedCycleRecord, buildScopeFilters } = require('../utils/ownership');

function validateSale(db, userId, body) {
  const { cycle_id, sale_date, buyer_name, fish_count, weight_kg, price_per_kg, notes } = body || {};
  const errors = {};
  if (!cycle_id || !findOwnedCycle(db, cycle_id, userId)) {
    errors.cycle_id = ['Siklus tidak ditemukan'];
  }
  if (!sale_date) errors.sale_date = ['Tanggal penjualan wajib diisi'];
  if (!buyer_name || String(buyer_name).trim().length < 2) {
    errors.buyer_name = ['Nama pembeli wajib diisi'];
  }
  const fish = Number(fish_count ?? 0);
  if (!Number.isInteger(fish) || fish < 0) {
    errors.fish_count = ['Jumlah ikan terjual harus bilangan bulat >= 0'];
  }
  const weight = Number(weight_kg);
  if (!Number.isFinite(weight) || weight <= 0) {
    errors.weight_kg = ['Berat ikan (kg) harus > 0'];
  }
  const price = Number(price_per_kg);
  if (!Number.isFinite(price) || price <= 0) {
    errors.price_per_kg = ['Harga per kg harus > 0'];
  }
  return {
    errors,
    values: {
      cycle_id: Number(cycle_id),
      sale_date: String(sale_date || ''),
      buyer_name: String(buyer_name || '').trim(),
      fish_count: fish,
      weight_kg: weight,
      price_per_kg: price,
      total_payment: Number(((weight || 0) * (price || 0)).toFixed(2)),
      notes: notes ? String(notes).trim() : null,
    },
  };
}

function getSaleRow(db, id) {
  return db
    .prepare(
      `SELECT s.id, s.cycle_id, c.cycle_code, c.name AS cycle_name,
              p.id AS pond_id, p.name AS pond_name, p.location_id, l.name AS location_name,
              s.sale_date, s.buyer_name, s.fish_count, s.weight_kg, s.price_per_kg,
              s.total_payment, s.notes
       FROM sales s
       JOIN cycles c ON c.id = s.cycle_id
       JOIN ponds p ON p.id = c.pond_id
       JOIN locations l ON l.id = p.location_id
       WHERE s.id = ?`
    )
    .get(Number(id));
}

function createSalesRouter(db) {
  const router = express.Router();

  router.get('/', (req, res) => {
    const { whereSql, params } = buildScopeFilters(req.user.id, req.query, 's.sale_date');
    let extra = '';
    if (req.query.search && String(req.query.search).trim() !== '') {
      extra += ' AND (LOWER(s.buyer_name) LIKE ? OR LOWER(COALESCE(s.notes, \'\')) LIKE ?)';
      const term = `%${String(req.query.search).trim().toLowerCase()}%`;
      params.push(term, term);
    }

    const sql = `
      SELECT s.id, s.cycle_id, c.cycle_code, c.name AS cycle_name,
             p.id AS pond_id, p.name AS pond_name, p.location_id, l.name AS location_name,
             s.sale_date, s.buyer_name, s.fish_count, s.weight_kg, s.price_per_kg,
             s.total_payment, s.notes
      FROM sales s
      JOIN cycles c ON c.id = s.cycle_id
      JOIN ponds p ON p.id = c.pond_id
      JOIN locations l ON l.id = p.location_id
      WHERE ${whereSql}${extra}
      ORDER BY s.sale_date DESC, s.id DESC
    `;
    return sendSuccess(res, 'Riwayat penjualan berhasil dimuat', db.prepare(sql).all(...params));
  });

  router.post('/', (req, res) => {
    const { errors, values } = validateSale(db, req.user.id, req.body);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    const result = db
      .prepare(
        `INSERT INTO sales (cycle_id, sale_date, buyer_name, fish_count, weight_kg, price_per_kg, total_payment, notes)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        values.cycle_id,
        values.sale_date,
        values.buyer_name,
        values.fish_count,
        values.weight_kg,
        values.price_per_kg,
        values.total_payment,
        values.notes
      );

    return sendSuccess(res, 'Penjualan berhasil dicatat', getSaleRow(db, result.lastInsertRowid), 201);
  });

  router.put('/:id', (req, res) => {
    const owned = findOwnedCycleRecord(db, 'sales', req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Data penjualan tidak ditemukan', 404);

    const { errors, values } = validateSale(db, req.user.id, req.body);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    db.prepare(
      `UPDATE sales
       SET cycle_id = ?, sale_date = ?, buyer_name = ?, fish_count = ?, weight_kg = ?,
           price_per_kg = ?, total_payment = ?, notes = ?, updated_at = CURRENT_TIMESTAMP
       WHERE id = ?`
    ).run(
      values.cycle_id,
      values.sale_date,
      values.buyer_name,
      values.fish_count,
      values.weight_kg,
      values.price_per_kg,
      values.total_payment,
      values.notes,
      owned.id
    );

    return sendSuccess(res, 'Data penjualan berhasil diperbarui', getSaleRow(db, owned.id));
  });

  router.delete('/:id', (req, res) => {
    const owned = findOwnedCycleRecord(db, 'sales', req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Data penjualan tidak ditemukan', 404);

    db.prepare('DELETE FROM sales WHERE id = ?').run(owned.id);
    return sendSuccess(res, 'Data penjualan berhasil dihapus', null);
  });

  return router;
}

module.exports = createSalesRouter;
