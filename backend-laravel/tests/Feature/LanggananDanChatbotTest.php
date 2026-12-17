<?php

namespace Tests\Feature;

use App\Models\BiayaProduksi;
use App\Models\Langganan;
use App\Models\Panen;
use App\Models\PemberianPakan;
use Illuminate\Foundation\Testing\DatabaseTransactions;
use Tests\TestCase;

class LanggananDanChatbotTest extends TestCase
{
    use DatabaseTransactions;

    private function siapkanPenggunaDenganKolam(string $email): array
    {
        $daftar = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Pengguna Chatbot',
            'email' => $email,
            'kata_sandi' => 'Password123!',
        ])->assertStatus(201);

        $headers = ['Authorization' => 'Bearer ' . $daftar->json('data.token')];
        $idPengguna = $daftar->json('data.pengguna.id_pengguna');
        $lokasi = $this->withHeaders($headers)->getJson('/api/lokasi-budidaya')->json('data.0');

        $kolam = $this->withHeaders($headers)->postJson('/api/kolam', [
            'id_lokasi' => $lokasi['id_lokasi'],
            'kode_kolam' => 'A1',
            'nama_kolam' => 'Kolam Terpal A1',
            'jenis_kolam' => 'terpal',
            'luas_m2' => 24,
        ])->assertStatus(201)->json('data');

        $siklus = $this->withHeaders($headers)->postJson('/api/siklus-budidaya', [
            'id_kolam' => $kolam['id_kolam'],
            'kode_siklus' => 'SIK-A1-01',
            'nama_siklus' => 'Siklus A1',
            'tanggal_mulai' => '2026-09-01',
            'jumlah_tebar_awal' => 2000,
            'berat_benih_awal_kg' => 20,
            'target_umur_panen_bulan' => 4,
        ])->assertStatus(201)->json('data');

        return [
            'headers' => $headers,
            'id_pengguna' => $idPengguna,
            'id_lokasi' => $lokasi['id_lokasi'],
            'id_kolam' => $kolam['id_kolam'],
            'id_siklus' => $siklus['id_siklus'],
        ];
    }

    public function test_langganan_uji_coba_tingkatkan_turunkan_dan_kedaluwarsa_otomatis(): void
    {
        $ctx = $this->siapkanPenggunaDenganKolam('langganan.test@fishyid.test');
        $h = $ctx['headers'];

        $awal = $this->withHeaders($h)->getJson('/api/langganan')
            ->assertStatus(200)
            ->assertJsonPath('data.langganan.paket', 'gratis')
            ->assertJsonPath('data.langganan.tingkat_efektif', 'uji_coba')
            ->assertJsonPath('data.langganan.dalam_uji_coba', true);
        $this->assertCount(3, $awal->json('data.daftar_paket'));

        // Upgrade ke Premium Bulanan
        $this->withHeaders($h)->postJson('/api/langganan/tingkatkan', [
            'kode_paket' => 'premium_bulanan',
        ])->assertStatus(200)
            ->assertJsonPath('data.paket', 'premium')
            ->assertJsonPath('data.tingkat_efektif', 'premium')
            ->assertJsonPath('data.batas_maksimal_kolam', null)
            ->assertJsonPath('data.hak_akses.boleh_tambah_kolam', true);

        // Downgrade kembali ke Gratis
        $this->withHeaders($h)->postJson('/api/langganan/turunkan')
            ->assertStatus(200)
            ->assertJsonPath('data.paket', 'gratis');

        // Upgrade lalu simulasikan premium kedaluwarsa -> otomatis kembali ke paket Gratis
        $this->withHeaders($h)->postJson('/api/langganan/tingkatkan', [
            'kode_paket' => 'premium_tahunan',
        ])->assertStatus(200);

        Langganan::where('id_pengguna', $ctx['id_pengguna'])->update([
            'uji_coba_berakhir_pada' => now()->subDays(10),
            'premium_berakhir_pada' => now()->subDay(),
        ]);

        $setelahKedaluwarsa = $this->withHeaders($h)->getJson('/api/langganan')
            ->assertStatus(200)
            ->assertJsonPath('data.langganan.paket', 'gratis')
            ->assertJsonPath('data.langganan.tingkat_efektif', 'gratis')
            ->assertJsonPath('data.langganan.hak_akses.boleh_gunakan_chatbot', false);

        $this->assertGreaterThanOrEqual(3, count($setelahKedaluwarsa->json('data.riwayat_transaksi')));

        // Chatbot ditolak saat uji coba habis & paket kembali gratis
        $this->withHeaders($h)->postJson('/api/chatbot/pesan', [
            'pesan' => 'Beli pakan 10 kg seharga Rp100.000 untuk kolam A1.',
        ])->assertStatus(403);
    }

    public function test_chatbot_biaya_pakan_panen_klarifikasi_konfirmasi_dan_batal(): void
    {
        $ctx = $this->siapkanPenggunaDenganKolam('chatbot.test@fishyid.test');
        $h = $ctx['headers'];

        // 1. Biaya produksi via chatbot (tidak boleh masuk DB sebelum konfirmasi)
        $pesanBiaya = $this->withHeaders($h)->postJson('/api/chatbot/pesan', [
            'pesan' => 'Beli pakan 10 kg seharga Rp100.000 untuk kolam A1.',
        ])->assertStatus(200)
            ->assertJsonPath('data.draf.jenis_data', 'biaya_produksi')
            ->assertJsonPath('data.draf.status', 'menunggu_konfirmasi')
            ->assertJsonPath('data.draf.muatan.total_biaya', 100000);

        $this->assertEquals(0, BiayaProduksi::where('id_siklus', $ctx['id_siklus'])->count());

        $idDrafBiaya = $pesanBiaya->json('data.draf.id_draf');
        $this->withHeaders($h)->postJson("/api/chatbot/konfirmasi/{$idDrafBiaya}")
            ->assertStatus(200)
            ->assertJsonPath('data.draf.status', 'dikonfirmasi')
            ->assertJsonPath('data.data_tersimpan.jenis_data', 'biaya_produksi');

        $this->assertEquals(1, BiayaProduksi::where('id_siklus', $ctx['id_siklus'])->count());

        // 2. Pemberian pakan via chatbot + konfirmasi teks "ya"
        $this->withHeaders($h)->postJson('/api/chatbot/pesan', [
            'pesan' => 'Beri pakan 5 kg pelet 781 kolam A1 pagi',
        ])->assertStatus(200)
            ->assertJsonPath('data.draf.jenis_data', 'pemberian_pakan')
            ->assertJsonPath('data.draf.status', 'menunggu_konfirmasi')
            ->assertJsonPath('data.draf.muatan.waktu_pemberian', '07:30:00');

        $this->withHeaders($h)->postJson('/api/chatbot/pesan', [
            'pesan' => 'ya',
        ])->assertStatus(200)
            ->assertJsonPath('data.draf.status', 'dikonfirmasi')
            ->assertJsonPath('data.data_tersimpan.jenis_data', 'pemberian_pakan');

        $this->assertEquals(1, PemberianPakan::where('id_siklus', $ctx['id_siklus'])->count());

        // 3. Fitur yang dihapus (sampling/kematian/penjualan) ditolak dengan jelas
        $this->withHeaders($h)->postJson('/api/chatbot/pesan', [
            'pesan' => 'Ikan mati 5 ekor kolam A1',
        ])->assertStatus(200)
            ->assertJsonPath('data.draf.status', 'dibatalkan');

        // 4. Pembatalan draf eksplisit
        $drafBatal = $this->withHeaders($h)->postJson('/api/chatbot/pesan', [
            'pesan' => 'Beli obat Rp50.000 kolam A1',
        ])->assertStatus(200)->json('data.draf.id_draf');

        $this->withHeaders($h)->postJson("/api/chatbot/batal/{$drafBatal}")
            ->assertStatus(200)
            ->assertJsonPath('data.draf.status', 'dibatalkan');

        // 5. Panen via chatbot: klarifikasi kolom kurang -> konfirmasi -> siklus dipanen & kolam kosong
        $panenKurang = $this->withHeaders($h)->postJson('/api/chatbot/pesan', [
            'pesan' => 'Panen 450 kg harga Rp28.000/kg kolam A1',
        ])->assertStatus(200)
            ->assertJsonPath('data.draf.jenis_data', 'panen')
            ->assertJsonPath('data.draf.status', 'perlu_klarifikasi');

        $idDrafPanen = $panenKurang->json('data.draf.id_draf');
        $this->assertContains('jumlah_ikan', $panenKurang->json('data.draf.kolom_kurang'));

        $this->withHeaders($h)->postJson('/api/chatbot/pesan', [
            'pesan' => '1600 ekor',
            'id_draf' => $idDrafPanen,
        ])->assertStatus(200)
            ->assertJsonPath('data.draf.status', 'menunggu_konfirmasi')
            ->assertJsonPath('data.draf.muatan.total_pendapatan', 12600000);

        $this->withHeaders($h)->postJson("/api/chatbot/konfirmasi/{$idDrafPanen}")
            ->assertStatus(200)
            ->assertJsonPath('data.draf.status', 'dikonfirmasi')
            ->assertJsonPath('data.data_tersimpan.jenis_data', 'panen');

        $this->assertEquals(1, Panen::where('id_siklus', $ctx['id_siklus'])->count());
        $this->withHeaders($h)->getJson("/api/siklus-budidaya/{$ctx['id_siklus']}")
            ->assertJsonPath('data.status', 'dipanen');
        $this->withHeaders($h)->getJson("/api/kolam/{$ctx['id_kolam']}")
            ->assertJsonPath('data.status', 'kosong');

        // 6. Riwayat pesan chatbot dapat dimuat dan pesan individual dapat dihapus
        $riwayat = $this->withHeaders($h)->getJson('/api/chatbot/pesan')
            ->assertStatus(200);
        $this->assertNotEmpty($riwayat->json('data.daftar_pesan'));

        $idPesan = $riwayat->json('data.daftar_pesan.0.id_pesan');
        $this->withHeaders($h)->deleteJson("/api/chatbot/pesan/{$idPesan}")
            ->assertStatus(200)
            ->assertJson(['berhasil' => true]);
    }
}
