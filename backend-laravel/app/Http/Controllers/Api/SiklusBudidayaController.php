<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Http\Requests\Budidaya\SimpanSiklusRequest;
use App\Http\Requests\Budidaya\UbahStatusSiklusRequest;
use App\Http\Resources\SiklusBudidayaResource;
use App\Models\Kolam;
use App\Models\Pengguna;
use App\Models\SiklusBudidaya;
use App\Services\EvaluasiKinerjaService;
use App\Services\KepemilikanService;
use App\Services\LanggananService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;

class SiklusBudidayaController extends Controller
{
    public function __construct(
        private readonly KepemilikanService $kepemilikanService,
        private readonly EvaluasiKinerjaService $evaluasiService,
        private readonly LanggananService $langgananService
    ) {
    }

    public function index(Request $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $idLokasi = $request->query('id_lokasi');
        $idKolam = $request->query('id_kolam');
        $status = trim((string) $request->query('status', ''));
        $cari = trim((string) $request->query('cari', ''));

        $query = SiklusBudidaya::query()
            ->with(['kolam.lokasiBudidaya'])
            ->whereHas('kolam.lokasiBudidaya', function ($q) use ($idPengguna) {
                $q->where('id_pengguna', $idPengguna);
            });

        if ($idLokasi !== null && $idLokasi !== '') {
            $query->whereHas('kolam', function ($q) use ($idLokasi) {
                $q->where('id_lokasi', (int) $idLokasi);
            });
        }

        if ($idKolam !== null && $idKolam !== '') {
            $query->where('id_kolam', (int) $idKolam);
        }

        if ($status !== '') {
            $query->where('status', $status);
        }

        if ($cari !== '') {
            $query->where(function ($q) use ($cari) {
                $q->where('kode_siklus', 'like', "%{$cari}%")
                    ->orWhere('nama_siklus', 'like', "%{$cari}%")
                    ->orWhereHas('kolam', function ($kq) use ($cari) {
                        $kq->where('nama_kolam', 'like', "%{$cari}%");
                    });
            });
        }

        $daftar = $query->orderByDesc('id_siklus')->get();

        return ApiResponse::berhasil(
            'Daftar siklus budidaya berhasil dimuat',
            SiklusBudidayaResource::collection($daftar)->resolve()
        );
    }

    public function perbandingan(Request $request): JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $ringkasan = $this->langgananService->ringkasan($pengguna);

        if (!$ringkasan['hak_akses']['boleh_bandingkan_siklus']) {
            return ApiResponse::gagal(
                'Analisis dan perbandingan kinerja antarsiklus memerlukan Paket Premium (masa uji coba 60 hari telah berakhir).',
                403,
                [
                    'langganan' => ['Fitur perbandingan siklus memerlukan Paket Premium'],
                    'kode' => ['PAKET_PREMIUM_DIPERLUKAN'],
                ]
            );
        }

        $rawIds = trim((string) $request->query('daftar_id_siklus', ''));
        $daftarId = null;
        if ($rawIds !== '') {
            $daftarId = collect(explode(',', $rawIds))
                ->map(fn ($v) => (int) trim($v))
                ->filter(fn ($v) => $v > 0)
                ->values()
                ->all();
        }

        $perbandingan = $this->evaluasiService->kinerjaSiklus(
            (int) $pengguna->id_pengguna,
            $request,
            $daftarId
        );

        return ApiResponse::berhasil('Perbandingan kinerja antarsiklus berhasil dimuat', $perbandingan);
    }

    public function store(SimpanSiklusRequest $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $data = $request->validated();

        $hasil = DB::transaction(function () use ($idPengguna, $data) {
            $kolam = Kolam::where('id_kolam', (int) $data['id_kolam'])
                ->whereHas('lokasiBudidaya', function ($q) use ($idPengguna) {
                    $q->where('id_pengguna', $idPengguna);
                })
                ->lockForUpdate()
                ->first();

            if (!$kolam) {
                return ['error' => ApiResponse::validasiGagal([
                    'id_kolam' => ['Kolam tidak ditemukan atau bukan milik Anda'],
                ])];
            }

            if ($kolam->status === 'perawatan') {
                return ['error' => ApiResponse::gagal(
                    'Kolam sedang dalam status perawatan sehingga tidak dapat memulai siklus baru',
                    409
                )];
            }

            $sedangBerjalan = SiklusBudidaya::where('id_kolam', $kolam->id_kolam)
                ->whereIn('status', ['persiapan', 'aktif'])
                ->exists();

            if ($sedangBerjalan) {
                return ['error' => ApiResponse::gagal(
                    'Kolam ini sudah memiliki siklus berstatus persiapan atau aktif',
                    409
                )];
            }

            $siklus = SiklusBudidaya::create([
                'id_kolam' => $kolam->id_kolam,
                'kode_siklus' => $data['kode_siklus'],
                'nama_siklus' => $data['nama_siklus'],
                'jenis_ikan' => $data['jenis_ikan'] ?? null,
                'tanggal_mulai' => $data['tanggal_mulai'],
                'tanggal_selesai' => $data['status'] === 'ditutup' ? ($data['tanggal_selesai'] ?? now()->format('Y-m-d')) : null,
                'jumlah_tebar_awal' => $data['jumlah_tebar_awal'],
                'berat_benih_awal_kg' => $data['berat_benih_awal_kg'] ?? 0,
                'target_umur_panen_bulan' => $data['target_umur_panen_bulan'],
                'kondisi_kolam' => $data['kondisi_kolam'] ?? null,
                'status' => $data['status'],
            ]);

            if ($data['status'] === 'aktif') {
                $kolam->update(['status' => 'aktif']);
            }

            $siklus->load(['kolam.lokasiBudidaya']);

            return ['siklus' => $siklus];
        });

        if (isset($hasil['error'])) {
            return $hasil['error'];
        }

        return ApiResponse::berhasil(
            'Siklus budidaya berhasil dibuat',
            (new SiklusBudidayaResource($hasil['siklus']))->resolve(),
            201
        );
    }

    public function show(int $id_siklus): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $siklus = $this->kepemilikanService->siklusMilikPengguna($id_siklus, $idPengguna);

        if (!$siklus) {
            return ApiResponse::gagal('Siklus budidaya tidak ditemukan', 404);
        }

        return ApiResponse::berhasil(
            'Detail siklus budidaya berhasil dimuat',
            (new SiklusBudidayaResource($siklus))->resolve()
        );
    }

    public function update(SimpanSiklusRequest $request, int $id_siklus): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $data = $request->validated();

        $hasil = DB::transaction(function () use ($idPengguna, $id_siklus, $data) {
            $siklus = SiklusBudidaya::where('id_siklus', $id_siklus)
                ->whereHas('kolam.lokasiBudidaya', function ($q) use ($idPengguna) {
                    $q->where('id_pengguna', $idPengguna);
                })
                ->lockForUpdate()
                ->first();

            if (!$siklus) {
                return ['error' => ApiResponse::gagal('Siklus budidaya tidak ditemukan', 404)];
            }

            if (in_array($siklus->status, ['dipanen', 'ditutup'], true)) {
                return ['error' => ApiResponse::gagal(
                    $siklus->status === 'dipanen'
                        ? 'Siklus yang sudah dipanen tidak dapat diubah melalui endpoint ini'
                        : 'Siklus yang sudah ditutup tidak dapat dibuka kembali atau diubah',
                    409
                )];
            }

            $kolamBaru = Kolam::where('id_kolam', (int) $data['id_kolam'])
                ->whereHas('lokasiBudidaya', function ($q) use ($idPengguna) {
                    $q->where('id_pengguna', $idPengguna);
                })
                ->lockForUpdate()
                ->first();

            if (!$kolamBaru) {
                return ['error' => ApiResponse::validasiGagal([
                    'id_kolam' => ['Kolam tidak ditemukan atau bukan milik Anda'],
                ])];
            }

            if (in_array($data['status'], ['persiapan', 'aktif'], true)) {
                if ($kolamBaru->status === 'perawatan') {
                    return ['error' => ApiResponse::gagal(
                        'Kolam sedang dalam status perawatan',
                        409
                    )];
                }

                $bentrok = SiklusBudidaya::where('id_kolam', $kolamBaru->id_kolam)
                    ->where('id_siklus', '!=', $siklus->id_siklus)
                    ->whereIn('status', ['persiapan', 'aktif'])
                    ->exists();

                if ($bentrok) {
                    return ['error' => ApiResponse::gagal(
                        'Kolam tujuan sudah memiliki siklus berstatus persiapan atau aktif',
                        409
                    )];
                }
            }

            $idKolamLama = $siklus->id_kolam;

            $siklus->update([
                'id_kolam' => $kolamBaru->id_kolam,
                'kode_siklus' => $data['kode_siklus'],
                'nama_siklus' => $data['nama_siklus'],
                'jenis_ikan' => array_key_exists('jenis_ikan', $data) ? $data['jenis_ikan'] : $siklus->jenis_ikan,
                'tanggal_mulai' => $data['tanggal_mulai'],
                'tanggal_selesai' => $data['status'] === 'ditutup'
                    ? ($data['tanggal_selesai'] ?? $siklus->tanggal_selesai?->format('Y-m-d') ?? now()->format('Y-m-d'))
                    : null,
                'jumlah_tebar_awal' => $data['jumlah_tebar_awal'],
                'berat_benih_awal_kg' => $data['berat_benih_awal_kg'] ?? 0,
                'target_umur_panen_bulan' => $data['target_umur_panen_bulan'],
                'kondisi_kolam' => $data['kondisi_kolam'] ?? null,
                'status' => $data['status'],
            ]);

            $this->sinkronkanStatusKolam($kolamBaru);
            if ($idKolamLama !== $kolamBaru->id_kolam) {
                $kolamLama = Kolam::where('id_kolam', $idKolamLama)->lockForUpdate()->first();
                if ($kolamLama) {
                    $this->sinkronkanStatusKolam($kolamLama);
                }
            }

            $siklus->refresh();
            $siklus->load(['kolam.lokasiBudidaya']);

            return ['siklus' => $siklus];
        });

        if (isset($hasil['error'])) {
            return $hasil['error'];
        }

        return ApiResponse::berhasil(
            'Siklus budidaya berhasil diperbarui',
            (new SiklusBudidayaResource($hasil['siklus']))->resolve()
        );
    }

    public function ubahStatus(UbahStatusSiklusRequest $request, int $id_siklus): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $data = $request->validated();

        $hasil = DB::transaction(function () use ($idPengguna, $id_siklus, $data) {
            $siklus = SiklusBudidaya::where('id_siklus', $id_siklus)
                ->whereHas('kolam.lokasiBudidaya', function ($q) use ($idPengguna) {
                    $q->where('id_pengguna', $idPengguna);
                })
                ->lockForUpdate()
                ->first();

            if (!$siklus) {
                return ['error' => ApiResponse::gagal('Siklus budidaya tidak ditemukan', 404)];
            }

            if (in_array($siklus->status, ['dipanen', 'ditutup'], true)) {
                return ['error' => ApiResponse::gagal(
                    $siklus->status === 'dipanen'
                        ? 'Status siklus yang sudah dipanen tidak dapat diubah'
                        : 'Siklus yang sudah ditutup tidak dapat diaktifkan kembali',
                    409
                )];
            }

            $kolam = Kolam::where('id_kolam', $siklus->id_kolam)->lockForUpdate()->first();

            if (in_array($data['status'], ['persiapan', 'aktif'], true)) {
                if ($kolam && $kolam->status === 'perawatan') {
                    return ['error' => ApiResponse::gagal('Kolam sedang dalam perawatan', 409)];
                }

                $bentrok = SiklusBudidaya::where('id_kolam', $siklus->id_kolam)
                    ->where('id_siklus', '!=', $siklus->id_siklus)
                    ->whereIn('status', ['persiapan', 'aktif'])
                    ->exists();

                if ($bentrok) {
                    return ['error' => ApiResponse::gagal(
                        'Kolam sudah memiliki siklus aktif atau persiapan lain',
                        409
                    )];
                }
            }

            $tanggalSelesai = $data['status'] === 'ditutup'
                ? ($data['tanggal_selesai'] ?? $siklus->tanggal_selesai?->format('Y-m-d') ?? now()->format('Y-m-d'))
                : null;

            $siklus->update([
                'status' => $data['status'],
                'tanggal_selesai' => $tanggalSelesai,
            ]);

            if ($kolam) {
                $this->sinkronkanStatusKolam($kolam);
            }

            $siklus->refresh();
            $siklus->load(['kolam.lokasiBudidaya']);

            return ['siklus' => $siklus];
        });

        if (isset($hasil['error'])) {
            return $hasil['error'];
        }

        return ApiResponse::berhasil(
            'Status siklus budidaya berhasil diperbarui',
            (new SiklusBudidayaResource($hasil['siklus']))->resolve()
        );
    }

    public function destroy(int $id_siklus): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();

        $hasil = DB::transaction(function () use ($idPengguna, $id_siklus) {
            $siklus = SiklusBudidaya::where('id_siklus', $id_siklus)
                ->whereHas('kolam.lokasiBudidaya', function ($q) use ($idPengguna) {
                    $q->where('id_pengguna', $idPengguna);
                })
                ->lockForUpdate()
                ->first();

            if (!$siklus) {
                return ApiResponse::gagal('Siklus budidaya tidak ditemukan', 404);
            }

            if (
                $siklus->biayaProduksi()->exists()
                || $siklus->pemberianPakan()->exists()
                || $siklus->panen()->exists()
            ) {
                return ApiResponse::gagal(
                    'Siklus budidaya tidak dapat dihapus karena sudah memiliki catatan biaya, pakan, atau panen',
                    409
                );
            }

            $kolam = Kolam::where('id_kolam', $siklus->id_kolam)->lockForUpdate()->first();
            $siklus->delete();

            if ($kolam) {
                $this->sinkronkanStatusKolam($kolam);
            }

            return ApiResponse::berhasil('Siklus budidaya berhasil dihapus', null);
        });

        return $hasil;
    }

    private function sinkronkanStatusKolam(Kolam $kolam): void
    {
        if ($kolam->status === 'perawatan') {
            return;
        }

        $adaSiklusAktif = SiklusBudidaya::where('id_kolam', $kolam->id_kolam)
            ->where('status', 'aktif')
            ->exists();

        $kolam->update([
            'status' => $adaSiklusAktif ? 'aktif' : 'kosong',
        ]);
    }
}
