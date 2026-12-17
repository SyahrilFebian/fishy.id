const express = require('express');
const { sendSuccess, sendValidationError } = require('../utils/response');
const { findOwnedCycle, findOwnedCycleRecord } = require('../utils/ownership');

const ENTITY_TO_TABLE = {
  cost: 'production_costs',
  feeding: 'feedings',
  sampling: 'samplings',
  mortality: 'mortalities',
  harvest: 'harvests',
  sale: 'sales',
};

function createSyncRouter(db) {
  const router = express.Router();

  router.get('/pull', (req, res) => {
    const userId = req.user.id;
    const locations = db
      .prepare('SELECT id, name, address, description FROM locations WHERE user_id = ? ORDER BY id DESC')
      .all(userId);
    const ponds = db
      .prepare(
        `SELECT p.id, p.location_id, l.name AS location_name, p.code, p.name, p.pond_type,
                p.area_m2, p.capacity_fish, p.status
         FROM ponds p JOIN locations l ON l.id = p.location_id
         WHERE l.user_id = ? ORDER BY p.id DESC`
      )
      .all(userId);
    const cycles = db
      .prepare(
        `SELECT c.id, c.pond_id, p.code AS pond_code, p.name AS pond_name, p.location_id, l.name AS location_name,
                c.cycle_code, c.name, c.start_date, c.end_date, c.initial_stock_count,
                c.initial_seed_weight_kg, c.pond_condition, c.status
         FROM cycles c JOIN ponds p ON p.id = c.pond_id JOIN locations l ON l.id = p.location_id
         WHERE l.user_id = ? ORDER BY c.id DESC`
      )
      .all(userId);
    const costs = db
      .prepare(
        `SELECT pc.*, c.cycle_code, p.name AS pond_name, l.name AS location_name
         FROM production_costs pc JOIN cycles c ON c.id = pc.cycle_id JOIN ponds p ON p.id = c.pond_id JOIN locations l ON l.id = p.location_id
         WHERE l.user_id = ? ORDER BY pc.cost_date DESC, pc.id DESC`
      )
      .all(userId);
    const feedings = db
      .prepare(
        `SELECT f.*, c.cycle_code, p.name AS pond_name, l.name AS location_name
         FROM feedings f JOIN cycles c ON c.id = f.cycle_id JOIN ponds p ON p.id = c.pond_id JOIN locations l ON l.id = p.location_id
         WHERE l.user_id = ? ORDER BY f.feed_date DESC, f.feed_time DESC, f.id DESC`
      )
      .all(userId);
    const samplings = db
      .prepare(
        `SELECT s.*, c.cycle_code, p.name AS pond_name, l.name AS location_name
         FROM samplings s JOIN cycles c ON c.id = s.cycle_id JOIN ponds p ON p.id = c.pond_id JOIN locations l ON l.id = p.location_id
         WHERE l.user_id = ? ORDER BY s.sampling_date ASC, s.id ASC`
      )
      .all(userId);
    const mortalities = db
      .prepare(
        `SELECT m.*, c.cycle_code, p.name AS pond_name, l.name AS location_name
         FROM mortalities m JOIN cycles c ON c.id = m.cycle_id JOIN ponds p ON p.id = c.pond_id JOIN locations l ON l.id = p.location_id
         WHERE l.user_id = ? ORDER BY m.mortality_date DESC, m.id DESC`
      )
      .all(userId);

    return sendSuccess(res, 'Snapshot data offline berhasil dimuat', {
      server_time: new Date().toISOString(),
      locations,
      ponds,
      cycles,
      costs,
      feedings,
      samplings,
      mortalities,
    });
  });

  router.post('/push', (req, res) => {
    const operations = req.body?.operations;
    if (!Array.isArray(operations)) {
      return sendValidationError(res, { operations: ['operations harus berupa array'] });
    }

    const results = [];
    db.exec('BEGIN;');
    try {
      for (const op of operations) {
        const clientUuid = String(op.client_uuid || '').trim();
        const entityType = String(op.entity_type || '').trim();
        const action = String(op.action || 'create').trim();
        const table = ENTITY_TO_TABLE[entityType];

        if (!clientUuid || !table) {
          results.push({ client_uuid: clientUuid, entity_type: entityType, status: 'invalid', message: 'Operasi tidak valid' });
          continue;
        }

        const p = op.payload || {};

        if (action === 'create') {
          const existing = db.prepare(`SELECT * FROM ${table} WHERE client_uuid = ?`).get(clientUuid);
          if (existing) {
            results.push({
              client_uuid: clientUuid,
              entity_type: entityType,
              status: 'deduplicated',
              server_id: existing.id,
              version: existing.version,
            });
            continue;
          }

          const ownedCycle = findOwnedCycle(db, p.cycle_id, req.user.id);
          if (!ownedCycle) {
            results.push({ client_uuid: clientUuid, entity_type: entityType, status: 'error', message: 'Siklus tidak ditemukan' });
            continue;
          }

          const serverId = insertSyncRecord(db, entityType, ownedCycle.id, p, clientUuid);
          results.push({
            client_uuid: clientUuid,
            entity_type: entityType,
            status: 'synced',
            server_id: serverId,
            version: 1,
          });
        } else if (action === 'update') {
          const existing =
            (op.server_id ? findOwnedCycleRecord(db, table, op.server_id, req.user.id) : null) ||
            db.prepare(`SELECT * FROM ${table} WHERE client_uuid = ?`).get(clientUuid);

          if (!existing) {
            results.push({ client_uuid: clientUuid, entity_type: entityType, status: 'not_found', message: 'Data sudah dihapus di server' });
            continue;
          }

          const baseVersion = op.base_version != null ? Number(op.base_version) : null;
          if (baseVersion !== null && Number(existing.version) > baseVersion && op.resolution !== 'client_wins') {
            if (op.resolution === 'server_wins') {
              results.push({
                client_uuid: clientUuid,
                entity_type: entityType,
                status: 'resolved_server',
                server_id: existing.id,
                version: existing.version,
                server_record: existing,
              });
            } else {
              results.push({
                client_uuid: clientUuid,
                entity_type: entityType,
                status: 'conflict',
                server_id: existing.id,
                server_version: existing.version,
                server_record: existing,
                message: 'Data telah diubah di perangkat lain. Pilih versi yang ingin dipertahankan.',
              });
            }
            continue;
          }

          const ownedCycle = findOwnedCycle(db, p.cycle_id || existing.cycle_id, req.user.id);
          if (!ownedCycle) {
            results.push({ client_uuid: clientUuid, entity_type: entityType, status: 'error', message: 'Siklus tidak valid' });
            continue;
          }

          const newVersion = updateSyncRecord(db, entityType, existing.id, ownedCycle.id, p);
          results.push({
            client_uuid: clientUuid,
            entity_type: entityType,
            status: 'synced',
            server_id: existing.id,
            version: newVersion,
          });
        } else if (action === 'delete') {
          const existing =
            (op.server_id ? findOwnedCycleRecord(db, table, op.server_id, req.user.id) : null) ||
            db.prepare(`SELECT * FROM ${table} WHERE client_uuid = ?`).get(clientUuid);
          if (existing) {
            db.prepare(`DELETE FROM ${table} WHERE id = ?`).run(existing.id);
          }
          results.push({
            client_uuid: clientUuid,
            entity_type: entityType,
            status: 'synced',
            server_id: existing?.id || op.server_id || null,
          });
        }
      }
      db.exec('COMMIT;');
    } catch (err) {
      db.exec('ROLLBACK;');
      throw err;
    }

    return sendSuccess(res, 'Sinkronisasi offline selesai diproses', { results });
  });

  return router;
}

function insertSyncRecord(db, entityType, cycleId, p, clientUuid) {
  switch (entityType) {
    case 'cost': {
      const qty = Number(p.quantity || 1);
      const unitPrice = Number(p.unit_price || 0);
      const totalAmount = Number((qty * unitPrice).toFixed(2));
      const res = db
        .prepare(
          `INSERT INTO production_costs (cycle_id, cost_date, category, item_name, quantity, unit, unit_price, total_amount, notes, client_uuid, version)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1)`
        )
        .run(cycleId, p.cost_date, p.category, p.item_name, qty, p.unit || 'unit', unitPrice, totalAmount, p.notes || null, clientUuid);
      return Number(res.lastInsertRowid);
    }
    case 'feeding': {
      const res = db
        .prepare(
          `INSERT INTO feedings (cycle_id, feed_date, feed_time, feed_type, feed_kg, feed_cost, notes, client_uuid, version)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1)`
        )
        .run(cycleId, p.feed_date, p.feed_time, p.feed_type, Number(p.feed_kg), Number(p.feed_cost || 0), p.notes || null, clientUuid);
      return Number(res.lastInsertRowid);
    }
    case 'sampling': {
      const res = db
        .prepare(
          `INSERT INTO samplings (cycle_id, sampling_date, sample_count, avg_weight_gram, avg_length_cm, notes, client_uuid, version)
           VALUES (?, ?, ?, ?, ?, ?, ?, 1)`
        )
        .run(cycleId, p.sampling_date, Number(p.sample_count), Number(p.avg_weight_gram), Number(p.avg_length_cm || 0), p.notes || null, clientUuid);
      return Number(res.lastInsertRowid);
    }
    case 'mortality': {
      const res = db
        .prepare(
          `INSERT INTO mortalities (cycle_id, mortality_date, dead_count, cause, notes, client_uuid, version)
           VALUES (?, ?, ?, ?, ?, ?, 1)`
        )
        .run(cycleId, p.mortality_date, Number(p.dead_count), p.cause || null, p.notes || null, clientUuid);
      return Number(res.lastInsertRowid);
    }
    default:
      throw new Error(`Unsupported offline entity: ${entityType}`);
  }
}

function updateSyncRecord(db, entityType, id, cycleId, p) {
  switch (entityType) {
    case 'cost': {
      const qty = Number(p.quantity || 1);
      const unitPrice = Number(p.unit_price || 0);
      const totalAmount = Number((qty * unitPrice).toFixed(2));
      db.prepare(
        `UPDATE production_costs
         SET cycle_id = ?, cost_date = ?, category = ?, item_name = ?, quantity = ?, unit = ?,
             unit_price = ?, total_amount = ?, notes = ?, version = version + 1, updated_at = CURRENT_TIMESTAMP
         WHERE id = ?`
      ).run(cycleId, p.cost_date, p.category, p.item_name, qty, p.unit || 'unit', unitPrice, totalAmount, p.notes || null, id);
      return db.prepare('SELECT version FROM production_costs WHERE id = ?').get(id).version;
    }
    case 'feeding': {
      db.prepare(
        `UPDATE feedings
         SET cycle_id = ?, feed_date = ?, feed_time = ?, feed_type = ?, feed_kg = ?, feed_cost = ?,
             notes = ?, version = version + 1, updated_at = CURRENT_TIMESTAMP
         WHERE id = ?`
      ).run(cycleId, p.feed_date, p.feed_time, p.feed_type, Number(p.feed_kg), Number(p.feed_cost || 0), p.notes || null, id);
      return db.prepare('SELECT version FROM feedings WHERE id = ?').get(id).version;
    }
    case 'sampling': {
      db.prepare(
        `UPDATE samplings
         SET cycle_id = ?, sampling_date = ?, sample_count = ?, avg_weight_gram = ?, avg_length_cm = ?,
             notes = ?, version = version + 1, updated_at = CURRENT_TIMESTAMP
         WHERE id = ?`
      ).run(cycleId, p.sampling_date, Number(p.sample_count), Number(p.avg_weight_gram), Number(p.avg_length_cm || 0), p.notes || null, id);
      return db.prepare('SELECT version FROM samplings WHERE id = ?').get(id).version;
    }
    case 'mortality': {
      db.prepare(
        `UPDATE mortalities
         SET cycle_id = ?, mortality_date = ?, dead_count = ?, cause = ?, notes = ?,
             version = version + 1, updated_at = CURRENT_TIMESTAMP
         WHERE id = ?`
      ).run(cycleId, p.mortality_date, Number(p.dead_count), p.cause || null, p.notes || null, id);
      return db.prepare('SELECT version FROM mortalities WHERE id = ?').get(id).version;
    }
    default:
      throw new Error(`Unsupported offline entity: ${entityType}`);
  }
}

module.exports = createSyncRouter;
