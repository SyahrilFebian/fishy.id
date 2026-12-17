<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Http\Requests\Budidaya\SimpanKolamRequest;
use App\Http\Resources\KolamResource;
use App\Models\Kolam;
use App\Models\Pengguna;
use App\Services\KepemilikanService;
use App\Services\LanggananService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class KolamController extends Controller
{
    public function __construct(
        private readonly KepemilikanService $kepemilikanService,
        private readonly LanggananService $langgananService
    ) {
    }

    public function index(Request $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $idLokasi = $request->query('id_lokasi');
        $status = trim((string) $request->query('status', ''));
        $cari = trim((string) $request->query('cari', ''));

        $query = Kolam::query()
            ->select('kolam.*')
            ->with('lokasiBudidaya')
            ->whereHas('lokasiBudidaya', function ($q) use ($idPengguna) {
                $q->where('id_pengguna', $idPengguna);
            })
            ->selectSub(function ($sub) {
                $sub->from('siklus_budidaya')
                    ->whereColumn('siklus_budidaya.id_kolam', 'kolam.id_kolam')
                    ->where('siklus_budidaya.status', 'aktif')
                    ->orderByDesc('siklus_budidaya.id_siklus')
                    ->limit(1)
                    ->select('kode_siklus');
            }, 'kode_siklus_aktif');

        if ($idLokasi !== null && $idLokasi !== '') {
            $query->where('id_lokasi', (int) $idLokasi);
        }

        if ($status !== '') {
            $query->where('status', $status);
        }

        if ($cari !== '') {
            $query->where(function ($q) use ($cari) {
                $q->where('nama_kolam', 'like', "%{$cari}%")
                    ->orWhere('kode_kolam', 'like', "%{$cari}%")
                    ->orWhere('jenis_kolam', 'like', "%{$cari}%");
            });
        }

        $daftar = $query->orderByDesc('id_kolam')->get();

        return ApiResponse::berhasil(
            'Daftar kolam berhasil dimuat',
            KolamResource::collection($daftar)->resolve()
        );
    }

    public function store(SimpanKolamRequest $request): JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $ringkasan = $this->langgananService->ringkasan($pengguna);

        if (!$ringkasan['hak_akses']['boleh_tambah_kolam']) {
            $maks = $ringkasan['batas_maksimal_kolam'];
            $pakai = $ringkasan['jumlah_kolam_terpakai'];

            return ApiResponse::gagal(
                "Batas maksimal Paket Gratis tercapai ({$pakai}/{$maks} kolam). Tingkatkan ke Paket Premium untuk menambah kolam tanpa batas.",
                403,
                [
                    'kolam' => ['Batas kolam Paket Gratis tercapai'],
                    'kode' => ['BATAS_KOLAM_TERCAPAI'],
                ]
            );
        }

        $data = $request->validated();
        $lokasi = $this->kepemilikanService->lokasiMilikPengguna((int) $data['id_lokasi'], $pengguna->id_pengguna);

        if (!$lokasi) {
            return ApiResponse::validasiGagal([
                'id_lokasi' => ['Lokasi budidaya tidak ditemukan atau bukan milik Anda'],
            ]);
        }

        $duplikat = Kolam::where('id_lokasi', $lokasi->id_lokasi)
            ->where('kode_kolam', $data['kode_kolam'])
            ->exists();

        if ($duplikat) {
            return ApiResponse::validasiGagal([
                'kode_kolam' => ['Kode kolam sudah digunakan pada lokasi ini'],
            ]);
        }

        $kolam = Kolam::create([
            'id_lokasi' => $lokasi->id_lokasi,
            'kode_kolam' => $data['kode_kolam'],
            'nama_kolam' => $data['nama_kolam'],
            'jenis_kolam' => $data['jenis_kolam'],
            'luas_m2' => $data['luas_m2'],
            'kapasitas_ikan' => $data['kapasitas_ikan'] ?? 0,
            'status' => $data['status'] ?? 'kosong',
        ]);

        $kolam->load('lokasiBudidaya');
        $kolam->kode_siklus_aktif = null;

        return ApiResponse::berhasil(
            'Kolam berhasil ditambahkan',
            (new KolamResource($kolam))->resolve(),
            201
        );
    }

    public function show(int $id_kolam): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $kolam = $this->kepemilikanService->kolamMilikPengguna($id_kolam, $idPengguna);

        if (!$kolam) {
            return ApiResponse::gagal('Kolam tidak ditemukan', 404);
        }

        $kolam->kode_siklus_aktif = $kolam->siklusBudidaya()
            ->where('status', 'aktif')
            ->orderByDesc('id_siklus')
            ->value('kode_siklus');

        return ApiResponse::berhasil(
            'Detail kolam berhasil dimuat',
            (new KolamResource($kolam))->resolve()
        );
    }

    public function update(SimpanKolamRequest $request, int $id_kolam): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $kolam = $this->kepemilikanService->kolamMilikPengguna($id_kolam, $idPengguna);

        if (!$kolam) {
            return ApiResponse::gagal('Kolam tidak ditemukan', 404);
        }

        $data = $request->validated();
        $lokasi = $this->kepemilikanService->lokasiMilikPengguna((int) $data['id_lokasi'], $idPengguna);

        if (!$lokasi) {
            return ApiResponse::validasiGagal([
                'id_lokasi' => ['Lokasi budidaya tidak ditemukan atau bukan milik Anda'],
            ]);
        }

        $duplikat = Kolam::where('id_lokasi', $lokasi->id_lokasi)
            ->where('kode_kolam', $data['kode_kolam'])
            ->where('id_kolam', '!=', $kolam->id_kolam)
            ->exists();

        if ($duplikat) {
            return ApiResponse::validasiGagal([
                'kode_kolam' => ['Kode kolam sudah digunakan pada lokasi ini'],
            ]);
        }

        $punyaSiklusAktif = $kolam->siklusBudidaya()->where('status', 'aktif')->exists();
        if ($punyaSiklusAktif && $data['status'] !== 'aktif') {
            return ApiResponse::gagal(
                'Status kolam tidak dapat diubah selama masih memiliki siklus budidaya aktif',
                409
            );
        }

        $kolam->update([
            'id_lokasi' => $lokasi->id_lokasi,
            'kode_kolam' => $data['kode_kolam'],
            'nama_kolam' => $data['nama_kolam'],
            'jenis_kolam' => $data['jenis_kolam'],
            'luas_m2' => $data['luas_m2'],
            'kapasitas_ikan' => $data['kapasitas_ikan'] ?? 0,
            'status' => $data['status'] ?? $kolam->status,
        ]);

        $kolam->refresh();
        $kolam->load('lokasiBudidaya');
        $kolam->kode_siklus_aktif = $kolam->siklusBudidaya()
            ->where('status', 'aktif')
            ->orderByDesc('id_siklus')
            ->value('kode_siklus');

        return ApiResponse::berhasil(
            'Kolam berhasil diperbarui',
            (new KolamResource($kolam))->resolve()
        );
    }

    public function destroy(int $id_kolam): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $kolam = $this->kepemilikanService->kolamMilikPengguna($id_kolam, $idPengguna);

        if (!$kolam) {
            return ApiResponse::gagal('Kolam tidak ditemukan', 404);
        }

        if ($kolam->siklusBudidaya()->exists()) {
            return ApiResponse::gagal(
                'Kolam tidak dapat dihapus karena sudah memiliki riwayat siklus budidaya',
                409
            );
        }

        $kolam->delete();

        return ApiResponse::berhasil('Kolam berhasil dihapus', null);
    }
}