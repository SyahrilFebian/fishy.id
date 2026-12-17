<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Http\Requests\Produksi\SimpanBiayaRequest;
use App\Http\Resources\BiayaProduksiResource;
use App\Models\BiayaProduksi;
use App\Services\KepemilikanService;
use App\Support\ApiResponse;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class BiayaProduksiController extends Controller
{
    public function __construct(
        private readonly KepemilikanService $kepemilikanService
    ) {
    }

    public function index(Request $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();

        $query = BiayaProduksi::query()->with(['siklusBudidaya.kolam.lokasiBudidaya']);
        $this->kepemilikanService->terapkanFilterCakupan($query, $idPengguna, $request, 'tanggal_biaya');

        $kategori = trim((string) $request->query('kategori_biaya', ''));
        if ($kategori !== '') {
            $query->where('kategori_biaya', strtolower($kategori));
        }

        $cari = trim((string) $request->query('cari', ''));
        if ($cari !== '') {
            $query->where(function ($q) use ($cari) {
                $q->where('nama_item', 'like', "%{$cari}%")
                    ->orWhere('keterangan', 'like', "%{$cari}%")
                    ->orWhereHas('siklusBudidaya', function ($sq) use ($cari) {
                        $sq->where('kode_siklus', 'like', "%{$cari}%")
                            ->orWhereHas('kolam', function ($kq) use ($cari) {
                                $kq->where('nama_kolam', 'like', "%{$cari}%");
                            });
                    });
            });
        }

        $daftar = $query->orderByDesc('tanggal_biaya')->orderByDesc('id_biaya')->get();

        return ApiResponse::berhasil(
            'Daftar biaya produksi berhasil dimuat',
            BiayaProduksiResource::collection($daftar)->resolve()
        );
    }

    public function store(SimpanBiayaRequest $request): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $data = $request->validated();

        $siklus = $this->kepemilikanService->siklusMilikPengguna((int) $data['id_siklus'], $idPengguna);
        if (!$siklus) {
            return ApiResponse::validasiGagal([
                'id_siklus' => ['Siklus budidaya tidak ditemukan atau bukan milik Anda'],
            ]);
        }

        $jumlah = (float) $data['jumlah'];
        $hargaSatuan = (float) $data['harga_satuan'];
        $totalBiaya = round($jumlah * $hargaSatuan, 2);

        $biaya = BiayaProduksi::create([
            'id_siklus' => $siklus->id_siklus,
            'tanggal_biaya' => $data['tanggal_biaya'],
            'kategori_biaya' => $data['kategori_biaya'],
            'nama_item' => $data['nama_item'],
            'jumlah' => $jumlah,
            'satuan' => $data['satuan'],
            'harga_satuan' => $hargaSatuan,
            'total_biaya' => $totalBiaya,
            'keterangan' => $data['keterangan'] ?? null,
            'uuid_perangkat' => $data['uuid_perangkat'] ?? null,
            'versi' => 1,
        ]);

        $biaya->load(['siklusBudidaya.kolam.lokasiBudidaya']);

        return ApiResponse::berhasil(
            'Biaya produksi berhasil dicatat',
            (new BiayaProduksiResource($biaya))->resolve(),
            201
        );
    }

    public function show(int $id_biaya): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $biaya = $this->kepemilikanService->biayaMilikPengguna($id_biaya, $idPengguna);

        if (!$biaya) {
            return ApiResponse::gagal('Data biaya produksi tidak ditemukan', 404);
        }

        return ApiResponse::berhasil(
            'Detail biaya produksi berhasil dimuat',
            (new BiayaProduksiResource($biaya))->resolve()
        );
    }

    public function update(SimpanBiayaRequest $request, int $id_biaya): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $biaya = $this->kepemilikanService->biayaMilikPengguna($id_biaya, $idPengguna);

        if (!$biaya) {
            return ApiResponse::gagal('Data biaya produksi tidak ditemukan', 404);
        }

        $data = $request->validated();
        $siklus = $this->kepemilikanService->siklusMilikPengguna((int) $data['id_siklus'], $idPengguna);
        if (!$siklus) {
            return ApiResponse::validasiGagal([
                'id_siklus' => ['Siklus budidaya tidak ditemukan atau bukan milik Anda'],
            ]);
        }

        $jumlah = (float) $data['jumlah'];
        $hargaSatuan = (float) $data['harga_satuan'];
        $totalBiaya = round($jumlah * $hargaSatuan, 2);

        $biaya->update([
            'id_siklus' => $siklus->id_siklus,
            'tanggal_biaya' => $data['tanggal_biaya'],
            'kategori_biaya' => $data['kategori_biaya'],
            'nama_item' => $data['nama_item'],
            'jumlah' => $jumlah,
            'satuan' => $data['satuan'],
            'harga_satuan' => $hargaSatuan,
            'total_biaya' => $totalBiaya,
            'keterangan' => $data['keterangan'] ?? null,
            'uuid_perangkat' => $data['uuid_perangkat'] ?? $biaya->uuid_perangkat,
            'versi' => ((int) $biaya->versi) + 1,
        ]);

        $biaya->refresh();
        $biaya->load(['siklusBudidaya.kolam.lokasiBudidaya']);

        return ApiResponse::berhasil(
            'Biaya produksi berhasil diperbarui',
            (new BiayaProduksiResource($biaya))->resolve()
        );
    }

    public function destroy(int $id_biaya): JsonResponse
    {
        $idPengguna = (int) auth('api')->id();
        $biaya = $this->kepemilikanService->biayaMilikPengguna($id_biaya, $idPengguna);

        if (!$biaya) {
            return ApiResponse::gagal('Data biaya produksi tidak ditemukan', 404);
        }

        $biaya->delete();

        return ApiResponse::berhasil('Biaya produksi berhasil dihapus', null);
    }
}
