<?php

namespace Tests\Feature;

use App\Models\Langganan;
use Illuminate\Foundation\Testing\DatabaseTransactions;
use Tests\TestCase;

class DataBudidayaTest extends TestCase
{
    use DatabaseTransactions;

    private function daftarPengguna(string $email, string $nama = 'Pembudidaya'): array
    {
        $res = $this->postJson('/api/autentikasi/daftar', [
            'nama' => $nama,
            'email' => $email,
            'kata_sandi' => 'Password123!',
        ])->assertStatus(201);

        return [
            'token' => $res->json('data.token'),
            'id_pengguna' => $res->json('data.pengguna.id_pengguna'),
        ];
    }

    public function test_crud_lokasi_kolam_siklus_dan_estimasi_panen(): void
    {
        $user = $this->daftarPengguna('budidaya.a@fishyid.test', 'Pak Budi');
        $headers = ['Authorization' => 'Bearer ' . $user['token']];

        // 1. Lokasi: daftar lokasi awal + tambah lokasi baru + lihat + ubah
        $listLokasiAwal = $this->withHeaders($headers)->getJson('/api/lokasi-budidaya')->assertStatus(200);
        $this->assertCount(1, $listLokasiAwal->json('data'));

        $buatLokasi = $this->withHeaders($headers)->postJson('/api/lokasi-budidaya', [
            'nama_lokasi' => 'Tambak Sleman Utara',
            'alamat' => 'Jl. Kaliurang Km 14',
            'keterangan' => 'Kolam pembesaran nila',
        ])->assertStatus(201);

        $idLokasi = $buatLokasi->json('data.id_lokasi');
        $this->withHeaders($headers)->getJson("/api/lokasi-budidaya/{$idLokasi}")
            ->assertStatus(200)
            ->assertJsonPath('data.nama_lokasi', 'Tambak Sleman Utara');

        $this->withHeaders($headers)->putJson("/api/lokasi-budidaya/{$idLokasi}", [
            'nama_lokasi' => 'Tambak Sleman Baru',
            'alamat' => 'Sleman, DIY',
        ])->assertStatus(200)
            ->assertJsonPath('data.nama_lokasi', 'Tambak Sleman Baru');

        // 2. Kolam: tambah kolam + tolak kode kolam duplikat pada lokasi yang sama
        $buatKolam = $this->withHeaders($headers)->postJson('/api/kolam', [
            'id_lokasi' => $idLokasi,
            'kode_kolam' => 'KLM-A1',
            'nama_kolam' => 'Kolam Terpal A1',
            'jenis_kolam' => 'terpal',
            'luas_m2' => 24.5,
            'kapasitas_ikan' => 2000,
        ])->assertStatus(201)
            ->assertJsonPath('data.status', 'kosong');

        $idKolam = $buatKolam->json('data.id_kolam');

        $this->withHeaders($headers)->postJson('/api/kolam', [
            'id_lokasi' => $idLokasi,
            'kode_kolam' => 'klm-a1',
            'nama_kolam' => 'Kolam Duplikat',
            'jenis_kolam' => 'terpal',
            'luas_m2' => 20,
        ])->assertStatus(422)
            ->assertJsonStructure(['kesalahan' => ['kode_kolam']]);

        // Lokasi yang sudah punya kolam tidak boleh dihapus sembarangan
        $this->withHeaders($headers)->deleteJson("/api/lokasi-budidaya/{$idLokasi}")
            ->assertStatus(409);

        // 3. Siklus: buat siklus aktif -> status kolam berubah jadi aktif + estimasi panen Carbon
        $buatSiklus = $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $idKolam,
            'kode_siklus' => 'SIKLUS-A1-2027-01',
            'nama_siklus' => 'Siklus Nila Batch 1',
            'tanggal_mulai' => '2027-01-01',
            'jumlah_tebar_awal' => 2000,
            'berat_benih_awal_kg' => 20,
            'target_umur_panen_bulan' => 6,
            'kondisi_kolam' => 'Air jernih pH 7.2',
        ])->assertStatus(201)
            ->assertJsonPath('data.tanggal_estimasi_panen', '2027-07-01')
            ->assertJsonPath('data.status', 'aktif');

        $idSiklus = $buatSiklus->json('data.id_siklus');

        // Verifikasi status kolam otomatis berubah menjadi aktif
        $this->withHeaders($headers)->getJson("/api/kolam/{$idKolam}")
            ->assertStatus(200)
            ->assertJsonPath('data.status', 'aktif')
            ->assertJsonPath('data.kode_siklus_aktif', 'SIKLUS-A1-2027-01');

        // 4. Tolak siklus aktif ganda pada kolam yang sama
        $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $idKolam,
            'kode_siklus' => 'SIKLUS-A1-GANDA',
            'nama_siklus' => 'Siklus Ganda',
            'tanggal_mulai' => '2027-02-01',
            'jumlah_tebar_awal' => 1000,
            'target_umur_panen_bulan' => 5,
        ])->assertStatus(409);

        // 5. Ubah target umur panen -> estimasi panen ikut berubah
        $this->withHeaders($headers)->putJson("/api/siklus-budidaya/{$idSiklus}", [
            'id_kolam' => $idKolam,
            'kode_siklus' => 'SIKLUS-A1-2027-01',
            'nama_siklus' => 'Siklus Nila Batch 1 Revisi',
            'tanggal_mulai' => '2027-01-01',
            'jumlah_tebar_awal' => 2000,
            'berat_benih_awal_kg' => 20,
            'target_umur_panen_bulan' => 8,
            'status' => 'aktif',
        ])->assertStatus(200)
            ->assertJsonPath('data.tanggal_estimasi_panen', '2027-09-01');

        // 6. Tolak status 'dipanen' lewat endpoint status biasa
        $this->withHeaders($headers)->patchJson("/api/siklus-budidaya/{$idSiklus}/status", [
            'status' => 'dipanen',
        ])->assertStatus(422);

        // 7. Tutup siklus -> kolam kembali kosong
        $this->withHeaders($headers)->patchJson("/api/siklus-budidaya/{$idSiklus}/status", [
            'status' => 'ditutup',
            'tanggal_selesai' => '2027-03-01',
        ])->assertStatus(200)
            ->assertJsonPath('data.status', 'ditutup');

        $this->withHeaders($headers)->getJson("/api/kolam/{$idKolam}")
            ->assertStatus(200)
            ->assertJsonPath('data.status', 'kosong');
    }

    public function test_batas_dua_kolam_paket_gratis_setelah_uji_coba_berakhir(): void
    {
        $user = $this->daftarPengguna('gratis.limit@fishyid.test');
        $headers = ['Authorization' => 'Bearer ' . $user['token']];

        // Simulasikan masa uji coba sudah berakhir
        Langganan::where('id_pengguna', $user['id_pengguna'])->update([
            'uji_coba_dimulai_pada' => now()->subDays(90),
            'uji_coba_berakhir_pada' => now()->subDays(30),
        ]);

        $lokasi = $this->withHeaders($headers)->getJson('/api/lokasi-budidaya')->json('data.0');
        $idLokasi = $lokasi['id_lokasi'];

        for ($i = 1; $i <= 2; $i++) {
            $this->withHeaders($headers)->postJson('/api/kolam', [
                'id_lokasi' => $idLokasi,
                'kode_kolam' => "KLM-0{$i}",
                'nama_kolam' => "Kolam {$i}",
                'jenis_kolam' => 'terpal',
                'luas_m2' => 20,
            ])->assertStatus(201);
        }

        // Kolam ke-3 harus ditolak dengan HTTP 403
        $this->withHeaders($headers)->postJson('/api/kolam', [
            'id_lokasi' => $idLokasi,
            'kode_kolam' => 'KLM-03',
            'nama_kolam' => 'Kolam 3',
            'jenis_kolam' => 'beton',
            'luas_m2' => 25,
        ])->assertStatus(403)
            ->assertJsonPath('kesalahan.kode.0', 'BATAS_KOLAM_TERCAPAI');
    }

    public function test_proteksi_kepemilikan_data_anti_idor(): void
    {
        $penggunaA = $this->daftarPengguna('pemilik.a@fishyid.test', 'Pengguna A');
        $penggunaB = $this->daftarPengguna('pemilik.b@fishyid.test', 'Pengguna B');

        $headersA = ['Authorization' => 'Bearer ' . $penggunaA['token']];
        $headersB = ['Authorization' => 'Bearer ' . $penggunaB['token']];

        $lokasiB = $this->withHeaders($headersB)->postJson('/api/lokasi-budidaya', [
            'nama_lokasi' => 'Lokasi Rahasia B',
        ])->assertStatus(201)->json('data');

        $kolamB = $this->withHeaders($headersB)->postJson('/api/kolam', [
            'id_lokasi' => $lokasiB['id_lokasi'],
            'kode_kolam' => 'B-01',
            'nama_kolam' => 'Kolam B1',
            'jenis_kolam' => 'bioflok',
            'luas_m2' => 15,
        ])->assertStatus(201)->json('data');

        $siklusB = $this->withHeaders($headersB)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolamB['id_kolam'],
            'kode_siklus' => 'SIK-B-01',
            'nama_siklus' => 'Siklus B1',
            'tanggal_mulai' => '2027-01-10',
            'jumlah_tebar_awal' => 1500,
            'target_umur_panen_bulan' => 5,
        ])->assertStatus(201)->json('data');

        // Pengguna A tidak boleh mengakses atau mengubah data Pengguna B
        $this->withHeaders($headersA)->getJson("/api/lokasi-budidaya/{$lokasiB['id_lokasi']}")->assertStatus(404);
        $this->withHeaders($headersA)->putJson("/api/lokasi-budidaya/{$lokasiB['id_lokasi']}", [
            'nama_lokasi' => 'Dibajak A',
        ])->assertStatus(404);

        $this->withHeaders($headersA)->getJson("/api/kolam/{$kolamB['id_kolam']}")->assertStatus(404);
        $this->withHeaders($headersA)->postJson('/api/kolam', [
            'id_lokasi' => $lokasiB['id_lokasi'],
            'kode_kolam' => 'HACK-01',
            'nama_kolam' => 'Kolam Ilegal',
            'jenis_kolam' => 'terpal',
            'luas_m2' => 10,
        ])->assertStatus(422);

        $this->withHeaders($headersA)->getJson("/api/siklus-budidaya/{$siklusB['id_siklus']}")->assertStatus(404);
        $this->withHeaders($headersA)->patchJson("/api/siklus-budidaya/{$siklusB['id_siklus']}/status", [
            'status' => 'ditutup',
        ])->assertStatus(404);

        // Pengguna A tidak boleh membuat siklus pada kolam milik Pengguna B
        $this->withHeaders($headersA)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolamB['id_kolam'],
            'kode_siklus' => 'HACK-SIKLUS',
            'nama_siklus' => 'Siklus Ilegal',
            'tanggal_mulai' => '2027-01-12',
            'jumlah_tebar_awal' => 500,
            'target_umur_panen_bulan' => 4,
        ])->assertStatus(422)
            ->assertJsonStructure(['kesalahan' => ['id_kolam']]);
    }

    public function test_validasi_simpan_siklus_perawatan_duplikat_kode_dan_sinkron_dasbor(): void
    {
        $user = $this->daftarPengguna('siklus.validasi@fishyid.test', 'Bu Sari');
        $headers = ['Authorization' => 'Bearer ' . $user['token']];

        $idLokasi = $this->withHeaders($headers)->getJson('/api/lokasi-budidaya')->json('data.0.id_lokasi');
        $kolamPerawatan = $this->withHeaders($headers)->postJson('/api/kolam', [
            'id_lokasi' => $idLokasi,
            'kode_kolam' => 'K-PRW',
            'nama_kolam' => 'Kolam Perawatan',
            'jenis_kolam' => 'terpal',
            'luas_m2' => 12,
            'status' => 'perawatan',
        ])->assertStatus(201)->json('data');

        $kolamSiap = $this->withHeaders($headers)->postJson('/api/kolam', [
            'id_lokasi' => $idLokasi,
            'kode_kolam' => 'K-SIAP',
            'nama_kolam' => 'Kolam Siap',
            'jenis_kolam' => 'bioflok',
            'luas_m2' => 20,
            'status' => 'kosong',
        ])->assertStatus(201)->json('data');

        // 1. Validasi payload tidak valid ditolak HTTP 422
        $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolamSiap['id_kolam'],
            'kode_siklus' => 'X',
            'nama_siklus' => 'A',
            'tanggal_mulai' => '20-12-2026',
            'jumlah_tebar_awal' => 0,
            'target_umur_panen_bulan' => 40,
            'status' => 'dipanen',
        ])->assertStatus(422)
            ->assertJsonStructure([
                'kesalahan' => [
                    'kode_siklus',
                    'nama_siklus',
                    'tanggal_mulai',
                    'jumlah_tebar_awal',
                    'target_umur_panen_bulan',
                    'status',
                ],
            ]);

        // 2. Kolam berstatus perawatan ditolak HTTP 409
        $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolamPerawatan['id_kolam'],
            'kode_siklus' => 'SIK-PRW-01',
            'nama_siklus' => 'Siklus Perawatan',
            'tanggal_mulai' => '2026-12-20',
            'jumlah_tebar_awal' => 500,
            'target_umur_panen_bulan' => 4,
            'status' => 'aktif',
        ])->assertStatus(409);

        // 3. Simpan siklus ditutup lalu kirim ulang kode_siklus sama -> ditolak HTTP 422 agar tidak ganda
        $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolamSiap['id_kolam'],
            'kode_siklus' => 'SIK-HIST-01',
            'nama_siklus' => 'Siklus Riwayat 1',
            'tanggal_mulai' => '2026-08-01',
            'tanggal_selesai' => '2026-11-30',
            'jumlah_tebar_awal' => 1000,
            'target_umur_panen_bulan' => 4,
            'status' => 'ditutup',
        ])->assertStatus(201);

        $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolamSiap['id_kolam'],
            'kode_siklus' => 'sik-hist-01',
            'nama_siklus' => 'Siklus Riwayat Duplikat',
            'tanggal_mulai' => '2026-08-01',
            'tanggal_selesai' => '2026-11-30',
            'jumlah_tebar_awal' => 1000,
            'target_umur_panen_bulan' => 4,
            'status' => 'ditutup',
        ])->assertStatus(422)
            ->assertJsonStructure(['kesalahan' => ['kode_siklus']]);

        // 4. Simpan siklus aktif baru -> langsung tersimpan ke MySQL dan terbaca di ringkasan Dasbor
        $aktif = $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolamSiap['id_kolam'],
            'kode_siklus' => 'SIK-AKTIF-01',
            'nama_siklus' => 'Siklus Aktif Utama',
            'jenis_ikan' => 'Ikan Nila Merah',
            'tanggal_mulai' => '2026-12-20',
            'jumlah_tebar_awal' => 2500,
            'berat_benih_awal_kg' => 12.5,
            'target_umur_panen_bulan' => 5,
            'kondisi_kolam' => 'Baik, Air Siap Tebar',
            'status' => 'aktif',
        ])->assertStatus(201)->json('data');

        $this->assertDatabaseHas('siklus_budidaya', [
            'id_siklus' => $aktif['id_siklus'],
            'id_kolam' => $kolamSiap['id_kolam'],
            'kode_siklus' => 'SIK-AKTIF-01',
            'status' => 'aktif',
        ]);

        $this->withHeaders($headers)->getJson('/api/dasbor/ringkasan')
            ->assertStatus(200)
            ->assertJsonPath('data.jumlah_siklus_aktif', 1);
    }
}
