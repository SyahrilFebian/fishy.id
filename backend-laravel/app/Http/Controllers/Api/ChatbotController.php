<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Http\Requests\Chatbot\KirimPesanChatbotRequest;
use App\Models\Pengguna;
use App\Services\ChatbotService;
use App\Services\LanggananService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;

class ChatbotController extends Controller
{
    public function __construct(
        private readonly ChatbotService $chatbotService,
        private readonly LanggananService $langgananService
    ) {
    }

    public function pesan(): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();

        return ApiResponse::berhasil('Riwayat percakapan chatbot dimuat', [
            'daftar_pesan' => $this->chatbotService->daftarPesanTerbaru($idPengguna),
            'draf_aktif' => $this->chatbotService->drafAktif($idPengguna),
        ]);
    }

    public function kirimPesan(KirimPesanChatbotRequest $request): JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $ringkasan = $this->langgananService->ringkasan($pengguna);

        if (!$ringkasan['hak_akses']['boleh_gunakan_chatbot']) {
            return ApiResponse::gagal(
                'Fitur Chatbot pencatatan otomatis memerlukan Paket Premium (masa uji coba 60 hari telah berakhir).',
                403,
                [
                    'langganan' => ['Fitur Chatbot memerlukan Paket Premium'],
                    'kode' => ['PAKET_PREMIUM_DIPERLUKAN'],
                ]
            );
        }

        $data = $request->validated();
        $hasil = $this->chatbotService->prosesPesan(
            (int) $pengguna->id_pengguna,
            $data['pesan'],
            isset($data['id_draf']) ? (int) $data['id_draf'] : null
        );

        return ApiResponse::berhasil('Pesan chatbot diproses', [
            'pesan_bot' => $hasil['pesan_bot'],
            'draf' => $hasil['draf'],
            'data_tersimpan' => $hasil['data_tersimpan'],
            'daftar_pesan' => $hasil['daftar_pesan'],
        ]);
    }

    public function konfirmasi(int $id_draf): JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $ringkasan = $this->langgananService->ringkasan($pengguna);

        if (!$ringkasan['hak_akses']['boleh_gunakan_chatbot']) {
            return ApiResponse::gagal(
                'Fitur Chatbot pencatatan otomatis memerlukan Paket Premium.',
                403,
                [
                    'langganan' => ['Fitur Chatbot memerlukan Paket Premium'],
                    'kode' => ['PAKET_PREMIUM_DIPERLUKAN'],
                ]
            );
        }

        $hasil = $this->chatbotService->konfirmasiDraf((int) $pengguna->id_pengguna, $id_draf);
        if (!$hasil['berhasil']) {
            return ApiResponse::gagal(
                $hasil['pesan'],
                $hasil['status_http'],
                $hasil['kesalahan'] ?? null
            );
        }

        return ApiResponse::berhasil($hasil['pesan_bot'], [
            'pesan_bot' => $hasil['pesan_bot'],
            'draf' => $hasil['draf'],
            'data_tersimpan' => $hasil['data_tersimpan'],
            'daftar_pesan' => $hasil['daftar_pesan'],
        ]);
    }

    public function batal(int $id_draf): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $hasil = $this->chatbotService->batalkanDraf($idPengguna, $id_draf);

        if (!$hasil['berhasil']) {
            return ApiResponse::gagal($hasil['pesan'], $hasil['status_http']);
        }

        return ApiResponse::berhasil('Draf pencatatan dibatalkan', [
            'pesan_bot' => $hasil['pesan_bot'],
            'draf' => $hasil['draf'],
            'daftar_pesan' => $hasil['daftar_pesan'],
        ]);
    }

    public function hapusPesan(int $id_pesan): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $hasil = $this->chatbotService->hapusPesan($idPengguna, $id_pesan);

        if (!$hasil['berhasil']) {
            return ApiResponse::gagal($hasil['pesan'], $hasil['status_http']);
        }

        return ApiResponse::berhasil('Pesan chatbot berhasil dihapus', [
            'daftar_pesan' => $hasil['daftar_pesan'],
        ]);
    }
}
