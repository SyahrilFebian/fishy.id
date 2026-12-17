<?php

namespace Database\Seeders;

use App\Models\BiayaProduksi;
use App\Models\Kolam;
use App\Models\Langganan;
use App\Models\LokasiBudidaya;
use App\Models\Panen;
use App\Models\PemberianPakan;
use App\Models\Pengguna;
use App\Models\SiklusBudidaya;
use Carbon\Carbon;
use Illuminate\Database\Seeder;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Hash;

class DatabaseSeeder extends Seeder
{
    /**
     * Seeder khusus pengembangan untuk data contoh Fishy.id (tanpa impor SQLite lama).
     */
    public function run(): void
    {
        DB::transaction(function () {
            $pengguna = Pengguna::firstOrCreate(
                ['email' => 'demo@fishyid.test'],
                [
                    'nama' => 'Pembudidaya Demo Fishy.id',
                    'kata_sandi_hash' => Hash::make('Fishy12345!'),
                    'nomor_telepon' => '081234567890',
                    'peran' => 'pembudidaya',
                ]
            );

            $mulaiUjiCoba = Carbon::now();
            Langganan::firstOrCreate(
                ['id_pengguna' => $pengguna->id_pengguna],
                [
                    'paket' => 'gratis',
                    'status' => 'aktif',
                    'uji_coba_dimulai_pada' => $mulaiUjiCoba,
                    'uji_coba_berakhir_pada' => $mulaiUjiCoba->copy()->addDays(60),
                ]
            );

            $lokasi = LokasiBudidaya::firstOrCreate(
                [
                    'id_pengguna' => $pengguna->id_pengguna,
                    'nama_lokasi' => 'Tambak Demo Sleman',
                ],
                [
                    'alamat' => 'Jl. Kaliurang KM 12, Sleman, Yogyakarta',
                    'keterangan' => 'Lokasi contoh hasil seeder pengembangan',
                ]
            );

            $kolamAktif = Kolam::firstOrCreate(
                [
                    'id_lokasi' => $lokasi->id_lokasi,
                    'kode_kolam' => 'K-A1',
                ],
                [
                    'nama_kolam' => 'Kolam Bioflok A1',
                    'jenis_kolam' => 'bioflok',
                    'luas_m2' => 50.00,
                    'kapasitas_ikan' => 3000,
                    'status' => 'aktif',
                ]
            );

            Kolam::firstOrCreate(
                [
                    'id_lokasi' => $lokasi->id_lokasi,
                    'kode_kolam' => 'K-A2',
                ],
                [
                    'nama_kolam' => 'Kolam Terpal A2',
                    'jenis_kolam' => 'terpal',
                    'luas_m2' => 40.00,
                    'kapasitas_ikan' => 2000,
                    'status' => 'kosong',
                ]
            );

            // Riwayat siklus terdahulu yang sudah dipanen total
            $siklusDipanen = SiklusBudidaya::firstOrCreate(
                [
                    'id_kolam' => $kolamAktif->id_kolam,
                    'kode_siklus' => 'SIK-DEMO-01',
                ],
                [
                    'nama_siklus' => 'Siklus Nila Periode 1',
                    'tanggal_mulai' => Carbon::now()->subMonths(5)->format('Y-m-d'),
                    'tanggal_selesai' => Carbon::now()->subMonths(1)->format('Y-m-d'),
                    'jumlah_tebar_awal' => 2000,
                    'berat_benih_awal_kg' => 15.00,
                    'target_umur_panen_bulan' => 4,
                    'kondisi_kolam' => 'Air hijau stabil',
                    'status' => 'dipanen',
                ]
            );

            BiayaProduksi::firstOrCreate(
                ['uuid_perangkat' => 'seed-biaya-sik1-benih'],
                [
                    'id_siklus' => $siklusDipanen->id_siklus,
                    'tanggal_biaya' => Carbon::now()->subMonths(5)->format('Y-m-d'),
                    'kategori_biaya' => 'benih',
                    'nama_item' => 'Benih Nila Merah 2000 ekor',
                    'jumlah' => 2000,
                    'satuan' => 'ekor',
                    'harga_satuan' => 350,
                    'total_biaya' => 700000,
                    'keterangan' => 'Tebar awal siklus 1',
                    'versi' => 1,
                ]
            );

            BiayaProduksi::firstOrCreate(
                ['uuid_perangkat' => 'seed-biaya-sik1-pakan'],
                [
                    'id_siklus' => $siklusDipanen->id_siklus,
                    'tanggal_biaya' => Carbon::now()->subMonths(4)->format('Y-m-d'),
                    'kategori_biaya' => 'pakan',
                    'nama_item' => 'Pelet Hi-Pro-Vite 781',
                    'jumlah' => 300,
                    'satuan' => 'kg',
                    'harga_satuan' => 12000,
                    'total_biaya' => 3600000,
                    'keterangan' => 'Pembelian pakan siklus 1',
                    'versi' => 1,
                ]
            );

            PemberianPakan::firstOrCreate(
                ['uuid_perangkat' => 'seed-pakan-sik1-1'],
                [
                    'id_siklus' => $siklusDipanen->id_siklus,
                    'tanggal_pemberian' => Carbon::now()->subMonths(4)->format('Y-m-d'),
                    'waktu_pemberian' => '08:00:00',
                    'jenis_pakan' => 'Pelet 781-2',
                    'jumlah_pakan_kg' => 280.00,
                    'biaya_pakan' => 0,
                    'keterangan' => 'Akumulasi pemberian pakan siklus 1',
                    'versi' => 1,
                ]
            );

            Panen::firstOrCreate(
                ['id_siklus' => $siklusDipanen->id_siklus],
                [
                    'tanggal_panen' => Carbon::now()->subMonths(1)->format('Y-m-d'),
                    'jumlah_ikan' => 1850,
                    'total_berat_kg' => 260.00,
                    'harga_per_kg' => 30000,
                    'total_pendapatan' => 7800000,
                    'keterangan' => 'Panen total siklus 1',
                    'uuid_perangkat' => 'seed-panen-sik1',
                ]
            );

            // Siklus aktif berjalan saat ini di Kolam A1
            $siklusAktif = SiklusBudidaya::firstOrCreate(
                [
                    'id_kolam' => $kolamAktif->id_kolam,
                    'kode_siklus' => 'SIK-DEMO-02',
                ],
                [
                    'nama_siklus' => 'Siklus Nila Periode 2',
                    'tanggal_mulai' => Carbon::now()->subDays(25)->format('Y-m-d'),
                    'tanggal_selesai' => null,
                    'jumlah_tebar_awal' => 2500,
                    'berat_benih_awal_kg' => 20.00,
                    'target_umur_panen_bulan' => 5,
                    'kondisi_kolam' => 'pH 7.3, oksigen terlarut baik',
                    'status' => 'aktif',
                ]
            );

            BiayaProduksi::firstOrCreate(
                ['uuid_perangkat' => 'seed-biaya-sik2-benih'],
                [
                    'id_siklus' => $siklusAktif->id_siklus,
                    'tanggal_biaya' => Carbon::now()->subDays(25)->format('Y-m-d'),
                    'kategori_biaya' => 'benih',
                    'nama_item' => 'Benih Nila Kekar 2500 ekor',
                    'jumlah' => 2500,
                    'satuan' => 'ekor',
                    'harga_satuan' => 360,
                    'total_biaya' => 900000,
                    'keterangan' => 'Tebar awal siklus 2',
                    'versi' => 1,
                ]
            );

            PemberianPakan::firstOrCreate(
                ['uuid_perangkat' => 'seed-pakan-sik2-1'],
                [
                    'id_siklus' => $siklusAktif->id_siklus,
                    'tanggal_pemberian' => Carbon::now()->subDays(2)->format('Y-m-d'),
                    'waktu_pemberian' => '07:30:00',
                    'jenis_pakan' => 'Pelet 781-1',
                    'jumlah_pakan_kg' => 8.50,
                    'biaya_pakan' => 0,
                    'keterangan' => 'Pemberian pakan pagi',
                    'versi' => 1,
                ]
            );
        });
    }
}
