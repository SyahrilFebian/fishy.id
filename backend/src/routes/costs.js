const express = require('express');
const { sendSuccess, sendError, sendValidationError } = require('../utils/response');
const { findOwnedCycle, findOwnedCycleRecord, buildScopeFilters } = require('../utils/ownership');

const VALID_CATEGORIES = new Set(['seed', 'feed', 'medicine', 'support', 'other']);

function normalizeCategory(raw) {
  if (raw === 'operational') return 'other';
  return String(raw || '');
}

function validateCost(db, userId, body) {
  const { cycle_id, cost_date, category, item_name, description, quantity, unit, unit_price, total_amount, notes } =
    body || {};
  const errors = {};
  if (!cycle_id || !findOwnedCycle(db, cycle_id, userId)) {
    errors.cycle_id = ['Siklus tidak ditemukan'];
  }
  const normalizedCategory = normalizeCategory(category);
  if (!VALID_CATEGORIES.has(normalizedCategory)) {
    errors.category = ['Kategori harus: seed, feed, medicine, support, atau other'];
  }
  const resolvedItem = String(item_name || description || '').trim();
  if (resolvedItem.length < 2) {
    errors.item_name = ['Nama barang/pengeluaran wajib diisi'];
  }
  const qty = Number(quantity ?? 1);
  if (!Number.isFinite(qty) || qty <= 0) errors.quantity = ['Jumlah harus > 0'];

  let resolvedUnitPrice = Number(unit_price);
  if (!Number.isFinite(resolvedUnitPrice) || resolvedUnitPrice < 0) {
    const fallbackTotal = Number(total_amount);
    if (Number.isFinite(fallbackTotal) && fallbackTotal > 0 && qty > 0) {
      resolvedUnitPrice = Number((fallbackTotal / qty).toFixed(2));
    } else {
      errors.unit_price = ['Harga satuan harus >= 0'];
    }
  }
  if (!cost_date) errors.cost_date = ['Tanggal pengeluaran wajib diisi'];

  const computedTotal = Number((qty * (resolvedUnitPrice || 0)).toFixed(2));
  if (computedTotal <= 0) {
    errors.total_amount = ['Total biaya harus > 0'];
  }

  return {
    errors,
    values: {
      cycle_id: Number(cycle_id),
      cost_date: String(cost_date || ''),
      category: normalizedCategory,
      item_name: resolvedItem,
      quantity: qty,
      unit: unit ? String(unit).trim() : 'unit',
      unit_price: resolvedUnitPrice || 0,
      total_amount: computedTotal,
      notes: notes ? String(notes).trim() : null,
    },
  };
}

function getCostRow(db, id) {
  return db
    .prepare(
      `SELECT pc.id, pc.cycle_id, c.cycle_code, c.name AS cycle_name,
              p.id AS pond_id, p.name AS pond_name, p.location_id, l.name AS location_name,
              pc.cost_date, pc.category, pc.item_name, pc.quantity, pc.unit,
              pc.unit_price, pc.total_amount, pc.notes, pc.client_uuid, pc.version
       FROM production_costs pc
       JOIN cycles c ON c.id = pc.cycle_id
       JOIN ponds p ON p.id = c.pond_id
       JOIN locations l ON l.id = p.location_id
       WHERE pc.id = ?`
    )
    .get(Number(id));
}

function createCostsRouter(db) {
  const router = express.Router();

  router.get('/', (req, res) => {
    const { whereSql, params } = buildScopeFilters(req.user.id, req.query, 'pc.cost_date');
    let extra = '';
    if (req.query.category) {
      extra += ' AND pc.category = ?';
      params.push(normalizeCategory(req.query.category));
    }
    if (req.query.search && String(req.query.search).trim() !== '') {
      extra += ' AND (LOWER(pc.item_name) LIKE ? OR LOWER(COALESCE(pc.notes, \'\')) LIKE ? OR LOWER(p.name) LIKE ?)';
      const term = `%${String(req.query.search).trim().toLowerCase()}%`;
      params.push(term, term, term);
    }

    const sql = `
      SELECT pc.id, pc.cycle_id, c.cycle_code, c.name AS cycle_name,
             p.id AS pond_id, p.name AS pond_name, p.location_id, l.name AS location_name,
             pc.cost_date, pc.category, pc.item_name, pc.quantity, pc.unit,
             pc.unit_price, pc.total_amount, pc.notes, pc.client_uuid, pc.version
      FROM production_costs pc
      JOIN cycles c ON c.id = pc.cycle_id
      JOIN ponds p ON p.id = c.pond_id
      JOIN locations l ON l.id = p.location_id
      WHERE ${whereSql}${extra}
      ORDER BY pc.cost_date DESC, pc.id DESC
    `;
    return sendSuccess(res, 'Daftar biaya produksi berhasil dimuat', db.prepare(sql).all(...params));
  });

  router.post('/', (req, res) => {
    const { errors, values } = validateCost(db, req.user.id, req.body);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    const result = db
      .prepare(
        `INSERT INTO production_costs (cycle_id, cost_date, category, item_name, quantity, unit, unit_price, total_amount, notes)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        values.cycle_id,
        values.cost_date,
        values.category,
        values.item_name,
        values.quantity,
        values.unit,
        values.unit_price,
        values.total_amount,
        values.notes
      );

    return sendSuccess(res, 'Biaya produksi berhasil dicatat', getCostRow(db, result.lastInsertRowid), 201);
  });

  router.put('/:id', (req, res) => {
    const owned = findOwnedCycleRecord(db, 'production_costs', req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Data biaya tidak ditemukan', 404);

    const { errors, values } = validateCost(db, req.user.id, req.body);
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    db.prepare(
      `UPDATE production_costs
       SET cycle_id = ?, cost_date = ?, category = ?, item_name = ?, quantity = ?, unit = ?,
           unit_price = ?, total_amount = ?, notes = ?, version = version + 1, updated_at = CURRENT_TIMESTAMP
       WHERE id = ?`
    ).run(
      values.cycle_id,
      values.cost_date,
      values.category,
      values.item_name,
      values.quantity,
      values.unit,
      values.unit_price,
      values.total_amount,
      values.notes,
      owned.id
    );

    return sendSuccess(res, 'Biaya produksi berhasil diperbarui', getCostRow(db, owned.id));
  });

  router.delete('/:id', (req, res) => {
    const owned = findOwnedCycleRecord(db, 'production_costs', req.params.id, req.user.id);
    if (!owned) return sendError(res, 'Data biaya tidak ditemukan', 404);

    db.prepare('DELETE FROM production_costs WHERE id = ?').run(owned.id);
    return sendSuccess(res, 'Biaya produksi berhasil dihapus', null);
  });

  return router;
}

module.exports = createCostsRouter;
