# Dokumentasi Sinkronisasi Offline Android — Fishy.id

Fitur sinkronisasi offline dipertahankan untuk menjamin pembudidaya tetap bisa mencatat transaksi produksi harian meskipun sinyal di area kolam tambak tidak stabil.

---

## 1. Alur Arsitektur Online vs Offline
- **Kondisi Online**:
  `Android Kotlin (Compose + Retrofit + Gson)` → `REST API Laravel (/api/)` → `MySQL (fishyid_db)`
- **Kondisi Offline (Biaya Produksi & Pemberian Pakan)**:
  `Android Kotlin` → `SQLite Lokal (OfflineDatabase / SQLiteOpenHelper)` → `Tabel offline_queue & local_pending_items`
- **Saat Koneksi Internet Kembali**:
  `SyncManager` → `POST /api/sinkronisasi/kirim` → `SinkronisasiService (Laravel + DB::transaction)` → `MySQL` → `GET /api/sinkronisasi/tarik` (memperbarui snapshot lokal Android)

---

## 2. Pembagian Mode Operasi Entitas
| Entitas | Baca Offline (Snapshot) | Tambah/Ubah/Hapus Offline (Antrean) | Keterangan |
|---|---|---|---|
| `lokasi_budidaya`, `kolam`, `siklus_budidaya` | Ya | Tidak (wajib online) | Mencegah duplikasi kode kolam atau konflik siklus aktif ganda |
| `biaya_produksi` | Ya | **Ya** | Disimpan ke antrean offline dengan `uuid_perangkat` & `versi` |
| `pemberian_pakan` | Ya | **Ya** | Disimpan ke antrean offline dengan `uuid_perangkat` & `versi` |
| `panen` | Ya (`cache_snapshots`) | **Tidak (wajib online)** | Harus memproses transaksi atomik: simpan panen + ubah siklus `dipanen` + kosongkan kolam |

---

## 3. Mekanisme Deduplikasi UUID & Penanganan Konflik Versi
1. Setiap pencatatan offline pada Android di `NilaRepository` membangkitkan `uuid_perangkat` unik (UUID v4) dan menyimpan item sementara di `OfflineDatabase` (`DB_VERSION = 2`).
2. Saat `POST /api/sinkronisasi/kirim` diterima Laravel:
   - Jika `aksi = "buat"` dan `uuid_perangkat` sudah ada di MySQL pada pengguna yang sama → backend **tidak membuat baris ganda** dan membalas status `diduplikasi` disertai `id_server` serta `versi`.
   - Jika `aksi = "ubah"` dan `versi_dasar` dari perangkat lebih kecil daripada `versi` saat ini di server → backend menolak penimpaan diam-diam dan membalas status `konflik` berisi `data_server` serta `versi_server`.
   - Pengguna pada Android dapat memilih resolusi **Gunakan Data Saya (`menang_perangkat`)** atau **Ambil Data Server** (`SyncManager.resolveConflict()`).
3. Apabila koneksi masih terputus atau sinkronisasi gagal sebagian, entri di `offline_queue` dan `local_pending_items` **tidak dihapus** sehingga data lokal pembudidaya tidak hilang.
4. Pada upgrade `OfflineDatabase` versi 1 ke versi 2, hanya entri fitur yang sudah dihapus (`sampling`, `mortality`, `sale`, `panen`, `harvest`) yang dibersihkan; antrean `biaya_produksi` dan `pemberian_pakan` tetap dipertahankan.
