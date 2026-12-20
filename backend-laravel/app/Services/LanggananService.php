<?php

namespace App\Services;

use App\Models\Langganan;
use App\Models\Pengguna;
use App\Models\TransaksiLangganan;
use Carbon\Carbon;
use Illuminate\Support\Facades\DB;

class LanggananService
{
    public const BATAS_KOLAM_GRATIS = 2;

    public const LAMA_UJI_COBA_HARI = 60;

    public function daftarPaket(): array
    {
        return [
            [
                'kode_paket' => 'gratis',
                'nama_paket' => 'Paket Gratis',
                'harga' => 0,
                'durasi_hari' => null,
                'deskripsi' => 'Gratis selamanya hingga 2 kolam + bonus uji coba fitur lengkap 60 hari pertama.',
                'fitur' => [
                    'Maksimal 2 kolam budidaya (setelah masa uji coba berakhir)',
                    'Pencatatan biaya produksi, pemberian pakan, dan panen total',
                    'Manajemen siklus budidaya & sinkronisasi offline',
                    'Bonus uji coba Chatbot & Laporan Lengkap selama 60 hari pertama',
                ],
                'catatan_simulasi' => null,
            ],
            [
                'kode_paket' => 'premium_bulanan',
                'nama_paket' => 'Premium Bulanan',
                'harga' => 49000,
                'durasi_hari' => 30,
                'deskripsi' => 'Tanpa batas kolam, Chatbot dalam aplikasi, Laporan & Ekspor lengkap, serta perbandingan antarsiklus.',
                'fitur' => [
                    'Kelola kolam tanpa batas',
                    'Chatbot pencatatan otomatis di dalam aplikasi Fishy.id',
                    'Laporan lengkap, ekspor PDF/CSV, dan evaluasi keuangan',
                    'Analisis & perbandingan kinerja antarkolam dan antarsiklus',
                ],
                'catatan_simulasi' => 'Aktivasi Premium saat ini merupakan simulasi pengembangan, bukan transaksi pembayaran daring sungguhan.',
            ],
            [
                'kode_paket' => 'premium_tahunan',
                'nama_paket' => 'Premium Tahunan',
                'harga' => 490000,
                'durasi_hari' => 365,
                'deskripsi' => 'Hemat 2 bulan langganan (Rp 98.000/tahun) untuk budidaya multi-lokasi dan multi-kolam.',
                'fitur' => [
                    'Semua fitur Premium Bulanan',
                    'Hemat Rp 98.000 per tahun',
                    'Prioritas sinkronisasi & evaluasi multi-siklus',
                ],
                'catatan_simulasi' => 'Aktivasi Premium saat ini merupakan simulasi pengembangan, bukan transaksi pembayaran daring sungguhan.',
            ],
        ];
    }

    /**
     * Membuat data langganan awal (uji coba 60 hari) untuk pengguna baru.
     */
    public function buatLanggananAwal(Pengguna $pengguna): Langganan
    {
        $mulai = Carbon::now();
        $berakhir = $mulai->copy()->addDays(self::LAMA_UJI_COBA_HARI);

        return Langganan::create([
            'id_pengguna' => $pengguna->id_pengguna,
            'paket' => 'gratis',
            'status' => 'aktif',
            'uji_coba_dimulai_pada' => $mulai,
            'uji_coba_berakhir_pada' => $berakhir,
        ]);
    }

    /**
     * Memastikan status langganan terbaru dan menentukan apakah pengguna memiliki akses fitur penuh.
     * Digunakan oleh endpoint yang tidak membutuhkan jumlah kolam (mis. perbandingan siklus).
     */
    public function bolehAksesFiturPenuh(Pengguna $pengguna): bool
    {
        return $this->resolusiStatusLangganan($pengguna)['punya_akses_penuh'];
    }

    /**
     * Memeriksa dan memperbarui status langganan aktif/uji coba tanpa menghitung jumlah kolam.
     *
     * @return array{langganan: Langganan, sekarang: Carbon, dalam_uji_coba: bool, adalah_premium: bool, punya_akses_penuh: bool}
     */
    private function resolusiStatusLangganan(Pengguna $pengguna): array
    {
        $langganan = Langganan::where('id_pengguna', $pengguna->id_pengguna)->first();

        if (!$langganan) {
            $langganan = $this->buatLanggananAwal($pengguna);
        }

        $sekarang = Carbon::now();

        if (
            $langganan->paket === 'premium'
            && $langganan->premium_berakhir_pada !== null
            && $sekarang->gt($langganan->premium_berakhir_pada)
        ) {
            $langganan->update([
                'paket' => 'gratis',
                'status' => 'aktif',
            ]);
            $langganan->refresh();
        }

        $dalamUjiCoba = $langganan->paket === 'gratis'
            && $langganan->uji_coba_berakhir_pada !== null
            && $sekarang->lte($langganan->uji_coba_berakhir_pada);

        $adalahPremium = $langganan->paket === 'premium';

        return [
            'langganan' => $langganan,
            'sekarang' => $sekarang,
            'dalam_uji_coba' => $dalamUjiCoba,
            'adalah_premium' => $adalahPremium,
            'punya_akses_penuh' => $adalahPremium || $dalamUjiCoba,
        ];
    }

    /**
     * Menghitung ringkasan status langganan serta batas hak akses fitur pengguna.
     */
    public function ringkasan(Pengguna $pengguna, ?int $jumlahKolamTerpakai = null): array
    {
        $status = $this->resolusiStatusLangganan($pengguna);
        /** @var Langganan $langganan */
        $langganan = $status['langganan'];
        /** @var Carbon $sekarang */
        $sekarang = $status['sekarang'];
        $dalamUjiCoba = $status['dalam_uji_coba'];
        $adalahPremium = $status['adalah_premium'];
        $punyaAksesPenuh = $status['punya_akses_penuh'];

        $sisaHariUjiCoba = 0;
        if ($langganan->uji_coba_berakhir_pada && $sekarang->lt($langganan->uji_coba_berakhir_pada)) {
            $sisaHariUjiCoba = (int) ceil($sekarang->diffInSeconds($langganan->uji_coba_berakhir_pada) / 86400);
        }

        if ($jumlahKolamTerpakai === null) {
            $jumlahKolamTerpakai = (int) DB::table('kolam AS k')
                ->join('lokasi_budidaya AS l', 'l.id_lokasi', '=', 'k.id_lokasi')
                ->where('l.id_pengguna', $pengguna->id_pengguna)
                ->count();
        }

        $batasMaksimalKolam = $adalahPremium ? null : self::BATAS_KOLAM_GRATIS;
        $tingkatEfektif = $adalahPremium ? 'premium' : ($dalamUjiCoba ? 'uji_coba' : 'gratis');

        return [
            'paket' => $langganan->paket,
            'tingkat_efektif' => $tingkatEfektif,
            'status' => $langganan->status,
            'dalam_uji_coba' => $dalamUjiCoba,
            'uji_coba_dimulai_pada' => $langganan->uji_coba_dimulai_pada?->toIso8601String(),
            'uji_coba_berakhir_pada' => $langganan->uji_coba_berakhir_pada?->toIso8601String(),
            'sisa_hari_uji_coba' => $sisaHariUjiCoba,
            'premium_dimulai_pada' => $langganan->premium_dimulai_pada?->toIso8601String(),
            'premium_berakhir_pada' => $langganan->premium_berakhir_pada?->toIso8601String(),
            'jumlah_kolam_terpakai' => $jumlahKolamTerpakai,
            'batas_maksimal_kolam' => $batasMaksimalKolam,
            'hak_akses' => [
                'boleh_tambah_kolam' => $batasMaksimalKolam === null || $jumlahKolamTerpakai < $batasMaksimalKolam,
                'boleh_gunakan_chatbot' => $punyaAksesPenuh,
                'boleh_laporan_lengkap' => $punyaAksesPenuh,
                'boleh_ekspor_laporan' => $punyaAksesPenuh,
                'boleh_bandingkan_siklus' => $punyaAksesPenuh,
            ],
        ];
    }

    /**
     * Simulasi aktivasi Paket Premium bulanan atau tahunan.
     */
    public function tingkatkan(Pengguna $pengguna, string $kodePaket): array
    {
        $paket = collect($this->daftarPaket())
            ->first(fn ($p) => $p['kode_paket'] === $kodePaket && $p['kode_paket'] !== 'gratis');

        if (!$paket) {
            throw new \InvalidArgumentException('Paket langganan tidak valid.');
        }

        $sekarang = Carbon::now();
        $berakhir = $sekarang->copy()->addDays((int) $paket['durasi_hari']);

        DB::transaction(function () use ($pengguna, $paket, $sekarang, $berakhir) {
            $langganan = Langganan::where('id_pengguna', $pengguna->id_pengguna)->lockForUpdate()->first();
            if (!$langganan) {
                $langganan = $this->buatLanggananAwal($pengguna);
            }

            $langganan->update([
                'paket' => 'premium',
                'status' => 'aktif',
                'premium_dimulai_pada' => $sekarang,
                'premium_berakhir_pada' => $berakhir,
            ]);

            TransaksiLangganan::create([
                'id_pengguna' => $pengguna->id_pengguna,
                'kode_paket' => $paket['kode_paket'],
                'jumlah_pembayaran' => $paket['harga'],
                'status' => 'lunas_simulasi',
                'keterangan' => "Simulasi aktivasi {$paket['nama_paket']} pada aplikasi Fishy.id (bukan pembayaran daring sungguhan).",
            ]);
        });

        return [
            'nama_paket' => $paket['nama_paket'],
            'langganan' => $this->ringkasan($pengguna),
        ];
    }

    /**
     * Menurunkan paket pengguna kembali ke Paket Gratis.
     */
    public function turunkan(Pengguna $pengguna): array
    {
        DB::transaction(function () use ($pengguna) {
            $langganan = Langganan::where('id_pengguna', $pengguna->id_pengguna)->lockForUpdate()->first();
            if (!$langganan) {
                $langganan = $this->buatLanggananAwal($pengguna);
            }

            $langganan->update([
                'paket' => 'gratis',
                'status' => 'aktif',
                'premium_dimulai_pada' => null,
                'premium_berakhir_pada' => null,
            ]);

            TransaksiLangganan::create([
                'id_pengguna' => $pengguna->id_pengguna,
                'kode_paket' => 'gratis',
                'jumlah_pembayaran' => 0,
                'status' => 'diturunkan',
                'keterangan' => 'Pengguna menurunkan langganan kembali ke Paket Gratis.',
            ]);
        });

        return $this->ringkasan($pengguna);
    }

    public function riwayatTransaksi(Pengguna $pengguna): array
    {
        return TransaksiLangganan::where('id_pengguna', $pengguna->id_pengguna)
            ->orderByDesc('id_transaksi_langganan')
            ->limit(20)
            ->get()
            ->map(fn (TransaksiLangganan $trx) => [
                'id_transaksi_langganan' => $trx->id_transaksi_langganan,
                'kode_paket' => $trx->kode_paket,
                'jumlah_pembayaran' => (float) $trx->jumlah_pembayaran,
                'status' => $trx->status,
                'keterangan' => $trx->keterangan,
                'dibuat_pada' => $trx->dibuat_pada?->toIso8601String(),
            ])
            ->values()
            ->all();
    }
}
