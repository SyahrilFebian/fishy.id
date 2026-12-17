<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Http\Requests\Budidaya\SimpanLokasiRequest;
use App\Http\Resources\LokasiBudidayaResource;
use App\Models\LokasiBudidaya;
use App\Services\KepemilikanService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class LokasiBudidayaController extends Controller
{
    public function __construct(
        private readonly KepemilikanService $kepemilikanService
    ) {
    }

    public function index(Request $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $cari = trim((string) $request->query('cari', ''));

        $query = LokasiBudidaya::query()
            ->where('id_pengguna', $idPengguna)
            ->withCount(['kolam as jumlah_kolam'])
            ->selectSub(function ($sub) {
                $sub->from('siklus_budidaya')
                    ->join('kolam', 'kolam.id_kolam', '=', 'siklus_budidaya.id_kolam')
                    ->whereColumn('kolam.id_lokasi', 'lokasi_budidaya.id_lokasi')
                    ->where('siklus_budidaya.status', 'aktif')
                    ->selectRaw('COUNT(*)');
            }, 'jumlah_siklus_aktif');

        if ($cari !== '') {
            $query->where(function ($q) use ($cari) {
                $q->where('nama_lokasi', 'like', "%{$cari}%")
                    ->orWhere('alamat', 'like', "%{$cari}%");
            });
        }

        $daftar = $query->orderBy('id_lokasi', 'asc')->get();

        return ApiResponse::berhasil(
            'Daftar lokasi budidaya berhasil dimuat',
            LokasiBudidayaResource::collection($daftar)->resolve()
        );
    }

    public function store(SimpanLokasiRequest $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $data = $request->validated();

        $lokasi = LokasiBudidaya::create([
            'id_pengguna' => $idPengguna,
            'nama_lokasi' => $data['nama_lokasi'],
            'alamat' => $data['alamat'] ?? null,
            'keterangan' => $data['keterangan'] ?? null,
        ]);

        $lokasi->jumlah_kolam = 0;
        $lokasi->jumlah_siklus_aktif = 0;

        return ApiResponse::berhasil(
            'Lokasi budidaya berhasil ditambahkan',
            (new LokasiBudidayaResource($lokasi))->resolve(),
            201
        );
    }

    public function show(int $id_lokasi): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $lokasi = $this->kepemilikanService->lokasiMilikPengguna($id_lokasi, $idPengguna);

        if (!$lokasi) {
            return ApiResponse::gagal('Lokasi budidaya tidak ditemukan', 404);
        }

        $lokasi->loadCount(['kolam as jumlah_kolam']);
        $lokasi->jumlah_siklus_aktif = $lokasi->kolam()
            ->join('siklus_budidaya', 'siklus_budidaya.id_kolam', '=', 'kolam.id_kolam')
            ->where('siklus_budidaya.status', 'aktif')
            ->count();

        return ApiResponse::berhasil(
            'Detail lokasi budidaya berhasil dimuat',
            (new LokasiBudidayaResource($lokasi))->resolve()
        );
    }

    public function update(SimpanLokasiRequest $request, int $id_lokasi): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $lokasi = $this->kepemilikanService->lokasiMilikPengguna($id_lokasi, $idPengguna);

        if (!$lokasi) {
            return ApiResponse::gagal('Lokasi budidaya tidak ditemukan', 404);
        }

        $data = $request->validated();
        $lokasi->update([
            'nama_lokasi' => $data['nama_lokasi'],
            'alamat' => $data['alamat'] ?? null,
            'keterangan' => $data['keterangan'] ?? null,
        ]);
        $lokasi->refresh();
        $lokasi->loadCount(['kolam as jumlah_kolam']);
        $lokasi->jumlah_siklus_aktif = $lokasi->kolam()
            ->join('siklus_budidaya', 'siklus_budidaya.id_kolam', '=', 'kolam.id_kolam')
            ->where('siklus_budidaya.status', 'aktif')
            ->count();

        return ApiResponse::berhasil(
            'Lokasi budidaya berhasil diperbarui',
            (new LokasiBudidayaResource($lokasi))->resolve()
        );
    }

    public function destroy(int $id_lokasi): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $lokasi = $this->kepemilikanService->lokasiMilikPengguna($id_lokasi, $idPengguna);

        if (!$lokasi) {
            return ApiResponse::gagal('Lokasi budidaya tidak ditemukan', 404);
        }

        if ($lokasi->kolam()->exists()) {
            return ApiResponse::gagal(
                'Lokasi budidaya tidak dapat dihapus karena masih memiliki kolam',
                409
            );
        }

        $lokasi->delete();

        return ApiResponse::berhasil('Lokasi budidaya berhasil dihapus', null);
    }
}
