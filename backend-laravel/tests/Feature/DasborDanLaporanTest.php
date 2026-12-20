<?php

namespace Tests\Feature;

use App\Models\Langganan;
use Illuminate\Foundation\Testing\DatabaseTransactions;
use Tests\TestCase;

class DasborDanLaporanTest extends TestCase
{
    use DatabaseTransactions;

    private function siapkanDataBudidaya(string $email): array
    {
        $daftar = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Evaluasi Pembudidaya',
            'email' => $email,
            'kata_sandi' => 'Password123!',
        ])->assertStatus(201);

        $headers = ['Authorization' => 'Bearer ' . $daftar->json('data.token')];
        $idPengguna = $daftar->json('data.pengguna.id_pengguna');
        $lokasi = $this->withHeaders($headers)->getJson('/api/lokasi-budidaya')->json('data.0');

        $kolam1 = $this->withHeaders($headers)->postJson('/api/kolam', [
            'id_lokasi' => $lokasi['id_lokasi'],
            'kode_kolam' => 'KLM-01',
            'nama_kolam' => 'Kolam Terpal 1',
            'jenis_kolam' => 'terpal',
            'luas_m2' => 25,
        ])->assertStatus(201)->json('data');

        $kolam2 = $this->withHeaders($headers)->postJson('/api/kolam', [
            'id_lokasi' => $lokasi['id_lokasi'],
            'kode_kolam' => 'KLM-02',
            'nama_kolam' => 'Kolam Bioflok 2',
            'jenis_kolam' => 'bioflok',
            'luas_m2' => 20,
        ])->assertStatus(201)->json('data');

        // Siklus 1 (nanti dipanen)
        $siklus1 = $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolam1['id_kolam'],
            'kode_siklus' => 'SIK-01',
            'nama_siklus' => 'Siklus Batch 1',
            'tanggal_mulai' => '2026-08-01',
            'jumlah_tebar_awal' => 2000,
            'berat_benih_awal_kg' => 20,
            'target_umur_panen_bulan' => 4,
        ])->assertStatus(201)->json('data');

        // Biaya produksi siklus 1: benih 1.200.000 + pakan 6.000.000 = 7.200.000
        $this->withHeaders($headers)->postJson('/api/biaya-produksi', [
            'id_siklus' => $siklus1['id_siklus'],
            'tanggal_biaya' => '2026-08-01',
            'kategori_biaya' => 'benih',
            'nama_item' => 'Benih Nila',
            'jumlah' => 2000,
            'satuan' => 'ekor',
            'harga_satuan' => 600,
        ])->assertStatus(201);

        $this->withHeaders($headers)->postJson('/api/biaya-produksi', [
            'id_siklus' => $siklus1['id_siklus'],
            'tanggal_biaya' => '2026-09-01',
            'kategori_biaya' => 'pakan',
            'nama_item' => 'Pelet Hi-Pro',
            'jumlah' => 500,
            'satuan' => 'kg',
            'harga_satuan' => 12000,
        ])->assertStatus(201);

        // Pemberian pakan siklus 1: 600 kg (biaya_pakan 7.200.000 tidak boleh dihitung ganda!)
        $this->withHeaders($headers)->postJson('/api/pemberian-pakan', [
            'id_siklus' => $siklus1['id_siklus'],
            'tanggal_pemberian' => '2026-09-10',
            'waktu_pemberian' => '07:30:00',
            'jenis_pakan' => 'Pelet Hi-Pro',
            'jumlah_pakan_kg' => 600,
            'biaya_pakan' => 7200000,
        ])->assertStatus(201);

        // Panen siklus 1: 500 kg x Rp 28.000 = Rp 14.000.000
        $this->withHeaders($headers)->postJson('/api/panen', [
            'id_siklus' => $siklus1['id_siklus'],
            'tanggal_panen' => '2026-11-15',
            'jumlah_ikan' => 1850,
            'total_berat_kg' => 500,
            'harga_per_kg' => 28000,
        ])->assertStatus(201);

        // Siklus 2 (masih aktif, belum panen)
        $siklus2 = $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolam2['id_kolam'],
            'kode_siklus' => 'SIK-02',
            'nama_siklus' => 'Siklus Batch 2',
            'tanggal_mulai' => '2026-11-01',
            'jumlah_tebar_awal' => 2500,
            'berat_benih_awal_kg' => 25,
            'target_umur_panen_bulan' => 5,
        ])->assertStatus(201)->json('data');

        $this->withHeaders($headers)->postJson('/api/biaya-produksi', [
            'id_siklus' => $siklus2['id_siklus'],
            'tanggal_biaya' => '2026-11-01',
            'kategori_biaya' => 'benih',
            'nama_item' => 'Benih Nila Merah',
            'jumlah' => 2500,
            'satuan' => 'ekor',
            'harga_satuan' => 600,
        ])->assertStatus(201);

        return [
            'headers' => $headers,
            'id_pengguna' => $idPengguna,
            'id_kolam1' => $kolam1['id_kolam'],
            'id_kolam2' => $kolam2['id_kolam'],
            'id_siklus1' => $siklus1['id_siklus'],
            'id_siklus2' => $siklus2['id_siklus'],
        ];
    }

    public function test_ringkasan_dasbor_rumus_keuangan_dan_tanpa_perhitungan_ganda(): void
    {
        $ctx = $this->siapkanDataBudidaya('dasbor.test@fishyid.test');

        // Total biaya = 7.200.000 (siklus 1) + 1.500.000 (siklus 2) = 8.700.000
        // Total pakan = 600 kg
        // Total berat panen = 500 kg
        // Total pendapatan = 14.000.000
        // Keuntungan = 14.000.000 - 8.700.000 = 5.300.000
        // HPP/kg = 8.700.000 / 500 = 17.400
        $res = $this->withHeaders($ctx['headers'])->getJson('/api/dasbor/ringkasan')
            ->assertStatus(200)
            ->assertJsonPath('data.total_lokasi', 1)
            ->assertJsonPath('data.total_kolam', 2)
            ->assertJsonPath('data.jumlah_siklus_aktif', 1)
            ->assertJsonPath('data.jumlah_siklus_dipanen', 1)
            ->assertJsonPath('data.total_biaya_produksi', 8700000)
            ->assertJsonPath('data.total_penggunaan_pakan_kg', 600)
            ->assertJsonPath('data.total_berat_panen_kg', 500)
            ->assertJsonPath('data.total_pendapatan', 14000000)
            ->assertJsonPath('data.keuntungan', 5300000)
            ->assertJsonPath('data.hpp_per_kg', 17400)
            ->assertJsonPath('data.tanggal_estimasi_panen', '2027-04-01');

        $data = $res->json('data');
        $this->assertArrayNotHasKey('growth_series', $data);
        $this->assertArrayNotHasKey('mortalities', $data);
        $this->assertArrayNotHasKey('total_sales_revenue', $data);
        $this->assertArrayNotHasKey('estimasi_fcr', $data);
        $this->assertArrayNotHasKey('fcr_tersedia', $data);
        $this->assertCount(2, $data['ringkasan_kinerja_kolam']);

        // Filter khusus kolam 2 (belum panen) -> HPP harus null + ada catatan metrik
        $filterKolam2 = $this->withHeaders($ctx['headers'])
            ->getJson("/api/dasbor/ringkasan?id_kolam={$ctx['id_kolam2']}")
            ->assertStatus(200)
            ->assertJsonPath('data.total_biaya_produksi', 1500000)
            ->assertJsonPath('data.hpp_per_kg', null);

        $this->assertNotEmpty($filterKolam2->json('data.catatan_metrik'));
    }

    public function test_laporan_perbandingan_dan_pembatasan_paket_gratis(): void
    {
        $ctx = $this->siapkanDataBudidaya('laporan.test@fishyid.test');
        $h = $ctx['headers'];

        // Uji laporan semua
        $laporanSemua = $this->withHeaders($h)->getJson('/api/laporan?jenis_laporan=semua')
            ->assertStatus(200)
            ->assertJsonPath('data.jenis_laporan', 'semua')
            ->assertJsonPath('data.ringkasan_keuangan.total_biaya_produksi', 8700000)
            ->assertJsonCount(2, 'data.perbandingan_siklus')
            ->assertJsonCount(3, 'data.biaya_produksi')
            ->assertJsonCount(1, 'data.pemberian_pakan')
            ->assertJsonCount(1, 'data.panen');

        $this->assertArrayNotHasKey('samplings', $laporanSemua->json('data'));
        $this->assertArrayNotHasKey('mortalities', $laporanSemua->json('data'));
        $this->assertArrayNotHasKey('sales', $laporanSemua->json('data'));

        // Uji perbandingan siklus dengan filter id_kolam
        $perbandingan = $this->withHeaders($h)->getJson("/api/siklus-budidaya/perbandingan?id_kolam={$ctx['id_kolam1']}")
            ->assertStatus(200)
            ->assertJsonCount(1, 'data')
            ->assertJsonPath('data.0.hpp_per_kg', 14400)
            ->json('data.0');
        $this->assertArrayNotHasKey('estimasi_fcr', $perbandingan);

        // Uji filter tanggal pada laporan biaya
        $this->withHeaders($h)->getJson('/api/laporan?jenis_laporan=biaya&tanggal_mulai=2026-10-01&tanggal_selesai=2026-11-30')
            ->assertStatus(200)
            ->assertJsonCount(1, 'data.biaya_produksi');

        // Setelah masa uji coba berakhir pada paket Gratis, laporan lengkap & perbandingan ditolak 403
        Langganan::where('id_pengguna', $ctx['id_pengguna'])->update([
            'uji_coba_dimulai_pada' => now()->subDays(90),
            'uji_coba_berakhir_pada' => now()->subDays(10),
        ]);

        $this->withHeaders($h)->getJson('/api/laporan?jenis_laporan=semua')
            ->assertStatus(403)
            ->assertJsonPath('kesalahan.kode.0', 'PAKET_PREMIUM_DIPERLUKAN');

        $this->withHeaders($h)->getJson('/api/siklus-budidaya/perbandingan')
            ->assertStatus(403)
            ->assertJsonPath('kesalahan.kode.0', 'PAKET_PREMIUM_DIPERLUKAN');
    }

    public function test_ringkasan_dasbor_jumlah_query_optimal(): void
    {
        $ctx = $this->siapkanDataBudidaya('query.dasbor@fishyid.test');

        \Illuminate\Support\Facades\DB::flushQueryLog();
        \Illuminate\Support\Facades\DB::enableQueryLog();

        $res = $this->withHeaders($ctx['headers'])
            ->getJson('/api/dasbor/ringkasan')
            ->assertStatus(200);

        $queries = \Illuminate\Support\Facades\DB::getQueryLog();
        \Illuminate\Support\Facades\DB::disableQueryLog();

        // Sebelum optimasi: ~30+ query Eloquent/whereHas bersarang. Setelah optimasi: <= 12 query (JOIN + UNION ALL).
        $this->assertLessThanOrEqual(
            12,
            count($queries),
            'Jumlah query ringkasan dasbor terlalu banyak: ' . count($queries)
        );
        $this->assertNotEmpty($res->json('data.aktivitas_terkini'));
    }

    public function test_perbandingan_siklus_query_terkonsolidasi_dan_terisolasi_pengguna(): void
    {
        $ctx = $this->siapkanDataBudidaya('perbandingan.query@fishyid.test');
        $other = $this->siapkanDataBudidaya('perbandingan.lain@fishyid.test');

        \Illuminate\Support\Facades\DB::flushQueryLog();
        \Illuminate\Support\Facades\DB::enableQueryLog();

        $res = $this->withHeaders($ctx['headers'])
            ->getJson("/api/siklus-budidaya/perbandingan?daftar_id_siklus={$ctx['id_siklus1']},{$ctx['id_siklus2']},{$other['id_siklus1']}")
            ->assertStatus(200)
            ->assertJsonCount(2, 'data');

        $queries = \Illuminate\Support\Facades\DB::getQueryLog();
        \Illuminate\Support\Facades\DB::disableQueryLog();

        // Sebelum optimasi: 7 query HTTP (auth pengguna + langganan + count kolam + siklus + biaya + pakan + panen).
        // Setelah optimasi: <= 3 query HTTP (1 auth pengguna + 1 cek langganan tanpa count kolam + 1 SQL terkonsolidasi).
        $this->assertLessThanOrEqual(
            3,
            count($queries),
            'Jumlah query perbandingan siklus melebihi batas: ' . count($queries)
        );

        $data = collect($res->json('data'))->keyBy('id_siklus');
        $this->assertFalse($data->has($other['id_siklus1']), 'Data siklus pengguna lain tidak boleh ikut terbaca.');
        $this->assertSame(7200000, (int) round((float) $data[$ctx['id_siklus1']]['total_biaya_produksi']));
        $this->assertSame(14400, (int) round((float) $data[$ctx['id_siklus1']]['hpp_per_kg']));
        $this->assertSame(1500000, (int) round((float) $data[$ctx['id_siklus2']]['total_biaya_produksi']));
        $this->assertNull($data[$ctx['id_siklus2']]['hpp_per_kg']);
    }
}
