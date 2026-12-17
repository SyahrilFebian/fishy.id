<?php

namespace Tests\Feature;

use Illuminate\Foundation\Testing\DatabaseTransactions;
use Tests\TestCase;

class BiayaDanPakanTest extends TestCase
{
    use DatabaseTransactions;

    private function siapkanSiklus(string $email, string $kodeKolam = 'KLM-01'): array
    {
        $daftar = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Peternak Uji',
            'email' => $email,
            'kata_sandi' => 'Password123!',
        ])->assertStatus(201);

        $token = $daftar->json('data.token');
        $headers = ['Authorization' => 'Bearer ' . $token];

        $lokasi = $this->withHeaders($headers)->getJson('/api/lokasi-budidaya')->json('data.0');
        $kolam = $this->withHeaders($headers)->postJson('/api/kolam', [
            'id_lokasi' => $lokasi['id_lokasi'],
            'kode_kolam' => $kodeKolam,
            'nama_kolam' => 'Kolam ' . $kodeKolam,
            'jenis_kolam' => 'terpal',
            'luas_m2' => 25,
        ])->assertStatus(201)->json('data');

        $siklus = $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolam['id_kolam'],
            'kode_siklus' => 'SIK-' . $kodeKolam,
            'nama_siklus' => 'Siklus ' . $kodeKolam,
            'tanggal_mulai' => '2026-10-01',
            'jumlah_tebar_awal' => 2000,
            'berat_benih_awal_kg' => 20,
            'target_umur_panen_bulan' => 4,
        ])->assertStatus(201)->json('data');

        return [
            'headers' => $headers,
            'id_lokasi' => $lokasi['id_lokasi'],
            'id_kolam' => $kolam['id_kolam'],
            'id_siklus' => $siklus['id_siklus'],
        ];
    }

    public function test_crud_biaya_produksi_hitung_total_backend_filter_uuid_dan_versi(): void
    {
        $data = $this->siapkanSiklus('biaya.test@fishyid.test');
        $h = $data['headers'];

        // Kirim total_biaya palsu dari client -> backend harus abaikan dan hitung jumlah * harga_satuan
        $buat = $this->withHeaders($h)->postJson('/api/biaya-produksi', [
            'id_siklus' => $data['id_siklus'],
            'tanggal_biaya' => '2026-10-05',
            'kategori_biaya' => 'pakan',
            'nama_item' => 'Pelet Hi-Pro 781-2',
            'jumlah' => 10,
            'satuan' => 'kg',
            'harga_satuan' => 12500,
            'total_biaya' => 1,
            'uuid_perangkat' => 'uuid-biaya-001',
            'keterangan' => 'Pembelian pakan awal',
        ])->assertStatus(201)
            ->assertJsonPath('data.total_biaya', 125000)
            ->assertJsonPath('data.versi', 1)
            ->assertJsonPath('data.uuid_perangkat', 'uuid-biaya-001');

        $idBiaya = $buat->json('data.id_biaya');

        // UUID duplikat ditolak
        $this->withHeaders($h)->postJson('/api/biaya-produksi', [
            'id_siklus' => $data['id_siklus'],
            'tanggal_biaya' => '2026-10-06',
            'kategori_biaya' => 'obat',
            'nama_item' => 'Probiotik',
            'jumlah' => 1,
            'satuan' => 'liter',
            'harga_satuan' => 50000,
            'uuid_perangkat' => 'uuid-biaya-001',
        ])->assertStatus(422)
            ->assertJsonStructure(['kesalahan' => ['uuid_perangkat']]);

        // Tambah biaya lain untuk menguji filter
        $this->withHeaders($h)->postJson('/api/biaya-produksi', [
            'id_siklus' => $data['id_siklus'],
            'tanggal_biaya' => '2026-10-15',
            'kategori_biaya' => 'benih',
            'nama_item' => 'Benih Nila Unggul',
            'jumlah' => 2000,
            'satuan' => 'ekor',
            'harga_satuan' => 600,
        ])->assertStatus(201)
            ->assertJsonPath('data.total_biaya', 1200000);

        // Uji filter kategori_biaya, rentang tanggal, dan cari
        $this->withHeaders($h)->getJson("/api/biaya-produksi?id_siklus={$data['id_siklus']}&kategori_biaya=pakan")
            ->assertStatus(200)
            ->assertJsonCount(1, 'data');

        $this->withHeaders($h)->getJson('/api/biaya-produksi?tanggal_mulai=2026-10-10&tanggal_selesai=2026-10-20')
            ->assertStatus(200)
            ->assertJsonCount(1, 'data');

        $this->withHeaders($h)->getJson('/api/biaya-produksi?cari=Pelet')
            ->assertStatus(200)
            ->assertJsonCount(1, 'data');

        // Update biaya -> versi naik menjadi 2 dan total_biaya dihitung ulang
        $this->withHeaders($h)->putJson("/api/biaya-produksi/{$idBiaya}", [
            'id_siklus' => $data['id_siklus'],
            'tanggal_biaya' => '2026-10-05',
            'kategori_biaya' => 'pakan',
            'nama_item' => 'Pelet Hi-Pro 781-2 Revisi',
            'jumlah' => 12,
            'satuan' => 'kg',
            'harga_satuan' => 13000,
        ])->assertStatus(200)
            ->assertJsonPath('data.total_biaya', 156000)
            ->assertJsonPath('data.versi', 2);

        // Hapus biaya
        $this->withHeaders($h)->deleteJson("/api/biaya-produksi/{$idBiaya}")->assertStatus(200);
        $this->withHeaders($h)->getJson("/api/biaya-produksi/{$idBiaya}")->assertStatus(404);
    }

    public function test_crud_pemberian_pakan_filter_versi_dan_format_waktu(): void
    {
        $data = $this->siapkanSiklus('pakan.test@fishyid.test', 'KLM-P1');
        $h = $data['headers'];

        $buat = $this->withHeaders($h)->postJson('/api/pemberian-pakan', [
            'id_siklus' => $data['id_siklus'],
            'tanggal_pemberian' => '2026-10-08',
            'waktu_pemberian' => '7:30',
            'jenis_pakan' => 'Pelet Apung 781-1',
            'jumlah_pakan_kg' => 6.5,
            'biaya_pakan' => 78000,
            'uuid_perangkat' => 'uuid-pakan-001',
            'keterangan' => 'Pakan pagi',
        ])->assertStatus(201)
            ->assertJsonPath('data.waktu_pemberian', '07:30:00')
            ->assertJsonPath('data.versi', 1);

        $idPakan = $buat->json('data.id_pemberian_pakan');

        // Filter lokasi, kolam, siklus, periode
        $this->withHeaders($h)->getJson("/api/pemberian-pakan?id_lokasi={$data['id_lokasi']}&id_kolam={$data['id_kolam']}&id_siklus={$data['id_siklus']}&tanggal_mulai=2026-10-01&tanggal_selesai=2026-10-31")
            ->assertStatus(200)
            ->assertJsonCount(1, 'data');

        // Update pakan -> versi bertambah
        $this->withHeaders($h)->putJson("/api/pemberian-pakan/{$idPakan}", [
            'id_siklus' => $data['id_siklus'],
            'tanggal_pemberian' => '2026-10-08',
            'waktu_pemberian' => '16:30:00',
            'jenis_pakan' => 'Pelet Apung 781-2',
            'jumlah_pakan_kg' => 7.25,
            'biaya_pakan' => 87000,
        ])->assertStatus(200)
            ->assertJsonPath('data.waktu_pemberian', '16:30:00')
            ->assertJsonPath('data.jumlah_pakan_kg', 7.25)
            ->assertJsonPath('data.versi', 2);

        $this->withHeaders($h)->deleteJson("/api/pemberian-pakan/{$idPakan}")->assertStatus(200);
    }

    public function test_proteksi_idor_biaya_dan_pakan(): void
    {
        $pemilikB = $this->siapkanSiklus('pemilik.bp.b@fishyid.test', 'KLM-B1');
        $daftarA = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Pengguna A',
            'email' => 'pemilik.bp.a@fishyid.test',
            'kata_sandi' => 'Password123!',
        ])->assertStatus(201);
        $hA = ['Authorization' => 'Bearer ' . $daftarA->json('data.token')];

        $biayaB = $this->withHeaders($pemilikB['headers'])->postJson('/api/biaya-produksi', [
            'id_siklus' => $pemilikB['id_siklus'],
            'tanggal_biaya' => '2026-10-05',
            'kategori_biaya' => 'lainnya',
            'nama_item' => 'Listrik',
            'jumlah' => 1,
            'harga_satuan' => 100000,
        ])->assertStatus(201)->json('data');

        $pakanB = $this->withHeaders($pemilikB['headers'])->postJson('/api/pemberian-pakan', [
            'id_siklus' => $pemilikB['id_siklus'],
            'tanggal_pemberian' => '2026-10-05',
            'waktu_pemberian' => '08:00:00',
            'jenis_pakan' => 'Pelet B',
            'jumlah_pakan_kg' => 5,
        ])->assertStatus(201)->json('data');

        // Pengguna A tidak boleh melihat, mengubah, atau menghapus milik Pengguna B
        $this->withHeaders($hA)->getJson("/api/biaya-produksi/{$biayaB['id_biaya']}")->assertStatus(404);
        $this->withHeaders($hA)->deleteJson("/api/biaya-produksi/{$biayaB['id_biaya']}")->assertStatus(404);
        $this->withHeaders($hA)->postJson('/api/biaya-produksi', [
            'id_siklus' => $pemilikB['id_siklus'],
            'tanggal_biaya' => '2026-10-05',
            'kategori_biaya' => 'pakan',
            'nama_item' => 'Ilegal',
            'jumlah' => 1,
            'harga_satuan' => 10000,
        ])->assertStatus(422);

        $this->withHeaders($hA)->getJson("/api/pemberian-pakan/{$pakanB['id_pemberian_pakan']}")->assertStatus(404);
        $this->withHeaders($hA)->deleteJson("/api/pemberian-pakan/{$pakanB['id_pemberian_pakan']}")->assertStatus(404);
    }
}
