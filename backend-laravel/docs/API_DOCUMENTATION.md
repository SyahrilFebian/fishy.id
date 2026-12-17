# Dokumentasi REST API — Fishy.id (Laravel + JWT)

Base URL:
- **Postman / Lokal Komputer**: `http://127.0.0.1:8000/api/`
- **Android Emulator**: `http://10.0.2.2:8000/api/`

Seluruh endpoint menggunakan prefix `/api/` (tanpa `/v1/`), format JSON berbahasa Indonesia, autentikasi **JWT (`Authorization: Bearer <token>`)** dengan masa berlaku **7 hari (`10080` menit)**, serta header wajib:
- `Accept: application/json`
- `Content-Type: application/json`

---

## Format Standar Response JSON

### Berhasil (`200` / `201`)
```json
{
  "berhasil": true,
  "pesan": "Data berhasil disimpan",
  "data": {}
}
```

### Gagal (`400`, `401`, `403`, `404`, `409`, `422`, `500`)
```json
{
  "berhasil": false,
  "pesan": "Validasi data gagal",
  "kesalahan": {
    "email": ["Email sudah digunakan."]
  }
}
```

---

## Daftar Endpoint

### 0. Kesehatan API
- `GET /api/kesehatan` — Memeriksa status layanan Laravel, versi PHP/Laravel, dan konektivitas MySQL `fishyid_db`.

### 1. Autentikasi JWT (`/api/autentikasi/*`)
- `POST /api/autentikasi/daftar` — Registrasi akun baru (`nama`, `email`, `kata_sandi`, opsional `nomor_telepon`). Otomatis membuat `langganan` (uji coba 60 hari) dan 1 `lokasi_budidaya` awal, serta mengembalikan `token` JWT dan profil `pengguna` (tanpa `kata_sandi_hash`).
- `POST /api/autentikasi/masuk` — Login (`email`, `kata_sandi`) -> `token` JWT.
- `POST /api/autentikasi/keluar` *(JWT)* — Logout & memasukkan token JWT ke blacklist persisten.
- `GET /api/autentikasi/profil` *(JWT)* — Mengambil data profil & ringkasan `langganan` pengguna aktif.
- `PUT /api/autentikasi/profil` *(JWT)* — Memperbarui `nama` dan `nomor_telepon`.

### 2. Lokasi Budidaya (`/api/lokasi-budidaya`) *(JWT)*
- `GET /api/lokasi-budidaya` — Daftar lokasi milik pengguna + jumlah kolam.
- `POST /api/lokasi-budidaya` — Tambah lokasi (`nama_lokasi`, opsional `alamat`, `keterangan`).
- `GET /api/lokasi-budidaya/{id_lokasi}` — Detail lokasi.
- `PUT /api/lokasi-budidaya/{id_lokasi}` — Ubah lokasi.
- `DELETE /api/lokasi-budidaya/{id_lokasi}` — Hapus lokasi (ditolak `409` jika masih memiliki kolam).

### 3. Kolam (`/api/kolam`) *(JWT)*
- `GET /api/kolam` — Daftar kolam (filter opsional `?id_lokasi=`).
- `POST /api/kolam` — Tambah kolam (`id_lokasi`, `kode_kolam`, `nama_kolam`, `jenis_kolam`: `terpal|beton|tanah|bioflok`, `luas_m2`, opsional `kapasitas_ikan`, `status`: `kosong|aktif|perawatan`). Ditolak `403` (`PAKET_PREMIUM_DIPERLUKAN`) jika paket Gratis pasca uji coba melebihi 2 kolam, dan `422` jika `kode_kolam` duplikat pada lokasi yang sama.
- `GET /api/kolam/{id_kolam}`, `PUT /api/kolam/{id_kolam}`, `DELETE /api/kolam/{id_kolam}`.

### 4. Siklus Budidaya (`/api/siklus-budidaya`) *(JWT)*
- `GET /api/siklus-budidaya` — Daftar siklus (filter `?id_lokasi=`, `?id_kolam=`, `?status=`). Mengembalikan `tanggal_estimasi_panen` (dihitung dari `tanggal_mulai + target_umur_panen_bulan` via Carbon) dan `umur_budidaya_hari`.
- `POST /api/siklus-budidaya` — Mulai siklus (`id_kolam`, `kode_siklus`, `nama_siklus`, `tanggal_mulai` `YYYY-MM-DD`, `jumlah_tebar_awal`, `berat_benih_awal_kg`, `target_umur_panen_bulan`, opsional `kondisi_kolam`, `status`: `persiapan|aktif`). Menolak `409` jika kolam sudah memiliki siklus `persiapan`/`aktif`.
- `GET /api/siklus-budidaya/{id_siklus}`, `PUT /api/siklus-budidaya/{id_siklus}`, `DELETE /api/siklus-budidaya/{id_siklus}`.
- `PATCH /api/siklus-budidaya/{id_siklus}/status` — Mengubah status (`persiapan`, `aktif`, `ditutup`). **Menolak perubahan manual ke `dipanen`** (status `dipanen` hanya boleh lewat pencatatan panen).
- `GET /api/siklus-budidaya/perbandingan` — Perbandingan biaya, pakan, berat panen, HPP/kg, FCR, pendapatan, dan keuntungan antarsiklus (`?daftar_id_siklus=1,2`).

### 5. Biaya Produksi (`/api/biaya-produksi`) *(JWT)*
- `GET /api/biaya-produksi` — Filter: `id_lokasi`, `id_kolam`, `id_siklus`, `kategori_biaya` (`benih|pakan|obat|pendukung|lainnya`), `tanggal_mulai`, `tanggal_selesai`, `cari`.
- `POST /api/biaya-produksi` — Simpan biaya. Backend **selalu menghitung `total_biaya = jumlah * harga_satuan`** di server (mengabaikan total palsu dari client). Mendukung `uuid_perangkat`.
- `GET /api/biaya-produksi/{id_biaya}`, `PUT /api/biaya-produksi/{id_biaya}`, `DELETE /api/biaya-produksi/{id_biaya}`.

### 6. Pemberian Pakan (`/api/pemberian-pakan`) *(JWT)*
- `GET /api/pemberian-pakan` — Filter: `id_lokasi`, `id_kolam`, `id_siklus`, `tanggal_mulai`, `tanggal_selesai`, `cari`.
- `POST /api/pemberian-pakan` — Simpan pakan (`id_siklus`, `tanggal_pemberian`, `waktu_pemberian` `HH:mm` atau `HH:mm:ss`, `jenis_pakan`, `jumlah_pakan_kg`, opsional `biaya_pakan`, `keterangan`, `uuid_perangkat`).
- `GET /api/pemberian-pakan/{id_pemberian_pakan}`, `PUT /api/pemberian-pakan/{id_pemberian_pakan}`, `DELETE /api/pemberian-pakan/{id_pemberian_pakan}`.

### 7. Panen Total (`/api/panen`) *(JWT, Online Only)*
- `GET /api/panen` — Riwayat panen (filter lokasi/kolam/siklus/tanggal).
- `POST /api/panen` — Catat panen total (`id_siklus`, `tanggal_panen`, `jumlah_ikan`, `total_berat_kg`, `harga_per_kg`, opsional `keterangan`). Dalam satu `DB::transaction()` + `lockForUpdate()`:
  1. Menghitung `total_pendapatan = total_berat_kg * harga_per_kg`.
  2. Menyimpan data ke tabel `panen` (menolak `409` jika siklus sudah pernah dipanen atau belum berstatus `aktif`).
  3. Mengubah `siklus_budidaya.status = 'dipanen'` dan `tanggal_selesai = tanggal_panen`.
  4. Mengubah `kolam.status = 'kosong'`.
- `PUT /api/panen/{id_panen}` — Memperbarui panen (juga memperbarui `tanggal_selesai` siklus terkait dan menghitung ulang `total_pendapatan`).
- `DELETE /api/panen/{id_panen}` — Menghapus panen hanya jika **belum ada siklus baru** pada kolam tersebut (`409` jika sudah ada siklus baru); jika sah, memulihkan status siklus dan kolam kembali `aktif`.

### 8. Dasbor & Laporan Evaluasi *(JWT)*
- `GET /api/dasbor/ringkasan` — Metrik: `total_lokasi`, `total_kolam`, `jumlah_siklus_aktif`, `jumlah_siklus_dipanen`, `total_biaya_produksi`, `total_penggunaan_pakan_kg`, `total_berat_panen_kg`, `total_pendapatan`, `keuntungan`, `hpp_per_kg`, `estimasi_fcr`, `tanggal_estimasi_panen`, `daftar_estimasi_panen`, `catatan_metrik`, `rincian_biaya_per_kategori`, `ringkasan_kinerja_kolam`, `ringkasan_kinerja_siklus`.
- `GET /api/laporan` — Query `jenis_laporan` (`semua`, `biaya`, `pakan`, `panen`, `keuangan`, `perbandingan`), serta filter `id_lokasi`, `id_kolam`, `id_siklus`, `tanggal_mulai`, `tanggal_selesai`. Sumber pengeluaran keuangan utama **hanya dari `biaya_produksi`** (pakan tidak dihitung ganda).

### 9. Langganan (`/api/langganan`) *(JWT)*
- `GET /api/langganan` — Status langganan aktif, sisa hari uji coba 60 hari, daftar paket (`gratis`, `premium_bulanan` Rp49.000/30 hari, `premium_tahunan` Rp490.000/365 hari), serta `riwayat_transaksi`.
- `POST /api/langganan/tingkatkan` — Aktivasi simulasi paket Premium (`kode_paket`: `premium_bulanan|premium_tahunan`), mencatat `transaksi_langganan`. Bukan pembayaran daring sungguhan.
- `POST /api/langganan/turunkan` — Mengembalikan paket pengguna ke `gratis`.

### 10. Chatbot Dalam Aplikasi (`/api/chatbot/*`) *(JWT)*
- `GET /api/chatbot/pesan` — Mengambil `daftar_pesan` dan `draf_aktif` pengguna.
- `POST /api/chatbot/pesan` — Mengirim teks alami (`pesan`, opsional `id_draf` untuk klarifikasi lanjutan). Mendukung jenis pencatatan: `biaya_produksi`, `pemberian_pakan`, dan `panen`. **Tidak pernah menyimpan ke tabel transaksi sebelum konfirmasi.**
- `POST /api/chatbot/konfirmasi/{id_draf}` — Mengonfirmasi draf dan menyimpan ke tabel transaksi (jika `panen`, memanggil `PanenService` transaksi atomik yang sama).
- `POST /api/chatbot/batal/{id_draf}` — Membatalkan draf aktif.

### 11. Sinkronisasi Offline (`/api/sinkronisasi/*`) *(JWT)*
- `GET /api/sinkronisasi/tarik` — Snapshot terbaru (`lokasi_budidaya`, `kolam`, `siklus_budidaya`, `biaya_produksi`, `pemberian_pakan`, `panen`, `waktu_server`).
- `POST /api/sinkronisasi/kirim` — Memproses batch `operasi` offline khusus `biaya_produksi` dan `pemberian_pakan` (`buat`, `ubah`, `hapus`) dengan pengecekan `uuid_perangkat` dan `versi`.
