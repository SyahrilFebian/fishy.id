<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Http\Requests\Produksi\SimpanPanenRequest;
use App\Http\Resources\PanenResource;
use App\Models\Panen;
use App\Services\KepemilikanService;
use App\Services\PanenService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class PanenController extends Controller
{
    public function __construct(
        private readonly KepemilikanService $kepemilikanService,
        private readonly PanenService $panenService
    ) {
    }

    public function index(Request $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();

        $query = Panen::query()->with(['siklusBudidaya.kolam.lokasiBudidaya']);
        $this->kepemilikanService->terapkanFilterCakupan($query, $idPengguna, $request, 'tanggal_panen');

        $daftar = $query->orderByDesc('tanggal_panen')->orderByDesc('id_panen')->get();

        return ApiResponse::berhasil(
            'Riwayat hasil panen berhasil dimuat',
            PanenResource::collection($daftar)->resolve()
        );
    }

    public function store(SimpanPanenRequest $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $hasil = $this->panenService->catatPanen($idPengguna, $request->validated());

        if (!$hasil['berhasil']) {
            return ApiResponse::gagal(
                $hasil['pesan'],
                $hasil['status_http'],
                $hasil['kesalahan'] ?? null
            );
        }

        return ApiResponse::berhasil(
            $hasil['pesan'],
            (new PanenResource($hasil['panen']))->resolve(),
            $hasil['status_http']
        );
    }

    public function show(int $id_panen): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $panen = $this->kepemilikanService->panenMilikPengguna($id_panen, $idPengguna);

        if (!$panen) {
            return ApiResponse::gagal('Data panen tidak ditemukan', 404);
        }

        return ApiResponse::berhasil(
            'Detail hasil panen berhasil dimuat',
            (new PanenResource($panen))->resolve()
        );
    }

    public function update(SimpanPanenRequest $request, int $id_panen): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $hasil = $this->panenService->perbaruiPanen($idPengguna, $id_panen, $request->validated());

        if (!$hasil['berhasil']) {
            return ApiResponse::gagal(
                $hasil['pesan'],
                $hasil['status_http'],
                $hasil['kesalahan'] ?? null
            );
        }

        return ApiResponse::berhasil(
            $hasil['pesan'],
            (new PanenResource($hasil['panen']))->resolve()
        );
    }

    public function destroy(int $id_panen): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $hasil = $this->panenService->hapusPanen($idPengguna, $id_panen);

        if (!$hasil['berhasil']) {
            return ApiResponse::gagal($hasil['pesan'], $hasil['status_http']);
        }

        return ApiResponse::berhasil($hasil['pesan'], null);
    }
}
