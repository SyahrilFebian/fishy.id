const fs = require('fs');
const path = require('path');
const { DatabaseSync } = require('node:sqlite');
const bcrypt = require('bcryptjs');

function hasColumn(db, tableName, columnName) {
  const cols = db.prepare(`PRAGMA table_info(${tableName})`).all();
  return cols.some((c) => c.name === columnName);
}

function addColumnIfMissing(db, tableName, columnName, definition) {
  if (!hasColumn(db, tableName, columnName)) {
    db.exec(`ALTER TABLE ${tableName} ADD COLUMN ${columnName} ${definition};`);
  }
}

function migrateCyclesTableIfNeeded(db) {
  const tableMeta = db
    .prepare("SELECT sql FROM sqlite_master WHERE type='table' AND name='cycles'")
    .get();
  const needsStatusUpgrade = tableMeta && tableMeta.sql && !tableMeta.sql.includes("'preparation'");
  if (needsStatusUpgrade) {
    db.exec('PRAGMA foreign_keys = OFF;');
    db.exec(`
      CREATE TABLE cycles_new (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        pond_id INTEGER NOT NULL,
        cycle_code TEXT NOT NULL,
        name TEXT NOT NULL DEFAULT '',
        start_date TEXT NOT NULL,
        end_date TEXT,
        initial_stock_count INTEGER NOT NULL,
        initial_seed_weight_kg REAL NOT NULL DEFAULT 0,
        pond_condition TEXT NOT NULL DEFAULT 'Baik',
        status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('preparation', 'active', 'harvested', 'closed')),
        created_at TEXT DEFAULT CURRENT_TIMESTAMP,
        updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
        FOREIGN KEY (pond_id) REFERENCES ponds(id) ON DELETE CASCADE
      );
      INSERT INTO cycles_new (
        id, pond_id, cycle_code, name, start_date, end_date,
        initial_stock_count, initial_seed_weight_kg, pond_condition, status, created_at, updated_at
      )
      SELECT
        id, pond_id, cycle_code, COALESCE(NULLIF(name, ''), cycle_code),
        start_date, end_date, initial_stock_count, initial_seed_weight_kg,
        'Baik', status, created_at, updated_at
      FROM cycles;
      DROP TABLE cycles;
      ALTER TABLE cycles_new RENAME TO cycles;
    `);
    db.exec('PRAGMA foreign_keys = ON;');
  } else {
    addColumnIfMissing(db, 'cycles', 'pond_condition', "TEXT NOT NULL DEFAULT 'Baik'");
  }
}

function migrateLegacyTables(db) {
  addColumnIfMissing(db, 'users', 'role', "TEXT NOT NULL DEFAULT 'pembudidaya'");
  addColumnIfMissing(db, 'locations', 'description', 'TEXT');
  addColumnIfMissing(db, 'ponds', 'code', "TEXT NOT NULL DEFAULT ''");
  addColumnIfMissing(db, 'cycles', 'name', "TEXT NOT NULL DEFAULT ''");
  addColumnIfMissing(db, 'harvests', 'fish_count', 'INTEGER NOT NULL DEFAULT 0');
  addColumnIfMissing(db, 'feedings', 'feed_cost', 'REAL NOT NULL DEFAULT 0');

  // Backfill codes/names for any legacy rows
  db.exec(`UPDATE ponds SET code = 'KLM-' || id WHERE code = '' OR code IS NULL;`);
  db.exec(`UPDATE cycles SET name = cycle_code WHERE name = '' OR name IS NULL;`);

  // Rebuild production_costs if legacy schema lacks unit_price/item_name
  if (!hasColumn(db, 'production_costs', 'unit_price')) {
    db.exec('PRAGMA foreign_keys = OFF;');
    db.exec(`
      CREATE TABLE production_costs_new (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        cycle_id INTEGER NOT NULL,
        cost_date TEXT NOT NULL,
        category TEXT NOT NULL CHECK (category IN ('seed', 'feed', 'medicine', 'support', 'other')),
        item_name TEXT NOT NULL,
        quantity REAL NOT NULL DEFAULT 1,
        unit TEXT NOT NULL DEFAULT 'unit',
        unit_price REAL NOT NULL DEFAULT 0,
        total_amount REAL NOT NULL,
        notes TEXT,
        client_uuid TEXT,
        version INTEGER NOT NULL DEFAULT 1,
        created_at TEXT DEFAULT CURRENT_TIMESTAMP,
        updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
        FOREIGN KEY (cycle_id) REFERENCES cycles(id) ON DELETE CASCADE
      );
      INSERT INTO production_costs_new (id, cycle_id, cost_date, category, item_name, quantity, unit, unit_price, total_amount, notes, created_at, updated_at)
      SELECT id, cycle_id, cost_date,
             CASE WHEN category = 'operational' THEN 'other' ELSE category END,
             description, quantity, unit,
             CASE WHEN quantity > 0 THEN ROUND(total_amount / quantity, 2) ELSE total_amount END,
             total_amount, NULL, created_at, updated_at
      FROM production_costs;
      DROP TABLE production_costs;
      ALTER TABLE production_costs_new RENAME TO production_costs;
    `);
    db.exec('PRAGMA foreign_keys = ON;');
  }

  migrateCyclesTableIfNeeded(db);

  // Add offline sync deduplication & optimistic version columns across operational tables
  const syncTables = ['production_costs', 'feedings', 'samplings', 'mortalities', 'harvests', 'sales'];
  for (const tbl of syncTables) {
    addColumnIfMissing(db, tbl, 'client_uuid', 'TEXT');
    addColumnIfMissing(db, tbl, 'version', 'INTEGER NOT NULL DEFAULT 1');
    db.exec(
      `CREATE UNIQUE INDEX IF NOT EXISTS idx_${tbl}_client_uuid ON ${tbl}(client_uuid) WHERE client_uuid IS NOT NULL;`
    );
  }
}

function initDatabase(dbPath) {
  if (dbPath !== ':memory:') {
    const dir = path.dirname(dbPath);
    fs.mkdirSync(dir, { recursive: true });
  }

  const db = new DatabaseSync(dbPath);
  db.exec('PRAGMA foreign_keys = ON;');

  db.exec(`
    CREATE TABLE IF NOT EXISTS users (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      name TEXT NOT NULL,
      email TEXT NOT NULL UNIQUE,
      password_hash TEXT NOT NULL,
      phone TEXT,
      role TEXT NOT NULL DEFAULT 'pembudidaya',
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      updated_at TEXT DEFAULT CURRENT_TIMESTAMP
    );

    CREATE TABLE IF NOT EXISTS locations (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      user_id INTEGER NOT NULL,
      name TEXT NOT NULL,
      address TEXT,
      description TEXT,
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS ponds (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      location_id INTEGER NOT NULL,
      code TEXT NOT NULL DEFAULT '',
      name TEXT NOT NULL,
      pond_type TEXT NOT NULL DEFAULT 'terpal' CHECK (pond_type IN ('terpal', 'beton', 'tanah', 'bioflok')),
      area_m2 REAL NOT NULL,
      capacity_fish INTEGER NOT NULL DEFAULT 0,
      status TEXT NOT NULL DEFAULT 'empty' CHECK (status IN ('active', 'maintenance', 'empty')),
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (location_id) REFERENCES locations(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS cycles (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      pond_id INTEGER NOT NULL,
      cycle_code TEXT NOT NULL,
      name TEXT NOT NULL DEFAULT '',
      start_date TEXT NOT NULL,
      end_date TEXT,
      initial_stock_count INTEGER NOT NULL,
      initial_seed_weight_kg REAL NOT NULL DEFAULT 0,
      pond_condition TEXT NOT NULL DEFAULT 'Baik',
      status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('preparation', 'active', 'harvested', 'closed')),
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (pond_id) REFERENCES ponds(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS production_costs (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      cycle_id INTEGER NOT NULL,
      cost_date TEXT NOT NULL,
      category TEXT NOT NULL CHECK (category IN ('seed', 'feed', 'medicine', 'support', 'other')),
      item_name TEXT NOT NULL,
      quantity REAL NOT NULL DEFAULT 1,
      unit TEXT NOT NULL DEFAULT 'unit',
      unit_price REAL NOT NULL DEFAULT 0,
      total_amount REAL NOT NULL,
      notes TEXT,
      client_uuid TEXT,
      version INTEGER NOT NULL DEFAULT 1,
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (cycle_id) REFERENCES cycles(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS feedings (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      cycle_id INTEGER NOT NULL,
      feed_date TEXT NOT NULL,
      feed_time TEXT NOT NULL,
      feed_type TEXT NOT NULL,
      feed_kg REAL NOT NULL,
      feed_cost REAL NOT NULL DEFAULT 0,
      notes TEXT,
      client_uuid TEXT,
      version INTEGER NOT NULL DEFAULT 1,
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (cycle_id) REFERENCES cycles(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS samplings (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      cycle_id INTEGER NOT NULL,
      sampling_date TEXT NOT NULL,
      sample_count INTEGER NOT NULL,
      avg_weight_gram REAL NOT NULL,
      avg_length_cm REAL NOT NULL DEFAULT 0,
      notes TEXT,
      client_uuid TEXT,
      version INTEGER NOT NULL DEFAULT 1,
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (cycle_id) REFERENCES cycles(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS mortalities (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      cycle_id INTEGER NOT NULL,
      mortality_date TEXT NOT NULL,
      dead_count INTEGER NOT NULL,
      cause TEXT,
      notes TEXT,
      client_uuid TEXT,
      version INTEGER NOT NULL DEFAULT 1,
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (cycle_id) REFERENCES cycles(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS harvests (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      cycle_id INTEGER NOT NULL,
      harvest_date TEXT NOT NULL,
      fish_count INTEGER NOT NULL DEFAULT 0,
      total_weight_kg REAL NOT NULL,
      price_per_kg REAL NOT NULL,
      total_revenue REAL NOT NULL,
      buyer_name TEXT,
      notes TEXT,
      client_uuid TEXT,
      version INTEGER NOT NULL DEFAULT 1,
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (cycle_id) REFERENCES cycles(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS sales (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      cycle_id INTEGER NOT NULL,
      sale_date TEXT NOT NULL,
      buyer_name TEXT NOT NULL,
      fish_count INTEGER NOT NULL DEFAULT 0,
      weight_kg REAL NOT NULL,
      price_per_kg REAL NOT NULL,
      total_payment REAL NOT NULL,
      notes TEXT,
      client_uuid TEXT,
      version INTEGER NOT NULL DEFAULT 1,
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (cycle_id) REFERENCES cycles(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS subscriptions (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      user_id INTEGER NOT NULL UNIQUE,
      plan TEXT NOT NULL DEFAULT 'free' CHECK (plan IN ('free', 'premium')),
      status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'expired')),
      trial_started_at TEXT NOT NULL,
      trial_ends_at TEXT NOT NULL,
      premium_started_at TEXT,
      premium_expires_at TEXT,
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS subscription_transactions (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      user_id INTEGER NOT NULL,
      plan_code TEXT NOT NULL,
      amount REAL NOT NULL DEFAULT 0,
      status TEXT NOT NULL DEFAULT 'paid',
      notes TEXT,
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS chatbot_drafts (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      user_id INTEGER NOT NULL,
      source TEXT NOT NULL DEFAULT 'app' CHECK (source IN ('app', 'whatsapp')),
      raw_message TEXT NOT NULL,
      record_type TEXT,
      status TEXT NOT NULL DEFAULT 'needs_clarification' CHECK (status IN ('needs_clarification', 'awaiting_confirmation', 'confirmed', 'cancelled')),
      payload_json TEXT NOT NULL,
      missing_fields_json TEXT NOT NULL DEFAULT '[]',
      summary_text TEXT NOT NULL DEFAULT '',
      created_record_id INTEGER,
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      updated_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS chatbot_messages (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      user_id INTEGER NOT NULL,
      draft_id INTEGER,
      source TEXT NOT NULL DEFAULT 'app' CHECK (source IN ('app', 'whatsapp')),
      sender TEXT NOT NULL CHECK (sender IN ('user', 'bot')),
      message_text TEXT NOT NULL,
      metadata_json TEXT,
      created_at TEXT DEFAULT CURRENT_TIMESTAMP,
      FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
      FOREIGN KEY (draft_id) REFERENCES chatbot_drafts(id) ON DELETE SET NULL
    );
  `);

  migrateLegacyTables(db);
  return db;
}

function ensureUserSubscription(db, userId) {
  const existing = db.prepare('SELECT * FROM subscriptions WHERE user_id = ?').get(Number(userId));
  if (existing) return existing;

  const now = new Date();
  const trialEnd = new Date(now.getTime() + 60 * 24 * 60 * 60 * 1000);
  db.prepare(
    `INSERT INTO subscriptions (user_id, plan, status, trial_started_at, trial_ends_at)
     VALUES (?, 'free', 'active', ?, ?)`
  ).run(Number(userId), now.toISOString(), trialEnd.toISOString());

  return db.prepare('SELECT * FROM subscriptions WHERE user_id = ?').get(Number(userId));
}

function seedDemoData(db) {
  const existingUsers = db.prepare('SELECT COUNT(*) AS total FROM users').get();
  if (existingUsers.total === 0) {
    const passwordHash = bcrypt.hashSync('Password123!', 10);
    const userId = Number(
      db.prepare("INSERT INTO users (name, email, password_hash, phone, role) VALUES (?, ?, ?, ?, 'pembudidaya')")
        .run('Budi Santoso', 'budi@nilaku.id', passwordHash, '081234567890').lastInsertRowid
    );
    ensureUserSubscription(db, userId);

    const loc1 = Number(
      db.prepare('INSERT INTO locations (user_id, name, address, description) VALUES (?, ?, ?, ?)')
        .run(userId, 'Tambak Sleman Utara', 'Jl. Kaliurang Km 14, Sleman', 'Sentra budidaya nila sistem terpal dan bioflok').lastInsertRowid
    );
    const loc2 = Number(
      db.prepare('INSERT INTO locations (user_id, name, address, description) VALUES (?, ?, ?, ?)')
        .run(userId, 'Kolam Bantul Selatan', 'Desa Trimulyo, Jetis, Bantul', 'Kolam beton pembesaran nila merah').lastInsertRowid
    );

    const pond1 = Number(
      db.prepare(
        'INSERT INTO ponds (location_id, code, name, pond_type, area_m2, capacity_fish, status) VALUES (?, ?, ?, ?, ?, ?, ?)'
      ).run(loc1, 'KLM-A1', 'Kolam Terpal A1', 'terpal', 24.0, 2000, 'active').lastInsertRowid
    );
    const pond2 = Number(
      db.prepare(
        'INSERT INTO ponds (location_id, code, name, pond_type, area_m2, capacity_fish, status) VALUES (?, ?, ?, ?, ?, ?, ?)'
      ).run(loc1, 'KLM-B1', 'Kolam Bioflok B1', 'bioflok', 19.6, 2500, 'active').lastInsertRowid
    );
    db.prepare(
      'INSERT INTO ponds (location_id, code, name, pond_type, area_m2, capacity_fish, status) VALUES (?, ?, ?, ?, ?, ?, ?)'
    ).run(loc2, 'KLM-C1', 'Kolam Beton C1', 'beton', 40.0, 3500, 'empty');

    const cycle1 = Number(
      db.prepare(
        'INSERT INTO cycles (pond_id, cycle_code, name, start_date, end_date, initial_stock_count, initial_seed_weight_kg, pond_condition, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)'
      ).run(pond1, 'SIKLUS-A1-2026-01', 'Siklus Panen A1 Batch 1', '2026-08-01', '2026-11-05', 2000, 20.0, 'Air Jernih, pH 7.2', 'harvested').lastInsertRowid
    );
    const cycle2 = Number(
      db.prepare(
        'INSERT INTO cycles (pond_id, cycle_code, name, start_date, initial_stock_count, initial_seed_weight_kg, pond_condition, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?)'
      ).run(pond2, 'SIKLUS-B1-2026-02', 'Siklus Bioflok B1 Aktif', '2026-10-01', 2500, 25.0, 'Flok Stabil, Aerasi Optimal', 'active').lastInsertRowid
    );

    const insertCost = db.prepare(
      'INSERT INTO production_costs (cycle_id, cost_date, category, item_name, quantity, unit, unit_price, total_amount, notes) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)'
    );
    insertCost.run(cycle1, '2026-08-01', 'seed', 'Benih Nila Kekar 5-7 cm', 2000, 'ekor', 600, 1200000, 'Tebar awal siklus 1');
    insertCost.run(cycle1, '2026-09-10', 'feed', 'Pelet Hi-Pro 30%', 540, 'kg', 12000, 6480000, '18 sak pakan pembesaran');
    insertCost.run(cycle1, '2026-08-15', 'medicine', 'Probiotik EM4 & Vitamin', 4, 'liter', 80000, 320000, 'Menjaga kualitas air');
    insertCost.run(cycle1, '2026-08-20', 'support', 'Jaring Pengaman & Aerator', 1, 'paket', 250000, 250000, 'Perlengkapan kolam');
    insertCost.run(cycle2, '2026-10-01', 'seed', 'Benih Nila Merah Unggul', 2500, 'ekor', 600, 1500000, 'Tebar awal bioflok');
    insertCost.run(cycle2, '2026-10-20', 'feed', 'Pelet Apung Awal 781-2', 240, 'kg', 12000, 2880000, '8 sak pakan awal');

    const insertHarvest = db.prepare(
      'INSERT INTO harvests (cycle_id, harvest_date, fish_count, total_weight_kg, price_per_kg, total_revenue, buyer_name, notes) VALUES (?, ?, ?, ?, ?, ?, ?, ?)'
    );
    insertHarvest.run(cycle1, '2026-11-05', 1840, 500.0, 28000, 14000000, 'Pengepul Sleman Jaya', 'Panen total siklus 1');
  }

  // Ensure every existing user has a subscription record
  const users = db.prepare('SELECT id FROM users').all();
  for (const u of users) {
    ensureUserSubscription(db, u.id);
  }

  // Ensure new module tables have realistic demo rows even on migrated DBs
  const anyCycle = db.prepare('SELECT id FROM cycles ORDER BY id ASC LIMIT 1').get();
  if (!anyCycle) return;
  const cycleIds = db.prepare('SELECT id FROM cycles ORDER BY id ASC').all().map((r) => r.id);
  const c1 = cycleIds[0];
  const c2 = cycleIds[1] || c1;

  if (db.prepare('SELECT COUNT(*) AS cnt FROM feedings').get().cnt === 0) {
    const insFeed = db.prepare(
      'INSERT INTO feedings (cycle_id, feed_date, feed_time, feed_type, feed_kg, feed_cost, notes) VALUES (?, ?, ?, ?, ?, ?, ?)'
    );
    insFeed.run(c1, '2026-09-01', '07:30', 'Pelet Hi-Pro 781-2', 6.5, 78000, 'Pemberian pakan pagi');
    insFeed.run(c1, '2026-09-01', '16:30', 'Pelet Hi-Pro 781-2', 7.0, 84000, 'Nafsu makan sangat baik');
    insFeed.run(c2, '2026-11-10', '08:00', 'Pelet Apung 781-1', 5.2, 62400, 'Pakan rutin pagi');
    insFeed.run(c2, '2026-11-11', '08:00', 'Pelet Apung 781-2', 5.5, 66000, 'Transisi ukuran pelet');
  }

  if (db.prepare('SELECT COUNT(*) AS cnt FROM samplings').get().cnt === 0) {
    const insSamp = db.prepare(
      'INSERT INTO samplings (cycle_id, sampling_date, sample_count, avg_weight_gram, avg_length_cm, notes) VALUES (?, ?, ?, ?, ?, ?)'
    );
    insSamp.run(c1, '2026-08-15', 30, 32.5, 11.2, 'Minggu ke-2 pasca tebar');
    insSamp.run(c1, '2026-09-15', 30, 125.0, 17.5, 'Pertumbuhan sesuai target');
    insSamp.run(c1, '2026-10-15', 30, 235.0, 22.4, 'Mendekati ukuran konsumsi');
    insSamp.run(c1, '2026-11-01', 30, 285.0, 24.8, 'Siap panen');
    insSamp.run(c2, '2026-10-20', 25, 42.0, 12.4, 'Sampling awal bioflok');
    insSamp.run(c2, '2026-11-10', 25, 98.0, 16.0, 'Respon pakan bagus');
  }

  if (db.prepare('SELECT COUNT(*) AS cnt FROM mortalities').get().cnt === 0) {
    const insMort = db.prepare(
      'INSERT INTO mortalities (cycle_id, mortality_date, dead_count, cause, notes) VALUES (?, ?, ?, ?, ?)'
    );
    insMort.run(c1, '2026-08-05', 35, 'Stres adaptasi tebar', 'Sudah dilakukan pergantian air');
    insMort.run(c1, '2026-09-20', 25, 'Perubahan suhu malam', 'Penambahan probiotik');
    insMort.run(c2, '2026-10-08', 20, 'Adaptasi awal', 'Kondisi kolam stabil kembali');
  }

  if (db.prepare('SELECT COUNT(*) AS cnt FROM sales').get().cnt === 0) {
    const insSale = db.prepare(
      'INSERT INTO sales (cycle_id, sale_date, buyer_name, fish_count, weight_kg, price_per_kg, total_payment, notes) VALUES (?, ?, ?, ?, ?, ?, ?, ?)'
    );
    insSale.run(c1, '2026-11-05', 'RM Nila Bakar Jogja', 1100, 300.0, 29000, 8700000, 'Pengiriman gelombang 1 lunas');
    insSale.run(c1, '2026-11-06', 'Pasar Induk Sleman', 740, 200.0, 28000, 5600000, 'Penjualan tunai');
  }
}

module.exports = {
  initDatabase,
  seedDemoData,
  ensureUserSubscription,
};
