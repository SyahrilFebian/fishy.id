# Entity Relationship Diagram (ERD) — Fishy.id

Diagram relasi 11 tabel utama pada database MySQL `fishyid_db` (tanpa tabel fitur yang sudah dihapus seperti kematian ikan, sampling pertumbuhan, maupun penjualan terpisah).

```mermaid
erDiagram
    PENGGUNA ||--o{ LOKASI_BUDIDAYA : "memiliki"
    PENGGUNA ||--|| LANGGANAN : "memiliki 1 status"
    PENGGUNA ||--o{ TRANSAKSI_LANGGANAN : "mencatat"
    PENGGUNA ||--o{ DRAF_CHATBOT : "membuat"
    PENGGUNA ||--o{ PESAN_CHATBOT : "mengirim"

    LOKASI_BUDIDAYA ||--o{ KOLAM : "mempunyai"
    KOLAM ||--o{ SIKLUS_BUDIDAYA : "menjalankan"

    SIKLUS_BUDIDAYA ||--o{ BIAYA_PRODUKSI : "mencatat"
    SIKLUS_BUDIDAYA ||--o{ PEMBERIAN_PAKAN : "mencatat"
    SIKLUS_BUDIDAYA ||--o| PANEN : "menghasilkan (maks 1)"

    DRAF_CHATBOT ||--o{ PESAN_CHATBOT : "terkait (opsional)"

    PENGGUNA {
        bigint id_pengguna PK
        varchar nama
        varchar email UK
        varchar kata_sandi_hash
        varchar nomor_telepon
        varchar peran
        timestamp dibuat_pada
        timestamp diperbarui_pada
    }

    LOKASI_BUDIDAYA {
        bigint id_lokasi PK
        bigint id_pengguna FK
        varchar nama_lokasi
        text alamat
        text keterangan
    }

    KOLAM {
        bigint id_kolam PK
        bigint id_lokasi FK
        varchar kode_kolam
        varchar nama_kolam
        varchar jenis_kolam
        decimal luas_m2
        int kapasitas_ikan
        varchar status
    }

    SIKLUS_BUDIDAYA {
        bigint id_siklus PK
        bigint id_kolam FK
        varchar kode_siklus
        varchar nama_siklus
        date tanggal_mulai
        date tanggal_selesai
        int jumlah_tebar_awal
        decimal berat_benih_awal_kg
        smallint target_umur_panen_bulan
        varchar status
    }

    BIAYA_PRODUKSI {
        bigint id_biaya PK
        bigint id_siklus FK
        date tanggal_biaya
        varchar kategori_biaya
        varchar nama_item
        decimal jumlah
        varchar satuan
        decimal harga_satuan
        decimal total_biaya
        varchar uuid_perangkat UK
        int versi
    }

    PEMBERIAN_PAKAN {
        bigint id_pemberian_pakan PK
        bigint id_siklus FK
        date tanggal_pemberian
        time waktu_pemberian
        varchar jenis_pakan
        decimal jumlah_pakan_kg
        decimal biaya_pakan
        varchar uuid_perangkat UK
        int versi
    }

    PANEN {
        bigint id_panen PK
        bigint id_siklus FK,UK
        date tanggal_panen
        int jumlah_ikan
        decimal total_berat_kg
        decimal harga_per_kg
        decimal total_pendapatan
        varchar uuid_perangkat UK
    }

    LANGGANAN {
        bigint id_langganan PK
        bigint id_pengguna FK,UK
        varchar paket
        varchar status
        datetime uji_coba_dimulai_pada
        datetime uji_coba_berakhir_pada
        datetime premium_dimulai_pada
        datetime premium_berakhir_pada
    }

    TRANSAKSI_LANGGANAN {
        bigint id_transaksi_langganan PK
        bigint id_pengguna FK
        varchar kode_paket
        decimal jumlah_pembayaran
        varchar status
        text keterangan
    }

    DRAF_CHATBOT {
        bigint id_draf PK
        bigint id_pengguna FK
        text pesan_asli
        varchar jenis_data
        varchar status
        json muatan_json
        json kolom_kurang_json
        bigint id_data_tersimpan
    }

    PESAN_CHATBOT {
        bigint id_pesan PK
        bigint id_pengguna FK
        bigint id_draf FK
        varchar pengirim
        text isi_pesan
        json metadata_json
    }
```

## Kardinalitas Utama
- **1 : N** (`PENGGUNA` → `LOKASI_BUDIDAYA` → `KOLAM` → `SIKLUS_BUDIDAYA` → `BIAYA_PRODUKSI` & `PEMBERIAN_PAKAN`): Menjamin isolasi kepemilikan multi-lokasi dan multi-kolam per akun pembudidaya.
- **1 : 0..1** (`SIKLUS_BUDIDAYA` → `PANEN`): Satu siklus hanya boleh memiliki maksimal satu pencatatan panen total (`UNIQUE` pada `panen.id_siklus`).
- **1 : 1** (`PENGGUNA` → `LANGGANAN`): Setiap akun memiliki tepat satu status langganan (uji coba 60 hari / Gratis / Premium).
