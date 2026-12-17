const jwt = require('jsonwebtoken');
const { sendError } = require('../utils/response');

const JWT_SECRET = process.env.JWT_SECRET || 'nilaku-dev-secret-2026';
const revokedTokens = new Set();

function signUserToken(user) {
  return jwt.sign(
    { id: user.id, email: user.email, name: user.name },
    JWT_SECRET,
    { expiresIn: '7d' }
  );
}

function revokeToken(token) {
  if (token) revokedTokens.add(token);
}

function authenticate(req, res, next) {
  const header = req.headers.authorization || '';
  if (!header.startsWith('Bearer ')) {
    return sendError(res, 'Token autentikasi tidak ditemukan', 401);
  }

  const token = header.slice(7).trim();
  if (!token || revokedTokens.has(token)) {
    return sendError(res, 'Sesi tidak valid atau telah berakhir', 401);
  }

  try {
    const payload = jwt.verify(token, JWT_SECRET);
    req.user = { id: payload.id, email: payload.email, name: payload.name };
    req.token = token;
    return next();
  } catch {
    return sendError(res, 'Token tidak valid atau kedaluwarsa', 401);
  }
}

module.exports = {
  signUserToken,
  revokeToken,
  authenticate,
};
