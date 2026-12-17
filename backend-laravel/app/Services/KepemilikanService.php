<?php

namespace App\Services;

use App\Models\BiayaProduksi;
use App\Models\Kolam;
use App\Models\LokasiBudidaya;
use App\Models\Panen;
use App\Models\PemberianPakan;
use App\Models\SiklusBudidaya;
use Illuminate\Database\Eloquent\Builder;
use Illuminate\Http\Request;

/**
 * Helper terpusat untuk memverifikasi kepemilikan entitas dan menerapkan filter cakupan budidaya.
 */
class KepemilikanService
{
    public function lokasiMilikPengguna(int $idLokasi, int $idPengguna): ?LokasiBudidaya
    {
        return LokasiBudidaya::where('id_lokasi', $idLokasi)
            ->where('id_pengguna', $idPengguna)
            ->first();
    }

    public function kolamMilikPengguna(int $idKolam, int $idPengguna): ?Kolam
    {
        return Kolam::with('lokasiBudidaya')
            ->where('id_kolam', $idKolam)
            ->whereHas('lokasiBudidaya', function ($query) use ($idPengguna) {
                $query->where('id_pengguna', $idPengguna);
            })
            ->first();
    }

    public function siklusMilikPengguna(int $idSiklus, int $idPengguna): ?SiklusBudidaya
    {
        return SiklusBudidaya::with(['kolam.lokasiBudidaya'])
            ->where('id_siklus', $idSiklus)
            ->whereHas('kolam.lokasiBudidaya', function ($query) use ($idPengguna) {
                $query->where('id_pengguna', $idPengguna);
            })
            ->first();
    }

    public function biayaMilikPengguna(int $idBiaya, int $idPengguna): ?BiayaProduksi
    {
        return BiayaProduksi::with(['siklusBudidaya.kolam.lokasiBudidaya'])
            ->where('id_biaya', $idBiaya)
            ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', function ($query) use ($idPengguna) {
                $query->where('id_pengguna', $idPengguna);
            })
            ->first();
    }

    public function pakanMilikPengguna(int $idPakan, int $idPengguna): ?PemberianPakan
    {
        return PemberianPakan::with(['siklusBudidaya.kolam.lokasiBudidaya'])
            ->where('id_pemberian_pakan', $idPakan)
            ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', function ($query) use ($idPengguna) {
                $query->where('id_pengguna', $idPengguna);
            })
            ->first();
    }

    public function panenMilikPengguna(int $idPanen, int $idPengguna): ?Panen
    {
        return Panen::with(['siklusBudidaya.kolam.lokasiBudidaya'])
            ->where('id_panen', $idPanen)
            ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', function ($query) use ($idPengguna) {
                $query->where('id_pengguna', $idPengguna);
            })
            ->first();
    }

    /**
     * Menerapkan filter kepemilikan pengguna serta filter lokasi, kolam, siklus, dan rentang tanggal.
     */
    public function terapkanFilterCakupan(
        Builder $query,
        int $idPengguna,
        Request $request,
        ?string $kolomTanggal = null
    ): Builder {
        $query->whereHas('siklusBudidaya.kolam.lokasiBudidaya', function ($q) use ($idPengguna) {
            $q->where('id_pengguna', $idPengguna);
        });

        $idLokasi = $request->query('id_lokasi');
        if ($idLokasi !== null && $idLokasi !== '') {
            $query->whereHas('siklusBudidaya.kolam', function ($q) use ($idLokasi) {
                $q->where('id_lokasi', (int) $idLokasi);
            });
        }

        $idKolam = $request->query('id_kolam');
        if ($idKolam !== null && $idKolam !== '') {
            $query->whereHas('siklusBudidaya', function ($q) use ($idKolam) {
                $q->where('id_kolam', (int) $idKolam);
            });
        }

        $idSiklus = $request->query('id_siklus');
        if ($idSiklus !== null && $idSiklus !== '') {
            $query->where('id_siklus', (int) $idSiklus);
        }

        if ($kolomTanggal !== null) {
            $tanggalMulai = trim((string) $request->query('tanggal_mulai', ''));
            if ($tanggalMulai !== '') {
                $query->where($kolomTanggal, '>=', $tanggalMulai);
            }

            $tanggalSelesai = trim((string) $request->query('tanggal_selesai', ''));
            if ($tanggalSelesai !== '') {
                $query->where($kolomTanggal, '<=', $tanggalSelesai);
            }
        }

        return $query;
    }
}
