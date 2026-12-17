function findOwnedLocation(db, locationId, userId) {
  return db
    .prepare('SELECT * FROM locations WHERE id = ? AND user_id = ?')
    .get(Number(locationId), Number(userId));
}

function findOwnedPond(db, pondId, userId) {
  return db
    .prepare(
      `SELECT p.*, l.name AS location_name
       FROM ponds p
       JOIN locations l ON l.id = p.location_id
       WHERE p.id = ? AND l.user_id = ?`
    )
    .get(Number(pondId), Number(userId));
}

function findOwnedCycle(db, cycleId, userId) {
  return db
    .prepare(
      `SELECT c.*, p.name AS pond_name, p.code AS pond_code, p.location_id, l.name AS location_name
       FROM cycles c
       JOIN ponds p ON p.id = c.pond_id
       JOIN locations l ON l.id = p.location_id
       WHERE c.id = ? AND l.user_id = ?`
    )
    .get(Number(cycleId), Number(userId));
}

const ALLOWED_CYCLE_TABLES = new Set([
  'production_costs',
  'feedings',
  'samplings',
  'mortalities',
  'harvests',
  'sales',
]);

function findOwnedCycleRecord(db, tableName, recordId, userId) {
  if (!ALLOWED_CYCLE_TABLES.has(tableName)) {
    throw new Error(`Unsupported table: ${tableName}`);
  }
  return db
    .prepare(
      `SELECT t.*
       FROM ${tableName} t
       JOIN cycles c ON c.id = t.cycle_id
       JOIN ponds p ON p.id = c.pond_id
       JOIN locations l ON l.id = p.location_id
       WHERE t.id = ? AND l.user_id = ?`
    )
    .get(Number(recordId), Number(userId));
}

/**
 * Builds SQL WHERE clauses for queries joining cycles (c), ponds (p), locations (l).
 */
function buildScopeFilters(userId, query = {}, dateColumn = null) {
  const clauses = ['l.user_id = ?'];
  const params = [userId];

  if (query.location_id) {
    clauses.push('p.location_id = ?');
    params.push(Number(query.location_id));
  }
  if (query.pond_id) {
    clauses.push('c.pond_id = ?');
    params.push(Number(query.pond_id));
  }
  if (query.cycle_id) {
    clauses.push('c.id = ?');
    params.push(Number(query.cycle_id));
  }
  if (dateColumn && query.start_date) {
    clauses.push(`${dateColumn} >= ?`);
    params.push(String(query.start_date));
  }
  if (dateColumn && query.end_date) {
    clauses.push(`${dateColumn} <= ?`);
    params.push(String(query.end_date));
  }

  return { whereSql: clauses.join(' AND '), params };
}

module.exports = {
  findOwnedLocation,
  findOwnedPond,
  findOwnedCycle,
  findOwnedCycleRecord,
  buildScopeFilters,
};
