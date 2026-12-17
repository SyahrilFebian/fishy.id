<?php

namespace App\Services;

use App\Models\Kolam;
use App\Models\Panen;
use App\Models\SiklusBudidaya;
use Illuminate\Support\Facades\DB;

/**
 * Menangani proses bisnis panen total secara atomik beserta pembaruan status siklus dan kolam.
 */
class PanenService
{
    /**
     * Mencatat panen total pada siklus aktif dan otomatis menutup siklus serta mengosongkan kolam.
     *
     * @return array{berhasil: bool, status_http: int, pesan: string, kesalahan?: array, panen?: Panen}
     */
    public function catatPanen(int $idPengguna, array $data): array
    {
        return DB::transaction(function () use ($idPengguna, $data) {
            $siklus = SiklusBudidaya::where('id_siklus', (int) $data['id_siklus'])
                ->whereHas('kolam.lokasiBudidaya', function ($q) use ($idPengguna) {
                    $q->where('id_pengguna', $idPengguna);
                })
                ->lockForUpdate()
                ->first();

            if (!$siklus) {
                return [
                    'berhasil' => false,
                    'status_http' => 422,
                    'pesan' => 'Validasi data gagal',
                    'kesalahan' => ['id_siklus' => ['Siklus budidaya tidak ditemukan atau bukan milik Anda']],
                ];
            }

            $kolam = Kolam::where('id_kolam', $siklus->id_kolam)
                ->lockForUpdate()
                ->first();

            $sudahAdaPanen = Panen::where('id_siklus', $siklus->id_siklus)
                ->lockForUpdate()
                ->exists();

            if ($sudahAdaPanen || $siklus->status === 'dipanen') {
                return [
                    'berhasil' => false,
                    'status_http' => 409,
                    'pesan' => 'Siklus budidaya ini sudah dipanen sebelumnya. Pencatatan panen ganda tidak diperbolehkan.',
                ];
            }

            if ($siklus->status !== 'aktif') {
                return [
                    'berhasil' => false,
                    'status_http' => 409,
                    'pesan' => 'Panen hanya boleh dicatat pada siklus budidaya yang berstatus aktif.',
                ];
            }

            $tanggalMulai = $siklus->tanggal_mulai?->format('Y-m-d');
            if ($tanggalMulai && $data['tanggal_panen'] < $tanggalMulai) {
                return [
                    'berhasil' => false,
                    'status_http' => 422,
                    'pesan' => 'Validasi data gagal',
                    'kesalahan' => ['tanggal_panen' => ['Tanggal panen tidak boleh lebih awal dari tanggal mulai siklus']],
                ];
            }

            $totalBerat = (float) $data['total_berat_kg'];
            $hargaPerKg = (float) $data['harga_per_kg'];
            $totalPendapatan = round($totalBerat * $hargaPerKg, 2);

            $panen = Panen::create([
                'id_siklus' => $siklus->id_siklus,
                'tanggal_panen' => $data['tanggal_panen'],
                'jumlah_ikan' => (int) $data['jumlah_ikan'],
                'total_berat_kg' => $totalBerat,
                'harga_per_kg' => $hargaPerKg,
                'total_pendapatan' => $totalPendapatan,
                'nama_pembeli' => $data['nama_pembeli'] ?? null,
                'keterangan' => $data['keterangan'] ?? null,
                'uuid_perangkat' => $data['uuid_perangkat'] ?? null,
            ]);

            $siklus->update([
                'status' => 'dipanen',
                'tanggal_selesai' => $data['tanggal_panen'],
            ]);

            if ($kolam) {
                $kolam->update([
                    'status' => 'kosong',
                ]);
            }

            $panen->load(['siklusBudidaya.kolam.lokasiBudidaya']);

            return [
                'berhasil' => true,
                'status_http' => 201,
                'pesan' => 'Hasil panen berhasil dicatat. Status siklus berubah menjadi dipanen dan kolam kembali kosong.',
                'panen' => $panen,
            ];
        });
    }

    /**
     * Memperbarui data panen dan menyelaraskan tanggal selesai siklus jika tanggal panen berubah.
     *
     * @return array{berhasil: bool, status_http: int, pesan: string, kesalahan?: array, panen?: Panen}
     */
    public function perbaruiPanen(int $idPengguna, int $idPanen, array $data): array
    {
        return DB::transaction(function () use ($idPengguna, $idPanen, $data) {
            $panen = Panen::where('id_panen', $idPanen)
                ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', function ($q) use ($idPengguna) {
                    $q->where('id_pengguna', $idPengguna);
                })
                ->lockForUpdate()
                ->first();

            if (!$panen) {
                return [
                    'berhasil' => false,
                    'status_http' => 404,
                    'pesan' => 'Data panen tidak ditemukan',
                ];
            }

            if (isset($data['id_siklus']) && (int) $data['id_siklus'] !== (int) $panen->id_siklus) {
                return [
                    'berhasil' => false,
                    'status_http' => 422,
                    'pesan' => 'Validasi data gagal',
                    'kesalahan' => ['id_siklus' => ['Data panen tidak dapat dipindahkan ke siklus lain']],
                ];
            }

            $siklus = SiklusBudidaya::where('id_siklus', $panen->id_siklus)
                ->lockForUpdate()
                ->first();

            $tanggalMulai = $siklus?->tanggal_mulai?->format('Y-m-d');
            if ($tanggalMulai && $data['tanggal_panen'] < $tanggalMulai) {
                return [
                    'berhasil' => false,
                    'status_http' => 422,
                    'pesan' => 'Validasi data gagal',
                    'kesalahan' => ['tanggal_panen' => ['Tanggal panen tidak boleh lebih awal dari tanggal mulai siklus']],
                ];
            }

            $totalBerat = (float) $data['total_berat_kg'];
            $hargaPerKg = (float) $data['harga_per_kg'];
            $totalPendapatan = round($totalBerat * $hargaPerKg, 2);

            $panen->update([
                'tanggal_panen' => $data['tanggal_panen'],
                'jumlah_ikan' => (int) $data['jumlah_ikan'],
                'total_berat_kg' => $totalBerat,
                'harga_per_kg' => $hargaPerKg,
                'total_pendapatan' => $totalPendapatan,
                'nama_pembeli' => array_key_exists('nama_pembeli', $data) ? $data['nama_pembeli'] : $panen->nama_pembeli,
                'keterangan' => $data['keterangan'] ?? null,
                'uuid_perangkat' => $data['uuid_perangkat'] ?? $panen->uuid_perangkat,
            ]);

            if ($siklus) {
                $siklus->update([
                    'tanggal_selesai' => $data['tanggal_panen'],
                ]);
            }

            $panen->refresh();
            $panen->load(['siklusBudidaya.kolam.lokasiBudidaya']);

            return [
                'berhasil' => true,
                'status_http' => 200,
                'pesan' => 'Data panen berhasil diperbarui',
                'panen' => $panen,
            ];
        });
    }

    /**
     * Menghapus data panen apabila aman terhadap riwayat siklus kolam dan memulihkan status siklus serta kolam menjadi aktif.
     *
     * @return array{berhasil: bool, status_http: int, pesan: string}
     */
    public function hapusPanen(int $idPengguna, int $idPanen): array
    {
        return DB::transaction(function () use ($idPengguna, $idPanen) {
            $panen = Panen::where('id_panen', $idPanen)
                ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', function ($q) use ($idPengguna) {
                    $q->where('id_pengguna', $idPengguna);
                })
                ->lockForUpdate()
                ->first();

            if (!$panen) {
                return [
                    'berhasil' => false,
                    'status_http' => 404,
                    'pesan' => 'Data panen tidak ditemukan',
                ];
            }

            $siklus = SiklusBudidaya::where('id_siklus', $panen->id_siklus)
                ->lockForUpdate()
                ->first();

            $kolam = $siklus
                ? Kolam::where('id_kolam', $siklus->id_kolam)->lockForUpdate()->first()
                : null;

            if ($siklus && $kolam) {
                $adaSiklusBerjalan = SiklusBudidaya::where('id_kolam', $kolam->id_kolam)
                    ->where('id_siklus', '!=', $siklus->id_siklus)
                    ->whereIn('status', ['persiapan', 'aktif'])
                    ->exists();

                if ($adaSiklusBerjalan) {
                    return [
                        'berhasil' => false,
                        'status_http' => 409,
                        'pesan' => 'Data panen tidak dapat dihapus karena sudah ada siklus budidaya baru yang sedang berjalan pada kolam ini.',
                    ];
                }

                $adaSiklusLebihBaru = SiklusBudidaya::where('id_kolam', $kolam->id_kolam)
                    ->where('id_siklus', '>', $siklus->id_siklus)
                    ->exists();

                if ($adaSiklusLebihBaru) {
                    return [
                        'berhasil' => false,
                        'status_http' => 409,
                        'pesan' => 'Data panen tidak dapat dihapus karena kolam sudah memiliki riwayat siklus yang lebih baru.',
                    ];
                }

                if ($kolam->status === 'perawatan') {
                    return [
                        'berhasil' => false,
                        'status_http' => 409,
                        'pesan' => 'Data panen tidak dapat dihapus saat kolam sedang dalam status perawatan.',
                    ];
                }
            }

            $panen->delete();

            if ($siklus) {
                $siklus->update([
                    'status' => 'aktif',
                    'tanggal_selesai' => null,
                ]);
            }

            if ($kolam) {
                $kolam->update([
                    'status' => 'aktif',
                ]);
            }

            return [
                'berhasil' => true,
                'status_http' => 200,
                'pesan' => 'Data panen berhasil dihapus. Status siklus dan kolam dipulihkan menjadi aktif.',
            ];
        });
    }
}
