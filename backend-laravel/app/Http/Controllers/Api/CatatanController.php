<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Http\Requests\Budidaya\SimpanCatatanRequest;
use App\Http\Resources\CatatanResource;
use App\Models\Catatan;
use App\Services\KepemilikanService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class CatatanController extends Controller
{
    public function __construct(
        private readonly KepemilikanService $kepemilikanService
    ) {
    }

    public function index(Request $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();

        $query = Catatan::query()
            ->with('kolam')
            ->where('id_pengguna', $idPengguna);

        if ($request->filled('kategori')) {
            $query->where('kategori', strtolower((string) $request->query('kategori')));
        }

        if ($request->filled('id_kolam')) {
            $query->where('id_kolam', (int) $request->query('id_kolam'));
        }

        if ($request->filled('cari')) {
            $cari = trim((string) $request->query('cari'));
            $query->where(function ($q) use ($cari) {
                $q->where('judul', 'like', "%{$cari}%")
                    ->orWhere('isi', 'like', "%{$cari}%");
            });
        }

        $daftar = $query->orderByDesc('diperbarui_pada')
            ->orderByDesc('id_catatan')
            ->get();

        return ApiResponse::berhasil(
            'Daftar catatan berhasil dimuat',
            CatatanResource::collection($daftar)->resolve()
        );
    }

    public function store(SimpanCatatanRequest $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $data = $request->validated();

        if (!empty($data['id_kolam'])) {
            $kolam = $this->kepemilikanService->kolamMilikPengguna((int) $data['id_kolam'], $idPengguna);
            if (!$kolam) {
                return ApiResponse::validasiGagal([
                    'id_kolam' => ['Kolam tidak ditemukan atau bukan milik Anda'],
                ]);
            }
        }

        if (!empty($data['uuid_perangkat'])) {
            $duplikat = Catatan::where('id_pengguna', $idPengguna)
                ->where('uuid_perangkat', $data['uuid_perangkat'])
                ->with('kolam')
                ->first();
            if ($duplikat) {
                return ApiResponse::berhasil(
                    'Catatan sudah tercatat sebelumnya',
                    (new CatatanResource($duplikat))->resolve()
                );
            }
        }

        $catatan = Catatan::create([
            'id_pengguna' => $idPengguna,
            'id_kolam' => $data['id_kolam'] ?? null,
            'judul' => $data['judul'],
            'isi' => $data['isi'],
            'kategori' => $data['kategori'] ?? 'umum',
            'uuid_perangkat' => $data['uuid_perangkat'] ?? null,
            'versi' => 1,
        ]);

        $catatan->load('kolam');

        return ApiResponse::berhasil(
            'Catatan berhasil disimpan',
            (new CatatanResource($catatan))->resolve(),
            201
        );
    }

    public function show(int $id_catatan): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $catatan = Catatan::with('kolam')
            ->where('id_catatan', $id_catatan)
            ->where('id_pengguna', $idPengguna)
            ->first();

        if (!$catatan) {
            return ApiResponse::gagal('Catatan tidak ditemukan', 404);
        }

        return ApiResponse::berhasil(
            'Detail catatan berhasil dimuat',
            (new CatatanResource($catatan))->resolve()
        );
    }

    public function update(SimpanCatatanRequest $request, int $id_catatan): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $catatan = Catatan::where('id_catatan', $id_catatan)
            ->where('id_pengguna', $idPengguna)
            ->first();

        if (!$catatan) {
            return ApiResponse::gagal('Catatan tidak ditemukan', 404);
        }

        $data = $request->validated();
        if (!empty($data['id_kolam'])) {
            $kolam = $this->kepemilikanService->kolamMilikPengguna((int) $data['id_kolam'], $idPengguna);
            if (!$kolam) {
                return ApiResponse::validasiGagal([
                    'id_kolam' => ['Kolam tidak ditemukan atau bukan milik Anda'],
                ]);
            }
        }

        $catatan->update([
            'id_kolam' => $data['id_kolam'] ?? null,
            'judul' => $data['judul'],
            'isi' => $data['isi'],
            'kategori' => $data['kategori'] ?? $catatan->kategori,
            'versi' => ((int) ($catatan->versi ?? 1)) + 1,
        ]);

        $catatan->load('kolam');

        return ApiResponse::berhasil(
            'Catatan berhasil diperbarui',
            (new CatatanResource($catatan))->resolve()
        );
    }

    public function destroy(int $id_catatan): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $catatan = Catatan::where('id_catatan', $id_catatan)
            ->where('id_pengguna', $idPengguna)
            ->first();

        if (!$catatan) {
            return ApiResponse::gagal('Catatan tidak ditemukan', 404);
        }

        $catatan->delete();

        return ApiResponse::berhasil('Catatan berhasil dihapus', null);
    }
}
