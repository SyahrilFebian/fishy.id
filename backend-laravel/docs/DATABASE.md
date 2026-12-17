# Dokumentasi Struktur Database — Fishy.id (`fishyid_db`)

Database utama Fishy.id menggunakan **MySQL 8.0** melalui **Laragon** dengan engine **InnoDB**, charset **`utf8mb4`**, dan collation **`utf8mb4_unicode_ci`**. Seluruh nama tabel, kolom, indeks, dan relasi menggunakan bahasa Indonesia format `snake_case`.

> Database SQLite lama (`backend/data/nilaku.db`) tidak diimpor dan tidak diubah; hanya dipakai sebagai referensi saat merancang arsitektur baru.

---

## Ringkasan 11 Tabel Utama

| No | Nama Tabel | Primary Key | Fungsi Utama | Relasi / Aturan Hapus |
|---|---|---|---|---|
| 1 | `pengguna` | `id_pengguna` | Akun pembudidaya & autentikasi JWT | Induk utama akun |
| 2 | `lokasi_budidaya` | `id_lokasi` | Lokasi lahan/tambak milik pengguna | `FK id_pengguna -> pengguna` (`RESTRICT`) |
| 3 | `kolam` | `id_kolam` | Unit kolam pada setiap lokasi | `FK id_lokasi -> lokasi_budidaya` (`RESTRICT`) |
| 4 | `siklus_budidaya` | `id_siklus` | Periode budidaya ikan nila & estimasi panen | `FK id_kolam -> kolam` (`RESTRICT`) |
| 5 | `biaya_produksi` | `id_biaya` | Sumber utama seluruh pengeluaran siklus | `FK id_siklus -> siklus_budidaya` (`RESTRICT`) |
| 6 | `pemberian_pakan` | `id_pemberian_pakan` | Riwayat pakan harian (evaluasi FCR) | `FK id_siklus -> siklus_budidaya` (`RESTRICT`) |
| 7 | `panen` | `id_panen` | Panen total (1 siklus maks 1 panen) | `FK id_siklus -> siklus_budidaya` (`UNIQUE`, `RESTRICT`) |
| 8 | `langganan` | `id_langganan` | Status paket Gratis/Premium & uji coba 60 hari | `FK id_pengguna -> pengguna` (`UNIQUE`, `RESTRICT`) |
| 9 | `transaksi_langganan` | `id_transaksi_langganan` | Riwayat aktivasi paket simulasi | `FK id_pengguna -> pengguna` (`RESTRICT`) |
| 10 | `draf_chatbot` | `id_draf` | Rancangan data sementara dari chatbot | `FK id_pengguna -> pengguna` (`RESTRICT`) |
| 11 | `pesan_chatbot` | `id_pesan` | Riwayat chat pengguna dan asisten bot | `FK id_pengguna` (`RESTRICT`), `FK id_draf` (`SET NULL`) |

> **Catatan Keamanan Token JWT**: Blacklist token persisten saat logout disimpan menggunakan driver cache `file` bawaan Laravel (`storage/framework/cache/data`) agar tidak menambah tabel bisnis di luar 11 tabel utama.

---

## Keputusan Integritas Relasi (`RESTRICT` vs `SET NULL`)

1. **`ON DELETE RESTRICT`** dipakai pada 10 relasi induk-anak (`pengguna` → `lokasi_budidaya`, `lokasi_budidaya` → `kolam`, `kolam` → `siklus_budidaya`, `siklus_budidaya` → `biaya_produksi`/`pemberian_pakan`/`panen`, serta `pengguna` → `langganan`/`transaksi_langganan`/`draf_chatbot`/`pesan_chatbot`). Tujuannya untuk **melindungi data historis keuangan, pemberian pakan, panen, dan riwayat transaksi** agar tidak ikut terhapus otomatis (cascade delete) secara tidak sengaja. Jika pengguna ingin menghapus lokasi/kolam/siklus yang sudah memiliki catatan, API menolak dengan respons informatif (`409 Conflict`).
2. **`ON DELETE SET NULL`** digunakan khusus pada `pesan_chatbot.id_draf` karena pesan percakapan tetap boleh disimpan meskipun draf sementara terkait dihapus/dibersihkan.

---

## Rincian Kolom & Indeks Setiap Tabel

### 1. `pengguna`
- `id_pengguna` `BIGINT UNSIGNED` PK Auto Increment
- `nama` `VARCHAR(100)` Not Null
- `email` `VARCHAR(120)` Unique Not Null
- `kata_sandi_hash` `VARCHAR(255)` Not Null (disembunyikan via `$hidden` pada Eloquent Model dan tidak pernah dikirim ke API)
- `nomor_telepon` `VARCHAR(20)` Nullable
- `peran` `VARCHAR(30)` Default `'pembudidaya'`
- `dibuat_pada`, `diperbarui_pada` `TIMESTAMP`

### 2. `lokasi_budidaya`
- `id_lokasi` `BIGINT UNSIGNED` PK Auto Increment
- `id_pengguna` `BIGINT UNSIGNED` FK (`fk_lokasi_pengguna`, indeks `idx_lokasi_pengguna`)
- `nama_lokasi` `VARCHAR(100)` Not Null
- `alamat` `TEXT` Nullable
- `keterangan` `TEXT` Nullable
- `dibuat_pada`, `diperbarui_pada` `TIMESTAMP`

### 3. `kolam`
- `id_kolam` `BIGINT UNSIGNED` PK Auto Increment
- `id_lokasi` `BIGINT UNSIGNED` FK (`fk_kolam_lokasi`)
- `kode_kolam` `VARCHAR(30)` Not Null (`UNIQUE (id_lokasi, kode_kolam)` via `uq_kolam_lokasi_kode`)
- `nama_kolam` `VARCHAR(80)` Not Null
- `jenis_kolam` `VARCHAR(30)` Not Null (`terpal`, `beton`, `tanah`, `bioflok`)
- `luas_m2` `DECIMAL(8,2)` Not Null
- `kapasitas_ikan` `INT UNSIGNED` Default `0`
- `status` `VARCHAR(30)` Default `'kosong'` (`kosong`, `aktif`, `perawatan`; indeks `idx_kolam_status`)
- `dibuat_pada`, `diperbarui_pada` `TIMESTAMP`

### 4. `siklus_budidaya`
- `id_siklus` `BIGINT UNSIGNED` PK Auto Increment
- `id_kolam` `BIGINT UNSIGNED` FK (`fk_siklus_kolam`)
- `kode_siklus` `VARCHAR(50)` Not Null
- `nama_siklus` `VARCHAR(120)` Not Null
- `tanggal_mulai` `DATE` Not Null (indeks `idx_siklus_tanggal_mulai`)
- `tanggal_selesai` `DATE` Nullable (otomatis diisi saat panen total)
- `jumlah_tebar_awal` `INT UNSIGNED` Not Null
- `berat_benih_awal_kg` `DECIMAL(8,2)` Default `0`
- `target_umur_panen_bulan` `SMALLINT UNSIGNED` Not Null (dasar perhitungan `tanggal_estimasi_panen`)
- `kondisi_kolam` `TEXT` Nullable
- `status` `VARCHAR(30)` Default `'aktif'` (`persiapan`, `aktif`, `dipanen`, `ditutup`; indeks `idx_siklus_kolam_status`)
- `dibuat_pada`, `diperbarui_pada` `TIMESTAMP`

### 5. `biaya_produksi`
- `id_biaya` `BIGINT UNSIGNED` PK Auto Increment
- `id_siklus` `BIGINT UNSIGNED` FK (`fk_biaya_siklus`, indeks `idx_biaya_siklus_tanggal`)
- `tanggal_biaya` `DATE` Not Null
- `kategori_biaya` `VARCHAR(30)` Not Null (`benih`, `pakan`, `obat`, `pendukung`, `lainnya`; indeks `idx_biaya_kategori`)
- `nama_item` `VARCHAR(150)` Not Null
- `jumlah` `DECIMAL(10,2)` Default `1`
- `satuan` `VARCHAR(20)` Default `'unit'`
- `harga_satuan` `DECIMAL(14,2)` Default `0`
- `total_biaya` `DECIMAL(14,2)` Not Null (dihitung server: `jumlah * harga_satuan`)
- `keterangan` `VARCHAR(255)` Nullable
- `uuid_perangkat` `VARCHAR(100)` Nullable Unique
- `versi` `INT UNSIGNED` Default `1`
- `dibuat_pada`, `diperbarui_pada` `TIMESTAMP`

### 6. `pemberian_pakan`
- `id_pemberian_pakan` `BIGINT UNSIGNED` PK Auto Increment
- `id_siklus` `BIGINT UNSIGNED` FK (`fk_pakan_siklus`, indeks `idx_pakan_siklus_tanggal`)
- `tanggal_pemberian` `DATE` Not Null
- `waktu_pemberian` `TIME` Not Null
- `jenis_pakan` `VARCHAR(100)` Not Null
- `jumlah_pakan_kg` `DECIMAL(8,2)` Not Null
- `biaya_pakan` `DECIMAL(14,2)` Default `0` (informatif; laporan keuangan memakai `biaya_produksi` agar tidak terhitung ganda)
- `keterangan` `VARCHAR(255)` Nullable
- `uuid_perangkat` `VARCHAR(100)` Nullable Unique
- `versi` `INT UNSIGNED` Default `1`
- `dibuat_pada`, `diperbarui_pada` `TIMESTAMP`

### 7. `panen`
- `id_panen` `BIGINT UNSIGNED` PK Auto Increment
- `id_siklus` `BIGINT UNSIGNED` Unique FK (`fk_panen_siklus`)
- `tanggal_panen` `DATE` Not Null (indeks `idx_panen_tanggal`)
- `jumlah_ikan` `INT UNSIGNED` Not Null
- `total_berat_kg` `DECIMAL(10,2)` Not Null
- `harga_per_kg` `DECIMAL(12,2)` Not Null
- `total_pendapatan` `DECIMAL(14,2)` Not Null (dihitung server: `total_berat_kg * harga_per_kg`)
- `keterangan` `VARCHAR(255)` Nullable
- `uuid_perangkat` `VARCHAR(100)` Nullable Unique
- `dibuat_pada`, `diperbarui_pada` `TIMESTAMP`

### 8. `langganan`
- `id_langganan` `BIGINT UNSIGNED` PK Auto Increment
- `id_pengguna` `BIGINT UNSIGNED` Unique FK (`fk_langganan_pengguna`)
- `paket` `VARCHAR(20)` Default `'gratis'` (`gratis`, `premium`)
- `status` `VARCHAR(20)` Default `'aktif'`
- `uji_coba_dimulai_pada`, `uji_coba_berakhir_pada` `DATETIME` Not Null (masa uji coba 60 hari)
- `premium_dimulai_pada`, `premium_berakhir_pada` `DATETIME` Nullable
- `dibuat_pada`, `diperbarui_pada` `TIMESTAMP`

### 9. `transaksi_langganan`
- `id_transaksi_langganan` `BIGINT UNSIGNED` PK Auto Increment
- `id_pengguna` `BIGINT UNSIGNED` FK (`fk_trx_langganan_pengguna`, indeks `idx_trx_langganan_pengguna`)
- `kode_paket` `VARCHAR(50)` Not Null (`gratis`, `premium_bulanan`, `premium_tahunan`)
- `jumlah_pembayaran` `DECIMAL(14,2)` Default `0`
- `status` `VARCHAR(30)` Not Null (`simulasi_aktif`, `diturunkan`)
- `keterangan` `TEXT` Nullable
- `dibuat_pada` `TIMESTAMP`

### 10. `draf_chatbot`
- `id_draf` `BIGINT UNSIGNED` PK Auto Increment
- `id_pengguna` `BIGINT UNSIGNED` FK (`fk_draf_pengguna`, indeks `idx_draf_pengguna_status`)
- `pesan_asli` `TEXT` Not Null
- `jenis_data` `VARCHAR(50)` Nullable (`biaya_produksi`, `pemberian_pakan`, `panen`)
- `status` `VARCHAR(40)` Default `'perlu_klarifikasi'` (`perlu_klarifikasi`, `menunggu_konfirmasi`, `dikonfirmasi`, `dibatalkan`)
- `muatan_json` `JSON` Not Null
- `kolom_kurang_json` `JSON` Nullable
- `ringkasan` `TEXT` Nullable
- `id_data_tersimpan` `BIGINT UNSIGNED` Nullable
- `dibuat_pada`, `diperbarui_pada` `TIMESTAMP`

### 11. `pesan_chatbot`
- `id_pesan` `BIGINT UNSIGNED` PK Auto Increment
- `id_pengguna` `BIGINT UNSIGNED` FK (`fk_pesan_pengguna`, indeks `idx_pesan_pengguna_waktu`)
- `id_draf` `BIGINT UNSIGNED` Nullable FK (`fk_pesan_draf`, indeks `idx_pesan_draf`)
- `pengirim` `VARCHAR(20)` Not Null (`pengguna`, `bot`)
- `isi_pesan` `TEXT` Not Null
- `metadata_json` `JSON` Nullable
- `dibuat_pada` `TIMESTAMP`
