const path = require('path');
const express = require('express');
const cors = require('cors');
const { initDatabase, seedDemoData } = require('./db');
const { authenticate } = require('./middleware/auth');
const { sendSuccess, sendError } = require('./utils/response');

const createAuthRouter = require('./routes/auth');
const createLocationsRouter = require('./routes/locations');
const createPondsRouter = require('./routes/ponds');
const createCyclesRouter = require('./routes/cycles');
const createCostsRouter = require('./routes/costs');
const createFeedingsRouter = require('./routes/feedings');
const createSamplingsRouter = require('./routes/samplings');
const createMortalitiesRouter = require('./routes/mortalities');
const createHarvestsRouter = require('./routes/harvests');
const createSalesRouter = require('./routes/sales');
const createDashboardRouter = require('./routes/dashboard');
const createReportsRouter = require('./routes/reports');
const createSubscriptionRouter = require('./routes/subscription');
const { createChatbotRouter } = require('./routes/chatbot');
const createSyncRouter = require('./routes/sync');

function createApp(options = {}) {
  const dbPath = options.dbPath || path.join(__dirname, '..', 'data', 'nilaku.db');
  const db = initDatabase(dbPath);
  if (options.seed !== false) {
    seedDemoData(db);
  }

  const app = express();
  app.use(cors());
  app.use(
    express.json({
      verify: (req, _res, buf) => {
        req.rawBody = buf;
      },
    })
  );

  app.get('/api/v1/health', (_req, res) =>
    sendSuccess(res, 'Fishy.id REST API aktif', { service: 'fishyid-api', version: '3.0.0' })
  );

  app.use('/api/v1/auth', createAuthRouter(db));
  app.use('/api/v1/subscription', authenticate, createSubscriptionRouter(db));
  app.use('/api/v1/locations', authenticate, createLocationsRouter(db));
  app.use('/api/v1/ponds', authenticate, createPondsRouter(db));
  app.use('/api/v1/cycles', authenticate, createCyclesRouter(db));
  app.use('/api/v1/costs', authenticate, createCostsRouter(db));
  app.use('/api/v1/feedings', authenticate, createFeedingsRouter(db));
  app.use('/api/v1/samplings', authenticate, createSamplingsRouter(db));
  app.use('/api/v1/mortalities', authenticate, createMortalitiesRouter(db));
  app.use('/api/v1/harvests', authenticate, createHarvestsRouter(db));
  app.use('/api/v1/sales', authenticate, createSalesRouter(db));
  app.use('/api/v1/dashboard', authenticate, createDashboardRouter(db));
  app.use('/api/v1/reports', authenticate, createReportsRouter(db));
  app.use('/api/v1/chatbot', authenticate, createChatbotRouter(db));
  app.use('/api/v1/sync', authenticate, createSyncRouter(db));

  app.use((_req, res) => sendError(res, 'Endpoint tidak ditemukan', 404));

  app.use((err, _req, res, _next) => {
    console.error(err);
    return sendError(res, 'Terjadi kesalahan internal server', 500);
  });

  return { app, db };
}

module.exports = { createApp };
