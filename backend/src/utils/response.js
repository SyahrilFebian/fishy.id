function sendSuccess(res, message, data = null, statusCode = 200) {
  return res.status(statusCode).json({
    status: true,
    message,
    data,
    errors: null,
  });
}

function sendError(res, message, statusCode = 400, errors = null) {
  return res.status(statusCode).json({
    status: false,
    message,
    data: null,
    errors,
  });
}

function sendValidationError(res, errors, message = 'Validasi input gagal') {
  return sendError(res, message, 422, errors);
}

module.exports = {
  sendSuccess,
  sendError,
  sendValidationError,
};
