const test = require('node:test');
const assert = require('node:assert/strict');
const { createApp } = require('../src/app');

async function startTestServer() {
  const { app, db } = createApp({ dbPath: ':memory:', seed: true });
  const server = await new Promise((resolve) => {
    const s = app.listen(0, '127.0.0.1', () => resolve(s));
  });
  const { port } = server.address();
  const baseUrl = `http://127.0.0.1:${port}/api/v1`;
  return { server, db, baseUrl };
}

async function apiFetch(baseUrl, path, { method = 'GET', token = null, body = null } = {}) {
  const headers = { Accept: 'application/json' };
  if (body !== null) headers['Content-Type'] = 'application/json';
  if (token) headers.Authorization = `Bearer ${token}`;

  const res = await fetch(`${baseUrl}${path}`, {
    method,
    headers,
    body: body !== null ? JSON.stringify(body) : undefined,
  });
  const json = await res.json();
  return { status: res.status, json };
}

test('Nila-ku Full 14-Module REST API Integration Test', async (t) => {
  const { server, db, baseUrl } = await startTestServer();
  t.after(() => {
    server.close();
    db.close();
  });

  // 1. Login seeded demo user & verify Dashboard + Reports
  const login = await apiFetch(baseUrl, '/auth/login', {
    method: 'POST',
    body: { email: 'budi@nilaku.id', password: 'Password123!' },
  });
  assert.equal(login.status, 200);
  const demoToken = login.json.data.token;

  const summary = await apiFetch(baseUrl, '/dashboard/summary', { token: demoToken });
  assert.equal(summary.status, 200);
  assert.equal(summary.json.data.total_locations, 2);
  assert.equal(summary.json.data.total_ponds, 3);
  assert.equal(summary.json.data.total_harvest_kg, 500);
  assert.equal(summary.json.data.total_sales_revenue, 14300000);
  assert.equal(summary.json.data.total_cost, 12630000);
  assert.ok(summary.json.data.cost_by_category.length >= 4);
  assert.ok(summary.json.data.growth_series.length >= 4);

  const report = await apiFetch(baseUrl, '/reports?type=all', { token: demoToken });
  assert.equal(report.status, 200);
  assert.ok(report.json.data.comparisons.length >= 2);
  assert.ok(report.json.data.sales.length >= 2);

  // 2. Register fresh user and test full CRUD lifecycle across all entities
  const reg = await apiFetch(baseUrl, '/auth/register', {
    method: 'POST',
    body: { name: 'Siti', email: 'siti@nilaku.id', password: 'Password123!' },
  });
  assert.equal(reg.status, 201);
  const token = reg.json.data.token;

  // Location CRUD
  const locCreate = await apiFetch(baseUrl, '/locations', {
    method: 'POST',
    token,
    body: { name: 'Tambak Baru', address: 'Jl. Magelang', description: 'Kolam bioflok' },
  });
  assert.equal(locCreate.status, 201);
  const locationId = locCreate.json.data.id;

  // Pond CRUD (with code)
  const pondCreate = await apiFetch(baseUrl, '/ponds', {
    method: 'POST',
    token,
    body: {
      location_id: locationId,
      code: 'KLM-U1',
      name: 'Kolam Uji 1',
      pond_type: 'bioflok',
      area_m2: 20,
      capacity_fish: 1500,
      status: 'active',
    },
  });
  assert.equal(pondCreate.status, 201);
  const pondId = pondCreate.json.data.id;

  const locDetail = await apiFetch(baseUrl, `/locations/${locationId}`, { token });
  assert.equal(locDetail.json.data.pond_count, 1);

  // Cycle CRUD
  const cycleCreate = await apiFetch(baseUrl, '/cycles', {
    method: 'POST',
    token,
    body: {
      pond_id: pondId,
      cycle_code: 'SIK-01',
      name: 'Siklus Perdana',
      start_date: '2026-09-01',
      initial_stock_count: 1000,
      initial_seed_weight_kg: 10,
      status: 'active',
    },
  });
  assert.equal(cycleCreate.status, 201);
  const cycleId = cycleCreate.json.data.id;

  // Cost CRUD (auto total = quantity * unit_price = 50 * 12000 = 600000)
  const costCreate = await apiFetch(baseUrl, '/costs', {
    method: 'POST',
    token,
    body: {
      cycle_id: cycleId,
      cost_date: '2026-09-02',
      category: 'feed',
      item_name: 'Pelet 781-2',
      quantity: 50,
      unit: 'kg',
      unit_price: 12000,
      notes: 'Pakan bulan 1',
    },
  });
  assert.equal(costCreate.status, 201);
  assert.equal(costCreate.json.data.total_amount, 600000);

  // Feeding CRUD
  const feedCreate = await apiFetch(baseUrl, '/feedings', {
    method: 'POST',
    token,
    body: {
      cycle_id: cycleId,
      feed_date: '2026-09-03',
      feed_time: '07:30',
      feed_type: 'Pelet 781-2',
      feed_kg: 3.5,
      notes: 'Pagi',
    },
  });
  assert.equal(feedCreate.status, 201);

  // Sampling CRUD
  const sampCreate = await apiFetch(baseUrl, '/samplings', {
    method: 'POST',
    token,
    body: {
      cycle_id: cycleId,
      sampling_date: '2026-09-15',
      sample_count: 20,
      avg_weight_gram: 85.5,
      avg_length_cm: 15.2,
    },
  });
  assert.equal(sampCreate.status, 201);

  // Mortality CRUD & remaining population check (1000 - 40 = 960)
  const mortCreate = await apiFetch(baseUrl, '/mortalities', {
    method: 'POST',
    token,
    body: {
      cycle_id: cycleId,
      mortality_date: '2026-09-10',
      dead_count: 40,
      cause: 'Adaptasi',
    },
  });
  assert.equal(mortCreate.status, 201);

  const mortList = await apiFetch(baseUrl, `/mortalities?cycle_id=${cycleId}`, { token });
  assert.equal(mortList.json.data.summary.total_mortality, 40);
  assert.equal(mortList.json.data.summary.remaining_population, 960);

  // Harvest CRUD (250 * 28000 = 7000000)
  const harvCreate = await apiFetch(baseUrl, '/harvests', {
    method: 'POST',
    token,
    body: {
      cycle_id: cycleId,
      harvest_date: '2026-11-20',
      fish_count: 900,
      total_weight_kg: 250,
      price_per_kg: 28000,
    },
  });
  assert.equal(harvCreate.status, 201);
  assert.equal(harvCreate.json.data.total_revenue, 7000000);

  // Sale CRUD (250 * 30000 = 7500000)
  const saleCreate = await apiFetch(baseUrl, '/sales', {
    method: 'POST',
    token,
    body: {
      cycle_id: cycleId,
      sale_date: '2026-11-21',
      buyer_name: 'Warung Nila',
      fish_count: 900,
      weight_kg: 250,
      price_per_kg: 30000,
    },
  });
  assert.equal(saleCreate.status, 201);
  assert.equal(saleCreate.json.data.total_payment, 7500000);

  // Compare endpoint & cycle summary math check:
  // Cost = 600,000, Harvest = 250 kg -> HPP/kg = 2,400, Profit = 7,500,000 - 600,000 = 6,900,000
  const compare = await apiFetch(baseUrl, `/cycles/compare?cycle_ids=${cycleId}`, { token });
  assert.equal(compare.status, 200);
  assert.equal(compare.json.data[0].hpp_per_kg, 2400);
  assert.equal(compare.json.data[0].estimated_profit, 6900000);

  // 3. Cycle preparation status & pond_condition
  const pond2Create = await apiFetch(baseUrl, '/ponds', {
    method: 'POST',
    token,
    body: {
      location_id: locationId,
      code: 'KLM-B',
      name: 'Kolam B',
      pond_type: 'bioflok',
      area_m2: 25,
      capacity_fish: 2000,
      status: 'active',
    },
  });
  assert.equal(pond2Create.status, 201);
  const pondBId = pond2Create.json.data.id;

  const prepCycle = await apiFetch(baseUrl, '/cycles', {
    method: 'POST',
    token,
    body: {
      pond_id: pondBId,
      cycle_code: 'SIK-B1',
      name: 'Persiapan Kolam B',
      start_date: '2026-12-01',
      initial_stock_count: 1500,
      initial_seed_weight_kg: 15,
      pond_condition: 'Sterilisasi & Probiotik',
      status: 'preparation',
    },
  });
  assert.equal(prepCycle.status, 201);
  assert.equal(prepCycle.json.data.status, 'preparation');
  assert.equal(prepCycle.json.data.pond_condition, 'Sterilisasi & Probiotik');

  // 4. Freemium Pond Limit (Free max 2 ponds -> 3rd pond blocked with 403)
  const pond3Blocked = await apiFetch(baseUrl, '/ponds', {
    method: 'POST',
    token,
    body: {
      location_id: locationId,
      code: 'KLM-C',
      name: 'Kolam C',
      pond_type: 'tanah',
      area_m2: 30,
      capacity_fish: 2000,
      status: 'empty',
    },
  });
  assert.equal(pond3Blocked.status, 403);

  // 5. Chatbot natural language parsing, clarification & confirmation
  const chatMissingPond = await apiFetch(baseUrl, '/chatbot/message', {
    method: 'POST',
    token,
    body: { message: 'Pakan 10 kg, Rp100.000' },
  });
  assert.equal(chatMissingPond.status, 200);
  assert.equal(chatMissingPond.json.data.draft.status, 'needs_clarification');

  const chatClarify = await apiFetch(baseUrl, '/chatbot/message', {
    method: 'POST',
    token,
    body: {
      message: 'kolam B',
      draft_id: chatMissingPond.json.data.draft.id,
    },
  });
  assert.equal(chatClarify.status, 200);
  assert.equal(chatClarify.json.data.draft.status, 'awaiting_confirmation');
  assert.equal(chatClarify.json.data.draft.payload.total_amount, 100000);
  assert.equal(chatClarify.json.data.draft.payload.pond_id, pondBId);

  const chatConfirm = await apiFetch(
    baseUrl,
    `/chatbot/confirm/${chatClarify.json.data.draft.id}`,
    { method: 'POST', token }
  );
  assert.equal(chatConfirm.status, 200);
  assert.ok(chatConfirm.json.data.saved_record.created_record_id > 0);

  // Also test sampling & mortality via chatbot with inline confirmation
  const chatMort = await apiFetch(baseUrl, '/chatbot/message', {
    method: 'POST',
    token,
    body: { message: 'Ikan mati 7 ekor kolam B karena hujan' },
  });
  assert.equal(chatMort.json.data.draft.status, 'awaiting_confirmation');
  const chatMortConfirmText = await apiFetch(baseUrl, '/chatbot/message', {
    method: 'POST',
    token,
    body: { message: 'ya' },
  });
  assert.equal(chatMortConfirmText.json.data.draft.status, 'confirmed');
  assert.equal(chatMortConfirmText.json.data.saved_record.record_type, 'mortality');

  // 6. Test space in thousand separator & short pond token ("pakan 5kg, rp80. 000, kolam B")
  const chatSpacedPrice = await apiFetch(baseUrl, '/chatbot/message', {
    method: 'POST',
    token,
    body: { message: 'pakan 5kg, rp80. 000, kolam b' },
  });
  assert.equal(chatSpacedPrice.status, 200);
  assert.equal(chatSpacedPrice.json.data.draft.status, 'awaiting_confirmation');
  assert.equal(chatSpacedPrice.json.data.draft.payload.total_amount, 80000);
  assert.equal(chatSpacedPrice.json.data.draft.payload.pond_id, pondBId);
  await apiFetch(baseUrl, `/chatbot/cancel/${chatSpacedPrice.json.data.draft.id}`, {
    method: 'POST',
    token,
  });

  // 7. Offline Sync Push (create + deduplication + conflict detection)
  const syncUuid = 'offline-cost-uuid-001';
  const syncPush1 = await apiFetch(baseUrl, '/sync/push', {
    method: 'POST',
    token,
    body: {
      operations: [
        {
          client_uuid: syncUuid,
          entity_type: 'cost',
          action: 'create',
          payload: {
            cycle_id: cycleId,
            cost_date: '2026-09-05',
            category: 'medicine',
            item_name: 'Vitamin Offline',
            quantity: 2,
            unit: 'botol',
            unit_price: 50000,
          },
        },
      ],
    },
  });
  assert.equal(syncPush1.status, 200);
  assert.equal(syncPush1.json.data.results[0].status, 'synced');
  const syncedCostId = syncPush1.json.data.results[0].server_id;

  // Replay exact same client_uuid -> must deduplicate!
  const syncPushDup = await apiFetch(baseUrl, '/sync/push', {
    method: 'POST',
    token,
    body: {
      operations: [
        {
          client_uuid: syncUuid,
          entity_type: 'cost',
          action: 'create',
          payload: {
            cycle_id: cycleId,
            cost_date: '2026-09-05',
            category: 'medicine',
            item_name: 'Vitamin Offline',
            quantity: 2,
            unit: 'botol',
            unit_price: 50000,
          },
        },
      ],
    },
  });
  assert.equal(syncPushDup.json.data.results[0].status, 'deduplicated');
  assert.equal(syncPushDup.json.data.results[0].server_id, syncedCostId);

  // Simulate server update incrementing version -> offline stale edit detects conflict
  await apiFetch(baseUrl, `/costs/${syncedCostId}`, {
    method: 'PUT',
    token,
    body: {
      cycle_id: cycleId,
      cost_date: '2026-09-05',
      category: 'medicine',
      item_name: 'Vitamin Edited Online',
      quantity: 2,
      unit: 'botol',
      unit_price: 55000,
    },
  });
  const syncConflict = await apiFetch(baseUrl, '/sync/push', {
    method: 'POST',
    token,
    body: {
      operations: [
        {
          client_uuid: syncUuid,
          entity_type: 'cost',
          action: 'update',
          server_id: syncedCostId,
          base_version: 1,
          payload: {
            cycle_id: cycleId,
            cost_date: '2026-09-05',
            category: 'medicine',
            item_name: 'Vitamin Edited Offline',
            quantity: 3,
            unit: 'botol',
            unit_price: 50000,
          },
        },
      ],
    },
  });
  assert.equal(syncConflict.json.data.results[0].status, 'conflict');

  // 8. Trial expiration gating & Premium upgrade
  const sitiUser = db.prepare("SELECT id FROM users WHERE email = 'siti@nilaku.id'").get();
  db.prepare("UPDATE subscriptions SET trial_ends_at = '2025-01-01T00:00:00.000Z' WHERE user_id = ?").run(
    sitiUser.id
  );
  const lockedChatbot = await apiFetch(baseUrl, '/chatbot/message', {
    method: 'POST',
    token,
    body: { message: 'Pakan 5 kg kolam B' },
  });
  assert.equal(lockedChatbot.status, 403);
  const lockedReport = await apiFetch(baseUrl, '/reports?type=all', { token });
  assert.equal(lockedReport.status, 403);
  const basicReport = await apiFetch(baseUrl, '/reports?type=basic', { token });
  assert.equal(basicReport.status, 200);

  // Upgrade Siti to Premium -> unlocks 3rd pond, chatbot, and full reports
  const upgrade = await apiFetch(baseUrl, '/subscription/upgrade', {
    method: 'POST',
    token,
    body: { plan_code: 'premium_monthly' },
  });
  assert.equal(upgrade.status, 200);
  assert.equal(upgrade.json.data.plan, 'premium');
  assert.equal(upgrade.json.data.entitlements.can_use_chatbot, true);
  assert.equal(upgrade.json.data.entitlements.can_create_pond, true);

  const pond3Allowed = await apiFetch(baseUrl, '/ponds', {
    method: 'POST',
    token,
    body: {
      location_id: locationId,
      code: 'KLM-C',
      name: 'Kolam C',
      pond_type: 'tanah',
      area_m2: 30,
      capacity_fish: 2000,
      status: 'empty',
    },
  });
  assert.equal(pond3Allowed.status, 201);
});
