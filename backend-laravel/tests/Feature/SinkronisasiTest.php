<?php

namespace Tests\Feature;

use App\Models\BiayaProduksi;
use App\Models\PemberianPakan;
use Illuminate\Foundation\Testing\DatabaseTransactions;
use Tests\TestCase;

class SinkronisasiTest extends TestCase
{
    use DatabaseTransactions;

    private function siapkanSiklus(string $email): array
    {
        $daftar = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Pengguna Sync',
            'email' => $email,
            'kata_sandi' => 'Password123!',
        ])->assertStatus(201);

        $headers = ['Authorization' => 'Bearer ' . $daftar->json('data.token')];
        $lokasi = $this->withHeaders($headers)->getJson('/api/lokasi-budidaya')->json('data.0');

        $kolam = $this->withHeaders($headers)->postJson('/api/kolam', [
            'id_lokasi' => $lokasi['id_lokasi'],
            'kode_kolam' => 'SYN-01',
            'nama_kolam' => 'Kolam Sync 1',
            'jenis_kolam' => 'terpal',
            'luas_m2' => 24,
        ])->assertStatus(201)->json('data');

        $siklus = $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolam['id_kolam'],
            'kode_siklus' => 'SIK-SYN-01',
            'nama_siklus' => 'Siklus Sync 1',
            'tanggal_mulai' => '2026-10-01',
            'jumlah_tebar_awal' => 2000,
            'berat_benih_awal_kg' => 20,
            'target_umur_panen_bulan' => 4,
        ])->assertStatus(201)->json('data');

        return [
            'headers' => $headers,
            'id_kolam' => $kolam['id_kolam'],
            'id_siklus' => $siklus['id_siklus'],
        ];
    }

    public function test_kirim_deduplikasi_uuid_konflik_versi_dan_tarik_snapshot(): void
    {
        $ctx = $this->siapkanSiklus('sync.utama@fishyid.test');
        $h = $ctx['headers'];

        // 1. Kirim buat biaya_produksi & pemberian_pakan
        $kirim1 = $this->withHeaders($h)->postJson('/api/sinkronisasi/kirim', [
            'operasi' => [
                [
                    'uuid_perangkat' => 'offline-biaya-101',
                    'jenis_entitas' => 'biaya_produksi',
                    'aksi' => 'buat',
                    'muatan' => [
                        'id_siklus' => $ctx['id_siklus'],
                        'tanggal_biaya' => '2026-10-05',
                        'kategori_biaya' => 'pakan',
                        'nama_item' => 'Pelet Offline',
                        'jumlah' => 5,
                        'satuan' => 'kg',
                        'harga_satuan' => 12000,
                        'total_biaya' => 1,
                    ],
                ],
                [
                    'uuid_perangkat' => 'offline-pakan-101',
                    'jenis_entitas' => 'pemberian_pakan',
                    'aksi' => 'buat',
                    'muatan' => [
                        'id_siklus' => $ctx['id_siklus'],
                        'tanggal_pemberian' => '2026-10-06',
                        'waktu_pemberian' => '07:30',
                        'jenis_pakan' => 'Pelet 781',
                        'jumlah_pakan_kg' => 4.5,
                        'biaya_pakan' => 54000,
                    ],
                ],
            ],
        ])->assertStatus(200)
            ->assertJsonPath('data.hasil.0.status', 'tersinkron')
            ->assertJsonPath('data.hasil.0.versi', 1)
            ->assertJsonPath('data.hasil.1.status', 'tersinkron');

        $idBiayaServer = $kirim1->json('data.hasil.0.id_server');
        $this->assertEquals(60000, (float) BiayaProduksi::find($idBiayaServer)->total_biaya);

        // 2. Kirim ulang UUID yang sama -> harus diduplikasi (tidak membuat baris ganda)
        $this->withHeaders($h)->postJson('/api/sinkronisasi/kirim', [
            'operasi' => [
                [
                    'uuid_perangkat' => 'offline-biaya-101',
                    'jenis_entitas' => 'biaya_produksi',
                    'aksi' => 'buat',
                    'muatan' => [
                        'id_siklus' => $ctx['id_siklus'],
                        'tanggal_biaya' => '2026-10-05',
                        'kategori_biaya' => 'pakan',
                        'nama_item' => 'Pelet Offline',
                        'jumlah' => 5,
                        'harga_satuan' => 12000,
                    ],
                ],
            ],
        ])->assertStatus(200)
            ->assertJsonPath('data.hasil.0.status', 'diduplikasi')
            ->assertJsonPath('data.hasil.0.id_server', $idBiayaServer);

        $this->assertEquals(1, BiayaProduksi::where('uuid_perangkat', 'offline-biaya-101')->count());

        // 3. Simulasikan perubahan di server (versi naik ke 2), lalu perangkat kirim ubah dengan versi_dasar = 1 -> konflik
        $this->withHeaders($h)->putJson("/api/biaya-produksi/{$idBiayaServer}", [
            'id_siklus' => $ctx['id_siklus'],
            'tanggal_biaya' => '2026-10-05',
            'kategori_biaya' => 'pakan',
            'nama_item' => 'Pelet Server Baru',
            'jumlah' => 6,
            'satuan' => 'kg',
            'harga_satuan' => 12000,
        ])->assertStatus(200)
            ->assertJsonPath('data.versi', 2);

        $konflik = $this->withHeaders($h)->postJson('/api/sinkronisasi/kirim', [
            'operasi' => [
                [
                    'uuid_perangkat' => 'offline-biaya-101',
                    'jenis_entitas' => 'biaya_produksi',
                    'aksi' => 'ubah',
                    'id_server' => $idBiayaServer,
                    'versi_dasar' => 1,
                    'muatan' => [
                        'id_siklus' => $ctx['id_siklus'],
                        'tanggal_biaya' => '2026-10-05',
                        'kategori_biaya' => 'pakan',
                        'nama_item' => 'Pelet Offline Konflik',
                        'jumlah' => 8,
                        'satuan' => 'kg',
                        'harga_satuan' => 12000,
                    ],
                ],
            ],
        ])->assertStatus(200)
            ->assertJsonPath('data.hasil.0.status', 'konflik')
            ->assertJsonPath('data.hasil.0.versi_server', 2);
        $this->assertEquals('Pelet Server Baru', $konflik->json('data.hasil.0.data_server.nama_item'));

        // 4. Resolusi konflik dengan menang_perangkat -> menimpa server dan menaikkan versi ke 3
        $this->withHeaders($h)->postJson('/api/sinkronisasi/kirim', [
            'operasi' => [
                [
                    'uuid_perangkat' => 'offline-biaya-101',
                    'jenis_entitas' => 'biaya_produksi',
                    'aksi' => 'ubah',
                    'id_server' => $idBiayaServer,
                    'versi_dasar' => 1,
                    'resolusi' => 'menang_perangkat',
                    'muatan' => [
                        'id_siklus' => $ctx['id_siklus'],
                        'tanggal_biaya' => '2026-10-05',
                        'kategori_biaya' => 'pakan',
                        'nama_item' => 'Pelet Menang Perangkat',
                        'jumlah' => 8,
                        'satuan' => 'kg',
                        'harga_satuan' => 12000,
                    ],
                ],
            ],
        ])->assertStatus(200)
            ->assertJsonPath('data.hasil.0.status', 'tersinkron')
            ->assertJsonPath('data.hasil.0.versi', 3);

        // 5. Catat panen online -> pastikan masuk snapshot tarik
        $this->withHeaders($h)->postJson('/api/panen', [
            'id_siklus' => $ctx['id_siklus'],
            'tanggal_panen' => '2026-11-20',
            'jumlah_ikan' => 1800,
            'total_berat_kg' => 450,
            'harga_per_kg' => 28000,
        ])->assertStatus(201);

        $tarik = $this->withHeaders($h)->getJson('/api/sinkronisasi/tarik')
            ->assertStatus(200)
            ->assertJsonCount(1, 'data.lokasi_budidaya')
            ->assertJsonCount(1, 'data.kolam')
            ->assertJsonCount(1, 'data.siklus_budidaya')
            ->assertJsonCount(1, 'data.biaya_produksi')
            ->assertJsonCount(1, 'data.pemberian_pakan')
            ->assertJsonCount(1, 'data.panen');

        $snap = $tarik->json('data');
        $this->assertGreaterThan(0, (int) ($snap['kolam'][0]['id_kolam'] ?? 0));
        $this->assertNotEmpty($snap['kolam'][0]['nama_kolam'] ?? null);
        $this->assertArrayHasKey('waktu_server', $snap);
        $this->assertArrayNotHasKey('samplings', $snap);
        $this->assertArrayNotHasKey('mortalities', $snap);
        $this->assertArrayNotHasKey('sales', $snap);
    }

    public function test_tolak_panen_fitur_dihapus_dan_lintas_pengguna_pada_sinkronisasi(): void
    {
        $jumlahBiayaSebelum = BiayaProduksi::where('id_siklus', 1)->count();
        $jumlahPakanSebelum = PemberianPakan::count();
        $pemilikB = $this->siapkanSiklus('sync.b@fishyid.test');
        $daftarA = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Pengguna A',
            'email' => 'sync.a@fishyid.test',
            'kata_sandi' => 'Password123!',
        ])->assertStatus(201);
        $hA = ['Authorization' => 'Bearer ' . $daftarA->json('data.token')];

        $res = $this->withHeaders($hA)->postJson('/api/sinkronisasi/kirim', [
            'operasi' => [
                [
                    'uuid_perangkat' => 'panen-offline-ilegal',
                    'jenis_entitas' => 'panen',
                    'aksi' => 'buat',
                    'muatan' => ['id_siklus' => 1],
                ],
                [
                    'uuid_perangkat' => 'sampling-dihapus',
                    'jenis_entitas' => 'sampling',
                    'aksi' => 'buat',
                    'muatan' => ['id_siklus' => 1],
                ],
                [
                    'uuid_perangkat' => 'idor-biaya-b',
                    'jenis_entitas' => 'biaya_produksi',
                    'aksi' => 'buat',
                    'muatan' => [
                        'id_siklus' => $pemilikB['id_siklus'],
                        'tanggal_biaya' => '2026-10-05',
                        'kategori_biaya' => 'pakan',
                        'nama_item' => 'Ilegal',
                        'jumlah' => 1,
                        'harga_satuan' => 10000,
                    ],
                ],
            ],
        ])->assertStatus(200)
            ->assertJsonPath('data.hasil.0.status', 'ditolak')
            ->assertJsonPath('data.hasil.1.status', 'tidak_didukung')
            ->assertJsonPath('data.hasil.2.status', 'gagal');

        $this->assertEquals($jumlahBiayaSebelum, BiayaProduksi::where('id_siklus', 1)->count());
        $this->assertEquals(0, BiayaProduksi::where('uuid_perangkat', 'idor-biaya-b')->count());
        $this->assertEquals($jumlahPakanSebelum, PemberianPakan::count());
        $this->assertNotNull($res->json('data.hasil.2.pesan'));
    }
}
