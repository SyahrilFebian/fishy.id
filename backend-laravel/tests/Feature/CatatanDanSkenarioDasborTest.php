<?php

namespace Tests\Feature;

use Illuminate\Foundation\Testing\DatabaseTransactions;
use Tests\TestCase;

class CatatanDanSkenarioDasborTest extends TestCase
{
    use DatabaseTransactions;

    private function daftar(string $email, string $nama = 'Pembudidaya'): array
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

    public function test_crud_catatan_isolasi_pengguna_dan_sinkronisasi(): void
    {
        $userA = $this->daftar('catatan.a@fishyid.test', 'User A');
        $userB = $this->daftar('catatan.b@fishyid.test', 'User B');
        $hA = ['Authorization' => 'Bearer ' . $userA['token']];
        $hB = ['Authorization' => 'Bearer ' . $userB['token']];

        // Buat catatan untuk User A
        $created = $this->withHeaders($hA)->postJson('/api/catatan', [
            'judul' => 'Cek Kualitas Air Kolam',
            'isi' => 'pH pagi stabil 7.3 dan suhu air 28.5 C',
            'kategori' => 'kualitas_air',
            'uuid_perangkat' => 'uuid-note-a-1',
        ])->assertStatus(201)
            ->assertJsonPath('data.judul', 'Cek Kualitas Air Kolam')
            ->assertJsonPath('data.kategori', 'kualitas_air')
            ->json('data');

        $idCatatan = $created['id_catatan'];

        // User B tidak boleh melihat/mengedit/menghapus catatan User A
        $this->withHeaders($hB)->getJson("/api/catatan/{$idCatatan}")->assertStatus(404);
        $this->withHeaders($hB)->putJson("/api/catatan/{$idCatatan}", [
            'judul' => 'Dibajak',
            'isi' => 'Isi bajakan',
        ])->assertStatus(404);
        $this->withHeaders($hB)->deleteJson("/api/catatan/{$idCatatan}")->assertStatus(404);

        // User A edit catatan via PATCH
        $this->withHeaders($hA)->patchJson("/api/catatan/{$idCatatan}", [
            'judul' => 'Cek Kualitas Air Sore',
            'isi' => 'pH sore 7.4, oksigen terlarut aman',
            'kategori' => 'kualitas_air',
        ])->assertStatus(200)
            ->assertJsonPath('data.judul', 'Cek Kualitas Air Sore')
            ->assertJsonPath('data.versi', 2);

        // Push & Pull sinkronisasi offline untuk entitas catatan
        $this->withHeaders($hA)->postJson('/api/sinkronisasi/kirim', [
            'operasi' => [[
                'uuid_perangkat' => 'uuid-note-sync-1',
                'jenis_entitas' => 'catatan',
                'aksi' => 'buat',
                'muatan' => [
                    'judul' => 'Catatan Offline',
                    'isi' => 'Dicatat saat sinyal terputus',
                    'kategori' => 'umum',
                ],
            ]],
        ])->assertStatus(200)
            ->assertJsonPath('data.hasil.0.status', 'tersinkron');

        $pull = $this->withHeaders($hA)->getJson('/api/sinkronisasi/tarik')->assertStatus(200);
        $this->assertCount(2, $pull->json('data.catatan'));

        // Hapus catatan
        $this->withHeaders($hA)->deleteJson("/api/catatan/{$idCatatan}")->assertStatus(200);
        $this->withHeaders($hA)->getJson('/api/catatan')->assertStatus(200)->assertJsonCount(1, 'data');
    }

    public function test_skenario_end_to_end_pembaruan_dasbor_dinamis(): void
    {
        $user = $this->daftar('skenario.dasbor@fishyid.test', 'Pembudidaya Skenario');
        $h = ['Authorization' => 'Bearer ' . $user['token']];

        $lokasi = $this->withHeaders($h)->getJson('/api/lokasi-budidaya')->json('data.0');

        // 1. Tambah 1 kolam
        $kolam = $this->withHeaders($h)->postJson('/api/kolam', [
            'id_lokasi' => $lokasi['id_lokasi'],
            'kode_kolam' => 'SK-01',
            'nama_kolam' => 'Kolam Skenario 1',
            'jenis_kolam' => 'bioflok',
            'luas_m2' => 30,
            'kapasitas_ikan' => 1500,
        ])->assertStatus(201)->json('data');

        $this->withHeaders($h)->getJson('/api/dasbor/ringkasan')
            ->assertStatus(200)
            ->assertJsonPath('data.total_kolam', 1)
            ->assertJsonPath('data.hpp_per_kg', null);

        // 2. Tambah 1 siklus budidaya + jenis ikan
        $siklus = $this->withHeaders($h)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolam['id_kolam'],
            'kode_siklus' => 'SIK-SK-01',
            'nama_siklus' => 'Nila Merah Batch 1',
            'jenis_ikan' => 'Nila Merah',
            'tanggal_mulai' => '2026-10-01',
            'jumlah_tebar_awal' => 1000,
            'berat_benih_awal_kg' => 10,
            'target_umur_panen_bulan' => 4,
        ])->assertStatus(201)
            ->assertJsonPath('data.jenis_ikan', 'Nila Merah')
            ->json('data');

        $this->withHeaders($h)->getJson('/api/dasbor/ringkasan')
            ->assertStatus(200)
            ->assertJsonPath('data.jumlah_siklus_aktif', 1);

        // 3. Input pemberian pakan 5 kg
        $this->withHeaders($h)->postJson('/api/pemberian-pakan', [
            'id_siklus' => $siklus['id_siklus'],
            'tanggal_pemberian' => '2026-10-10',
            'waktu_pemberian' => '08:00:00',
            'jenis_pakan' => 'Pelet 781',
            'jumlah_pakan_kg' => 5,
        ])->assertStatus(201);

        // 4. Input pengeluaran Rp100.000
        $biaya = $this->withHeaders($h)->postJson('/api/biaya-produksi', [
            'id_siklus' => $siklus['id_siklus'],
            'tanggal_biaya' => '2026-10-10',
            'kategori_biaya' => 'pakan',
            'nama_item' => 'Pelet 781 1 Karung',
            'jumlah' => 1,
            'satuan' => 'karung',
            'harga_satuan' => 100000,
        ])->assertStatus(201)->json('data');

        $dasborSebelumPanen = $this->withHeaders($h)->getJson('/api/dasbor/ringkasan')
            ->assertStatus(200)
            ->assertJsonPath('data.total_penggunaan_pakan_kg', 5)
            ->assertJsonPath('data.total_biaya_produksi', 100000)
            ->assertJsonPath('data.jumlah_kategori_biaya', 1)
            ->json('data');

        $this->assertNotEmpty($dasborSebelumPanen['aktivitas_terkini']);
        $this->assertNotEmpty($dasborSebelumPanen['langganan']);

        // 5. Input panen 20 kg x Rp25.000 = Rp500.000 (HPP = 5.000, Laba = 400.000)
        $this->withHeaders($h)->postJson('/api/panen', [
            'id_siklus' => $siklus['id_siklus'],
            'tanggal_panen' => '2026-12-01',
            'jumlah_ikan' => 950,
            'total_berat_kg' => 20,
            'harga_per_kg' => 25000,
            'nama_pembeli' => 'Warung Ikan Sejahtera',
        ])->assertStatus(201)
            ->assertJsonPath('data.nama_pembeli', 'Warung Ikan Sejahtera')
            ->assertJsonPath('data.total_pendapatan', 500000);

        $dasborSetelahPanen = $this->withHeaders($h)->getJson('/api/dasbor/ringkasan')
            ->assertStatus(200)
            ->assertJsonPath('data.total_berat_panen_kg', 20)
            ->assertJsonPath('data.total_pendapatan', 500000)
            ->assertJsonPath('data.keuntungan', 400000)
            ->assertJsonPath('data.hpp_per_kg', 5000)
            ->assertJsonPath('data.jumlah_siklus_dipanen', 1)
            ->json('data');
        $this->assertArrayNotHasKey('estimasi_fcr', $dasborSetelahPanen);

        // 6. Edit pengeluaran menjadi Rp150.000 -> Dashboard hitung ulang
        $this->withHeaders($h)->putJson("/api/biaya-produksi/{$biaya['id_biaya']}", [
            'id_siklus' => $siklus['id_siklus'],
            'tanggal_biaya' => '2026-10-10',
            'kategori_biaya' => 'pakan',
            'nama_item' => 'Pelet 781 1 Karung Revisi',
            'jumlah' => 1,
            'satuan' => 'karung',
            'harga_satuan' => 150000,
        ])->assertStatus(200);

        $this->withHeaders($h)->getJson('/api/dasbor/ringkasan')
            ->assertStatus(200)
            ->assertJsonPath('data.total_biaya_produksi', 150000)
            ->assertJsonPath('data.keuntungan', 350000)
            ->assertJsonPath('data.hpp_per_kg', 7500);

        // 7. Hapus pengeluaran -> Dashboard hitung ulang ke Rp0 biaya
        $this->withHeaders($h)->deleteJson("/api/biaya-produksi/{$biaya['id_biaya']}")->assertStatus(200);

        $this->withHeaders($h)->getJson('/api/dasbor/ringkasan')
            ->assertStatus(200)
            ->assertJsonPath('data.total_biaya_produksi', 0)
            ->assertJsonPath('data.keuntungan', 500000)
            ->assertJsonPath('data.hpp_per_kg', 0);
    }
}
