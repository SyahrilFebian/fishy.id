<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Http\Requests\Sinkronisasi\KirimSinkronisasiRequest;
use App\Services\SinkronisasiService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;

class SinkronisasiController extends Controller
{
    public function __construct(
        private readonly SinkronisasiService $sinkronisasiService
    ) {
    }

    public function tarik(): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $snapshot = $this->sinkronisasiService->tarikSnapshot($idPengguna);

        return ApiResponse::berhasil('Snapshot data offline berhasil dimuat', $snapshot);
    }

    public function kirim(KirimSinkronisasiRequest $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $data = $request->validated();
        $hasil = $this->sinkronisasiService->prosesKirim($idPengguna, $data['operasi']);

        return ApiResponse::berhasil('Sinkronisasi offline selesai diproses', [
            'hasil' => $hasil,
        ]);
    }
}
