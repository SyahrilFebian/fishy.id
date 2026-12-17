const express = require('express');
const bcrypt = require('bcryptjs');
const { ensureUserSubscription } = require('../db');
const { getUserSubscriptionSummary } = require('../utils/subscription');
const { sendSuccess, sendError, sendValidationError } = require('../utils/response');
const { signUserToken, revokeToken, authenticate } = require('../middleware/auth');

function createAuthRouter(db) {
  const router = express.Router();

  router.post('/register', (req, res) => {
    const { name, email, password, phone } = req.body || {};
    const errors = {};
    if (!name || String(name).trim().length < 2) errors.name = ['Nama minimal 2 karakter'];
    if (!email || !String(email).includes('@')) errors.email = ['Format email tidak valid'];
    if (!password || String(password).length < 6) errors.password = ['Password minimal 6 karakter'];

    if (Object.keys(errors).length > 0) {
      return sendValidationError(res, errors);
    }

    const normalizedEmail = String(email).trim().toLowerCase();
    const existing = db.prepare('SELECT id FROM users WHERE email = ?').get(normalizedEmail);
    if (existing) {
      return sendValidationError(res, { email: ['Email sudah terdaftar'] }, 'Email sudah digunakan');
    }

    const hash = bcrypt.hashSync(String(password), 10);
    const result = db
      .prepare("INSERT INTO users (name, email, password_hash, phone, role) VALUES (?, ?, ?, ?, 'pembudidaya')")
      .run(String(name).trim(), normalizedEmail, hash, phone ? String(phone).trim() : null);

    const userId = Number(result.lastInsertRowid);
    ensureUserSubscription(db, userId);
    // Create default location so new users can immediately add ponds
    db.prepare('INSERT INTO locations (user_id, name, address) VALUES (?, ?, ?)').run(
      userId,
      'Lokasi Utama',
      'Alamat tambak belum diatur'
    );

    const user = db.prepare('SELECT id, name, email, phone, role FROM users WHERE id = ?').get(userId);
    const subscription = getUserSubscriptionSummary(db, userId);
    const token = signUserToken(user);
    return sendSuccess(res, 'Registrasi berhasil', { user, subscription, token }, 201);
  });

  router.post('/login', (req, res) => {
    const { email, password } = req.body || {};
    const errors = {};
    if (!email) errors.email = ['Email wajib diisi'];
    if (!password) errors.password = ['Password wajib diisi'];
    if (Object.keys(errors).length > 0) {
      return sendValidationError(res, errors);
    }

    const normalizedEmail = String(email).trim().toLowerCase();
    const userRow = db
      .prepare('SELECT id, name, email, phone, role, password_hash FROM users WHERE email = ?')
      .get(normalizedEmail);

    if (!userRow || !bcrypt.compareSync(String(password), userRow.password_hash)) {
      return sendError(res, 'Email atau password salah', 401);
    }

    const user = {
      id: userRow.id,
      name: userRow.name,
      email: userRow.email,
      phone: userRow.phone,
      role: userRow.role || 'pembudidaya',
    };
    const subscription = getUserSubscriptionSummary(db, user.id);
    const token = signUserToken(user);
    return sendSuccess(res, 'Login berhasil', { user, subscription, token });
  });

  router.get('/me', authenticate, (req, res) => {
    const user = db
      .prepare('SELECT id, name, email, phone, role FROM users WHERE id = ?')
      .get(req.user.id);
    if (!user) return sendError(res, 'Pengguna tidak ditemukan', 404);
    const subscription = getUserSubscriptionSummary(db, user.id);
    return sendSuccess(res, 'Profil pengguna dimuat', { ...user, subscription });
  });

  router.put('/me', authenticate, (req, res) => {
    const { name, phone } = req.body || {};
    const errors = {};
    if (!name || String(name).trim().length < 2) errors.name = ['Nama minimal 2 karakter'];
    if (Object.keys(errors).length > 0) return sendValidationError(res, errors);

    db.prepare(
      'UPDATE users SET name = ?, phone = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?'
    ).run(String(name).trim(), phone ? String(phone).trim() : null, req.user.id);

    const user = db
      .prepare('SELECT id, name, email, phone, role FROM users WHERE id = ?')
      .get(req.user.id);
    const subscription = getUserSubscriptionSummary(db, user.id);
    return sendSuccess(res, 'Profil berhasil diperbarui', { ...user, subscription });
  });

  router.post('/logout', authenticate, (req, res) => {
    revokeToken(req.token);
    return sendSuccess(res, 'Logout berhasil', null);
  });

  return router;
}

module.exports = createAuthRouter;
