<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Http\Requests\Produksi\SimpanPakanRequest;
use App\Http\Resources\PemberianPakanResource;
use App\Models\PemberianPakan;
use App\Services\KepemilikanService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class PemberianPakanController extends Controller
{
    public function __construct(
        private readonly KepemilikanService $kepemilikanService
    ) {
    }

    public function index(Request $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();

        $query = PemberianPakan::query()->with(['siklusBudidaya.kolam.lokasiBudidaya']);
        $this->kepemilikanService->terapkanFilterCakupan($query, $idPengguna, $request, 'tanggal_pemberian');

        $cari = trim((string) $request->query('cari', ''));
        if ($cari !== '') {
            $query->where(function ($q) use ($cari) {
                $q->where('jenis_pakan', 'like', "%{$cari}%")
                    ->orWhere('keterangan', 'like', "%{$cari}%")
                    ->orWhereHas('siklusBudidaya', function ($sq) use ($cari) {
                        $sq->where('kode_siklus', 'like', "%{$cari}%")
                            ->orWhereHas('kolam', function ($kq) use ($cari) {
                                $kq->where('nama_kolam', 'like', "%{$cari}%");
                            });
                    });
            });
        }

        $daftar = $query
            ->orderByDesc('tanggal_pemberian')
            ->orderByDesc('waktu_pemberian')
            ->orderByDesc('id_pemberian_pakan')
            ->get();

        return ApiResponse::berhasil(
            'Riwayat pemberian pakan berhasil dimuat',
            PemberianPakanResource::collection($daftar)->resolve()
        );
    }

    public function store(SimpanPakanRequest $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $data = $request->validated();

        $siklus = $this->kepemilikanService->siklusMilikPengguna((int) $data['id_siklus'], $idPengguna);
        if (!$siklus) {
            return ApiResponse::validasiGagal([
                'id_siklus' => ['Siklus budidaya tidak ditemukan atau bukan milik Anda'],
            ]);
        }

        $pakan = PemberianPakan::create([
            'id_siklus' => $siklus->id_siklus,
            'tanggal_pemberian' => $data['tanggal_pemberian'],
            'waktu_pemberian' => $data['waktu_pemberian'],
            'jenis_pakan' => $data['jenis_pakan'],
            'jumlah_pakan_kg' => (float) $data['jumlah_pakan_kg'],
            'biaya_pakan' => (float) ($data['biaya_pakan'] ?? 0),
            'keterangan' => $data['keterangan'] ?? null,
            'uuid_perangkat' => $data['uuid_perangkat'] ?? null,
            'versi' => 1,
        ]);

        $pakan->load(['siklusBudidaya.kolam.lokasiBudidaya']);

        return ApiResponse::berhasil(
            'Pemberian pakan berhasil dicatat',
            (new PemberianPakanResource($pakan))->resolve(),
            201
        );
    }

    public function show(int $id_pemberian_pakan): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $pakan = $this->kepemilikanService->pakanMilikPengguna($id_pemberian_pakan, $idPengguna);

        if (!$pakan) {
            return ApiResponse::gagal('Catatan pemberian pakan tidak ditemukan', 404);
        }

        return ApiResponse::berhasil(
            'Detail pemberian pakan berhasil dimuat',
            (new PemberianPakanResource($pakan))->resolve()
        );
    }

    public function update(SimpanPakanRequest $request, int $id_pemberian_pakan): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $pakan = $this->kepemilikanService->pakanMilikPengguna($id_pemberian_pakan, $idPengguna);

        if (!$pakan) {
            return ApiResponse::gagal('Catatan pemberian pakan tidak ditemukan', 404);
        }

        $data = $request->validated();
        $siklus = $this->kepemilikanService->siklusMilikPengguna((int) $data['id_siklus'], $idPengguna);
        if (!$siklus) {
            return ApiResponse::validasiGagal([
                'id_siklus' => ['Siklus budidaya tidak ditemukan atau bukan milik Anda'],
            ]);
        }

        $pakan->update([
            'id_siklus' => $siklus->id_siklus,
            'tanggal_pemberian' => $data['tanggal_pemberian'],
            'waktu_pemberian' => $data['waktu_pemberian'],
            'jenis_pakan' => $data['jenis_pakan'],
            'jumlah_pakan_kg' => (float) $data['jumlah_pakan_kg'],
            'biaya_pakan' => (float) ($data['biaya_pakan'] ?? 0),
            'keterangan' => $data['keterangan'] ?? null,
            'uuid_perangkat' => $data['uuid_perangkat'] ?? $pakan->uuid_perangkat,
            'versi' => ((int) $pakan->versi) + 1,
        ]);

        $pakan->refresh();
        $pakan->load(['siklusBudidaya.kolam.lokasiBudidaya']);

        return ApiResponse::berhasil(
            'Catatan pemberian pakan berhasil diperbarui',
            (new PemberianPakanResource($pakan))->resolve()
        );
    }

    public function destroy(int $id_pemberian_pakan): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $pakan = $this->kepemilikanService->pakanMilikPengguna($id_pemberian_pakan, $idPengguna);

        if (!$pakan) {
            return ApiResponse::gagal('Catatan pemberian pakan tidak ditemukan', 404);
        }

        $pakan->delete();

        return ApiResponse::berhasil('Catatan pemberian pakan berhasil dihapus', null);
    }
}
