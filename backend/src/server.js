const { createApp } = require('./app');

const PORT = Number(process.env.PORT || 3000);
const { app } = createApp();

app.listen(PORT, '0.0.0.0', () => {
  console.log(`Nila-ku REST API berjalan di http://localhost:${PORT}/api/v1`);
  console.log('Akun demo: budi@nilaku.id / Password123!');
});
