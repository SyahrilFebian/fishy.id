<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Http\Resources\BiayaProduksiResource;
use App\Http\Resources\PanenResource;
use App\Http\Resources\PemberianPakanResource;
use App\Models\BiayaProduksi;
use App\Models\Panen;
use App\Models\PemberianPakan;
use App\Models\Pengguna;
use App\Services\EvaluasiKinerjaService;
use App\Services\KepemilikanService;
use App\Services\LanggananService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class LaporanController extends Controller
{
    private const JENIS_VALID = ['semua', 'biaya', 'pakan', 'panen', 'keuangan', 'perbandingan', 'ringkas'];

    public function __construct(
        private readonly EvaluasiKinerjaService $evaluasiService,
        private readonly KepemilikanService $kepemilikanService,
        private readonly LanggananService $langgananService
    ) {
    }

    public function index(Request $request): JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $idPengguna = (int) $pengguna->id_pengguna;

        $jenis = strtolower(trim((string) $request->query('jenis_laporan', 'semua')));
        if (!in_array($jenis, self::JENIS_VALID, true)) {
            return ApiResponse::validasiGagal([
                'jenis_laporan' => ['Jenis laporan harus salah satu dari: semua, biaya, pakan, panen, keuangan, perbandingan'],
            ]);
        }

        if ($jenis !== 'ringkas') {
            $ringkasanLangganan = $this->langgananService->ringkasan($pengguna);
            if (!$ringkasanLangganan['hak_akses']['boleh_laporan_lengkap']) {
                return ApiResponse::gagal(
                    'Laporan budidaya lengkap dan analisis perbandingan memerlukan Paket Premium (masa uji coba 60 hari telah berakhir).',
                    403,
                    [
                        'langganan' => ['Fitur laporan lengkap memerlukan Paket Premium'],
                        'kode' => ['PAKET_PREMIUM_DIPERLUKAN'],
                    ]
                );
            }
        }

        $perbandinganSiklus = $this->evaluasiService->kinerjaSiklus($idPengguna, $request);
        $siklusCollection = collect($perbandinganSiklus);
        $ringkasanKeuangan = $this->evaluasiService->hitungMetrikKeuangan(
            (float) $siklusCollection->sum('total_biaya_produksi'),
            (float) $siklusCollection->sum('total_penggunaan_pakan_kg'),
            (float) $siklusCollection->sum('total_berat_panen_kg'),
            (float) $siklusCollection->sum('total_pendapatan')
        );

        $biaya = [];
        if (in_array($jenis, ['semua', 'biaya'], true)) {
            $biayaQuery = BiayaProduksi::query()->with(['siklusBudidaya.kolam.lokasiBudidaya']);
            $this->kepemilikanService->terapkanFilterCakupan($biayaQuery, $idPengguna, $request, 'tanggal_biaya');
            if ($request->filled('kategori_biaya')) {
                $biayaQuery->where('kategori_biaya', strtolower((string) $request->query('kategori_biaya')));
            }
            $biaya = BiayaProduksiResource::collection(
                $biayaQuery->orderByDesc('tanggal_biaya')->orderByDesc('id_biaya')->get()
            )->resolve();
        }

        $pakan = [];
        if (in_array($jenis, ['semua', 'pakan'], true)) {
            $pakanQuery = PemberianPakan::query()->with(['siklusBudidaya.kolam.lokasiBudidaya']);
            $this->kepemilikanService->terapkanFilterCakupan($pakanQuery, $idPengguna, $request, 'tanggal_pemberian');
            $pakan = PemberianPakanResource::collection(
                $pakanQuery->orderByDesc('tanggal_pemberian')->orderByDesc('waktu_pemberian')->get()
            )->resolve();
        }

        $panen = [];
        if (in_array($jenis, ['semua', 'panen'], true)) {
            $panenQuery = Panen::query()->with(['siklusBudidaya.kolam.lokasiBudidaya']);
            $this->kepemilikanService->terapkanFilterCakupan($panenQuery, $idPengguna, $request, 'tanggal_panen');
            $panen = PanenResource::collection(
                $panenQuery->orderByDesc('tanggal_panen')->orderByDesc('id_panen')->get()
            )->resolve();
        }

        $rincianKategori = in_array($jenis, ['semua', 'biaya', 'keuangan', 'ringkas'], true)
            ? $this->evaluasiService->rincianBiayaPerKategori($idPengguna, $request)
            : [];

        return ApiResponse::berhasil('Laporan evaluasi kinerja berhasil dimuat', [
            'jenis_laporan' => $jenis,
            'dibuat_pada' => now()->toIso8601String(),
            'ringkasan_keuangan' => $ringkasanKeuangan,
            'rincian_biaya_per_kategori' => $rincianKategori,
            'perbandingan_siklus' => in_array($jenis, ['semua', 'keuangan', 'perbandingan', 'ringkas'], true)
                ? $perbandinganSiklus
                : [],
            'biaya_produksi' => $biaya,
            'pemberian_pakan' => $pakan,
            'panen' => $panen,
        ]);
    }
}
