<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Http\Requests\Langganan\TingkatkanLanggananRequest;
use App\Models\Pengguna;
use App\Services\LanggananService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;

class LanggananController extends Controller
{
    public function __construct(
        private readonly LanggananService $langgananService
    ) {
    }

    public function index(): JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();

        return ApiResponse::berhasil('Informasi paket langganan berhasil dimuat', [
            'langganan' => $this->langgananService->ringkasan($pengguna),
            'daftar_paket' => $this->langgananService->daftarPaket(),
            'riwayat_transaksi' => $this->langgananService->riwayatTransaksi($pengguna),
            'catatan' => 'Aktivasi Paket Premium saat ini bersifat simulasi tanpa payment gateway daring.',
        ]);
    }

    public function tingkatkan(TingkatkanLanggananRequest $request): JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $data = $request->validated();

        $hasil = $this->langgananService->tingkatkan($pengguna, $data['kode_paket']);

        return ApiResponse::berhasil(
            "Berhasil meningkatkan paket ke {$hasil['nama_paket']} (simulasi aktivasi)",
            $hasil['langganan']
        );
    }

    public function turunkan(): JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $ringkasan = $this->langgananService->turunkan($pengguna);

        return ApiResponse::berhasil('Paket langganan diubah ke Paket Gratis', $ringkasan);
    }
}
