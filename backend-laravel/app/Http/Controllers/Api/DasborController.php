<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Models\Pengguna;
use App\Services\EvaluasiKinerjaService;
use App\Services\LanggananService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class DasborController extends Controller
{
    public function __construct(
        private readonly EvaluasiKinerjaService $evaluasiService,
        private readonly LanggananService $langgananService
    ) {
    }

    public function ringkasan(Request $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();

        $jumlahEntitas = $this->evaluasiService->hitungJumlahEntitas($idPengguna, $request);
        $kinerjaSiklus = $this->evaluasiService->kinerjaSiklus($idPengguna, $request);
        $kinerjaKolam = $this->evaluasiService->kinerjaPerKolam($idPengguna, $request, $kinerjaSiklus);
        $rincianKategori = $this->evaluasiService->rincianBiayaPerKategori($idPengguna, $request);

        $siklusCollection = collect($kinerjaSiklus);
        $metrikAgregat = $this->evaluasiService->hitungMetrikKeuangan(
            (float) $siklusCollection->sum('total_biaya_produksi'),
            (float) $siklusCollection->sum('total_penggunaan_pakan_kg'),
            (float) $siklusCollection->sum('total_berat_panen_kg'),
            (float) $siklusCollection->sum('total_pendapatan')
        );

        $daftarEstimasiPanen = $siklusCollection
            ->filter(fn ($s) => in_array($s['status'], ['persiapan', 'aktif'], true) && !empty($s['tanggal_estimasi_panen']))
            ->sortBy('tanggal_estimasi_panen')
            ->map(fn ($s) => [
                'id_siklus' => $s['id_siklus'],
                'kode_siklus' => $s['kode_siklus'],
                'nama_siklus' => $s['nama_siklus'],
                'id_kolam' => $s['id_kolam'],
                'nama_kolam' => $s['nama_kolam'],
                'tanggal_mulai' => $s['tanggal_mulai'],
                'target_umur_panen_bulan' => $s['target_umur_panen_bulan'],
                'tanggal_estimasi_panen' => $s['tanggal_estimasi_panen'],
                'umur_budidaya_hari' => $s['umur_budidaya_hari'],
            ])
            ->values()
            ->all();

        $estimasiTerdekat = $daftarEstimasiPanen[0]['tanggal_estimasi_panen'] ?? null;
        $pengguna = Pengguna::find($idPengguna);
        $langganan = $pengguna ? $this->langgananService->ringkasan($pengguna) : null;
        $aktivitasTerkini = $this->evaluasiService->aktivitasTerkini($idPengguna, $request);

        return ApiResponse::berhasil('Ringkasan dasbor berhasil dimuat', array_merge(
            $jumlahEntitas,
            $metrikAgregat,
            [
                'jumlah_kategori_biaya' => count($rincianKategori),
                'tanggal_estimasi_panen' => $estimasiTerdekat,
                'daftar_estimasi_panen' => $daftarEstimasiPanen,
                'rincian_biaya_per_kategori' => $rincianKategori,
                'langganan' => $langganan,
                'aktivitas_terkini' => $aktivitasTerkini,
                'ringkasan_kinerja_kolam' => $kinerjaKolam,
                'ringkasan_kinerja_siklus' => $kinerjaSiklus,
            ]
        ));
    }
}
