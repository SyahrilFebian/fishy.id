<?php

namespace Tests\Feature;

use Illuminate\Foundation\Testing\DatabaseTransactions;
use Tests\TestCase;

class PanenTest extends TestCase
{
    use DatabaseTransactions;

    private function siapkanKolamDanSiklus(string $email, string $statusSiklus = 'aktif'): array
    {
        $daftar = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Pembudidaya Panen',
            'email' => $email,
            'kata_sandi' => 'Password123!',
        ])->assertStatus(201);

        $headers = ['Authorization' => 'Bearer ' . $daftar->json('data.token')];
        $lokasi = $this->withHeaders($headers)->getJson('/api/lokasi-budidaya')->json('data.0');

        $kolam = $this->withHeaders($headers)->postJson('/api/kolam', [
            'id_lokasi' => $lokasi['id_lokasi'],
            'kode_kolam' => 'KLM-PN1',
            'nama_kolam' => 'Kolam Panen 1',
            'jenis_kolam' => 'terpal',
            'luas_m2' => 30,
        ])->assertStatus(201)->json('data');

        $siklus = $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolam['id_kolam'],
            'kode_siklus' => 'SIK-PN-01',
            'nama_siklus' => 'Siklus Panen 1',
            'tanggal_mulai' => '2026-08-01',
            'jumlah_tebar_awal' => 2000,
            'berat_benih_awal_kg' => 20,
            'target_umur_panen_bulan' => 4,
            'status' => $statusSiklus,
        ])->assertStatus(201)->json('data');

        return [
            'headers' => $headers,
            'id_kolam' => $kolam['id_kolam'],
            'id_siklus' => $siklus['id_siklus'],
        ];
    }

    public function test_panen_otomatis_mengubah_status_siklus_kolam_dan_cegah_panen_ganda(): void
    {
        $ctx = $this->siapkanKolamDanSiklus('panen.utama@fishyid.test');
        $h = $ctx['headers'];

        // 1. Catat panen total (nilai total_pendapatan palsu dari client harus diabaikan)
        $catat = $this->withHeaders($h)->postJson('/api/panen', [
            'id_siklus' => $ctx['id_siklus'],
            'tanggal_panen' => '2026-11-15',
            'jumlah_ikan' => 1850,
            'total_berat_kg' => 500,
            'harga_per_kg' => 28000,
            'total_pendapatan' => 999,
            'keterangan' => 'Panen total batch 1',
        ])->assertStatus(201)
            ->assertJsonPath('data.total_pendapatan', 14000000)
            ->assertJsonPath('data.status_siklus', 'dipanen')
            ->assertJsonPath('data.status_kolam', 'kosong');

        $idPanen = $catat->json('data.id_panen');

        // 2. Pastikan siklus menjadi dipanen & tanggal_selesai terisi
        $this->withHeaders($h)->getJson("/api/siklus-budidaya/{$ctx['id_siklus']}")
            ->assertStatus(200)
            ->assertJsonPath('data.status', 'dipanen')
            ->assertJsonPath('data.tanggal_selesai', '2026-11-15');

        // 3. Pastikan kolam kembali kosong
        $this->withHeaders($h)->getJson("/api/kolam/{$ctx['id_kolam']}")
            ->assertStatus(200)
            ->assertJsonPath('data.status', 'kosong');

        // 4. Tolak pencatatan panen ganda pada siklus yang sama
        $this->withHeaders($h)->postJson('/api/panen', [
            'id_siklus' => $ctx['id_siklus'],
            'tanggal_panen' => '2026-11-16',
            'jumlah_ikan' => 100,
            'total_berat_kg' => 30,
            'harga_per_kg' => 28000,
        ])->assertStatus(409);

        // 5. Ubah tanggal panen -> tanggal_selesai siklus ikut berubah & total pendapatan dihitung ulang
        $this->withHeaders($h)->putJson("/api/panen/{$idPanen}", [
            'tanggal_panen' => '2026-11-18',
            'jumlah_ikan' => 1860,
            'total_berat_kg' => 510,
            'harga_per_kg' => 29000,
            'keterangan' => 'Koreksi timbangan',
        ])->assertStatus(200)
            ->assertJsonPath('data.total_pendapatan', 14790000);

        $this->withHeaders($h)->getJson("/api/siklus-budidaya/{$ctx['id_siklus']}")
            ->assertStatus(200)
            ->assertJsonPath('data.tanggal_selesai', '2026-11-18');

        // 6. Mulai siklus baru di kolam yang sudah kosong -> berhasil, lalu hapus panen lama harus ditolak
        $siklusBaru = $this->withHeaders($h)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $ctx['id_kolam'],
            'kode_siklus' => 'SIK-PN-02',
            'nama_siklus' => 'Siklus Panen 2',
            'tanggal_mulai' => '2026-11-25',
            'jumlah_tebar_awal' => 2200,
            'target_umur_panen_bulan' => 4,
        ])->assertStatus(201);

        $this->assertEquals('aktif', $siklusBaru->json('data.status'));

        // Hapus panen lama ditolak karena kolam sudah memiliki siklus baru
        $this->withHeaders($h)->deleteJson("/api/panen/{$idPanen}")
            ->assertStatus(409);
    }

    public function test_hapus_panen_sah_memulihkan_status_siklus_dan_kolam(): void
    {
        $ctx = $this->siapkanKolamDanSiklus('panen.hapus@fishyid.test');
        $h = $ctx['headers'];

        $idPanen = $this->withHeaders($h)->postJson('/api/panen', [
            'id_siklus' => $ctx['id_siklus'],
            'tanggal_panen' => '2026-11-15',
            'jumlah_ikan' => 1800,
            'total_berat_kg' => 450,
            'harga_per_kg' => 27000,
        ])->assertStatus(201)->json('data.id_panen');

        $this->withHeaders($h)->deleteJson("/api/panen/{$idPanen}")
            ->assertStatus(200);

        $this->withHeaders($h)->getJson("/api/siklus-budidaya/{$ctx['id_siklus']}")
            ->assertStatus(200)
            ->assertJsonPath('data.status', 'aktif')
            ->assertJsonPath('data.tanggal_selesai', null);

        $this->withHeaders($h)->getJson("/api/kolam/{$ctx['id_kolam']}")
            ->assertStatus(200)
            ->assertJsonPath('data.status', 'aktif');
    }

    public function test_panen_hanya_boleh_pada_siklus_aktif_dan_proteksi_idor(): void
    {
        $ctxPersiapan = $this->siapkanKolamDanSiklus('panen.persiapan@fishyid.test', 'persiapan');
        $this->withHeaders($ctxPersiapan['headers'])->postJson('/api/panen', [
            'id_siklus' => $ctxPersiapan['id_siklus'],
            'tanggal_panen' => '2026-11-15',
            'jumlah_ikan' => 1000,
            'total_berat_kg' => 250,
            'harga_per_kg' => 28000,
        ])->assertStatus(409);

        $pemilikB = $this->siapkanKolamDanSiklus('panen.b@fishyid.test');
        $panenB = $this->withHeaders($pemilikB['headers'])->postJson('/api/panen', [
            'id_siklus' => $pemilikB['id_siklus'],
            'tanggal_panen' => '2026-11-15',
            'jumlah_ikan' => 1500,
            'total_berat_kg' => 400,
            'harga_per_kg' => 28000,
        ])->assertStatus(201)->json('data');

        $daftarA = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Pengguna A',
            'email' => 'panen.a@fishyid.test',
            'kata_sandi' => 'Password123!',
        ])->assertStatus(201);
        $hA = ['Authorization' => 'Bearer ' . $daftarA->json('data.token')];

        $this->withHeaders($hA)->getJson("/api/panen/{$panenB['id_panen']}")->assertStatus(404);
        $this->withHeaders($hA)->deleteJson("/api/panen/{$panenB['id_panen']}")->assertStatus(404);
        $this->withHeaders($hA)->postJson('/api/panen', [
            'id_siklus' => $pemilikB['id_siklus'],
            'tanggal_panen' => '2026-11-15',
            'jumlah_ikan' => 100,
            'total_berat_kg' => 50,
            'harga_per_kg' => 28000,
        ])->assertStatus(422);
    }
}
