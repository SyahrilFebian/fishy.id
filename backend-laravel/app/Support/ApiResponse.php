<?php

namespace App\Support;

use Illuminate\Http\JsonResponse;

/**
 * Helper standar format response JSON berbahasa Indonesia untuk API Fishy.id.
 */
class ApiResponse
{
    public static function berhasil(string $pesan, mixed $data = null, int $status = 200): JsonResponse
    {
        return response()->json([
            'berhasil' => true,
            'pesan' => $pesan,
            'data' => $data,
        ], $status);
    }

    public static function gagal(string $pesan, int $status = 400, mixed $kesalahan = null): JsonResponse
    {
        $payload = [
            'berhasil' => false,
            'pesan' => $pesan,
        ];

        if ($kesalahan !== null) {
            $payload['kesalahan'] = $kesalahan;
        }

        return response()->json($payload, $status);
    }

    public static function validasiGagal(array $kesalahan, string $pesan = 'Validasi data gagal'): JsonResponse
    {
        return self::gagal($pesan, 422, $kesalahan);
    }
}
