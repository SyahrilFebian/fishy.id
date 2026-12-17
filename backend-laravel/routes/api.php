<?php

use App\Http\Controllers\Api\AutentikasiController;
use App\Http\Controllers\Api\BiayaProduksiController;
use App\Http\Controllers\Api\CatatanController;
use App\Http\Controllers\Api\ChatbotController;
use App\Http\Controllers\Api\DasborController;
use App\Http\Controllers\Api\KolamController;
use App\Http\Controllers\Api\LanggananController;
use App\Http\Controllers\Api\LaporanController;
use App\Http\Controllers\Api\LokasiBudidayaController;
use App\Http\Controllers\Api\PanenController;
use App\Http\Controllers\Api\PemberianPakanController;
use App\Http\Controllers\Api\SiklusBudidayaController;
use App\Http\Controllers\Api\SinkronisasiController;
use App\Support\ApiResponse;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Route;

/*
|--------------------------------------------------------------------------
| API Routes (Prefix: /api/)
|--------------------------------------------------------------------------
*/

Route::get('/kesehatan', function () {
    $dbTerhubung = false;
    $namaDatabase = config('database.connections.mysql.database');

    try {
        DB::connection()->getPdo();
        $dbTerhubung = true;
    } catch (\Throwable $e) {
        $dbTerhubung = false;
    }

    return ApiResponse::berhasil('Fishy.id REST API Laravel aktif', [
        'layanan' => 'fishyid-laravel-api',
        'versi_laravel' => app()->version(),
        'versi_php' => PHP_VERSION,
        'database' => $namaDatabase,
        'database_terhubung' => $dbTerhubung,
    ]);
});

Route::prefix('autentikasi')->group(function () {
    Route::post('/daftar', [AutentikasiController::class, 'daftar']);
    Route::post('/masuk', [AutentikasiController::class, 'masuk']);

    Route::middleware('jwt.pengguna')->group(function () {
        Route::post('/keluar', [AutentikasiController::class, 'keluar']);
        Route::get('/profil', [AutentikasiController::class, 'profil']);
        Route::put('/profil', [AutentikasiController::class, 'perbaruiProfil']);
        Route::post('/profil/foto', [AutentikasiController::class, 'unggahFotoProfil']);
        Route::get('/profil/foto', [AutentikasiController::class, 'lihatFotoProfil']);
        Route::delete('/profil/foto', [AutentikasiController::class, 'hapusFotoProfil']);
        Route::put('/kata-sandi', [AutentikasiController::class, 'ubahKataSandi']);
        Route::delete('/profil', [AutentikasiController::class, 'hapusProfil']);
    });
});

Route::middleware('jwt.pengguna')->group(function () {
    // Lokasi Budidaya
    Route::get('/lokasi-budidaya', [LokasiBudidayaController::class, 'index']);
    Route::post('/lokasi-budidaya', [LokasiBudidayaController::class, 'store']);
    Route::get('/lokasi-budidaya/{id_lokasi}', [LokasiBudidayaController::class, 'show'])->whereNumber('id_lokasi');
    Route::match(['put', 'patch'], '/lokasi-budidaya/{id_lokasi}', [LokasiBudidayaController::class, 'update'])->whereNumber('id_lokasi');
    Route::delete('/lokasi-budidaya/{id_lokasi}', [LokasiBudidayaController::class, 'destroy'])->whereNumber('id_lokasi');

    // Kolam
    Route::get('/kolam', [KolamController::class, 'index']);
    Route::post('/kolam', [KolamController::class, 'store']);
    Route::get('/kolam/{id_kolam}', [KolamController::class, 'show'])->whereNumber('id_kolam');
    Route::match(['put', 'patch'], '/kolam/{id_kolam}', [KolamController::class, 'update'])->whereNumber('id_kolam');
    Route::delete('/kolam/{id_kolam}', [KolamController::class, 'destroy'])->whereNumber('id_kolam');

    // Siklus Budidaya
    Route::get('/siklus-budidaya', [SiklusBudidayaController::class, 'index']);
    Route::get('/siklus-budidaya/perbandingan', [SiklusBudidayaController::class, 'perbandingan']);
    Route::post('/siklus-budidaya', [SiklusBudidayaController::class, 'store']);
    Route::get('/siklus-budidaya/{id_siklus}', [SiklusBudidayaController::class, 'show'])->whereNumber('id_siklus');
    Route::match(['put', 'patch'], '/siklus-budidaya/{id_siklus}', [SiklusBudidayaController::class, 'update'])->whereNumber('id_siklus');
    Route::patch('/siklus-budidaya/{id_siklus}/status', [SiklusBudidayaController::class, 'ubahStatus'])->whereNumber('id_siklus');
    Route::delete('/siklus-budidaya/{id_siklus}', [SiklusBudidayaController::class, 'destroy'])->whereNumber('id_siklus');

    // Biaya Produksi
    Route::get('/biaya-produksi', [BiayaProduksiController::class, 'index']);
    Route::post('/biaya-produksi', [BiayaProduksiController::class, 'store']);
    Route::get('/biaya-produksi/{id_biaya}', [BiayaProduksiController::class, 'show'])->whereNumber('id_biaya');
    Route::match(['put', 'patch'], '/biaya-produksi/{id_biaya}', [BiayaProduksiController::class, 'update'])->whereNumber('id_biaya');
    Route::delete('/biaya-produksi/{id_biaya}', [BiayaProduksiController::class, 'destroy'])->whereNumber('id_biaya');

    // Pemberian Pakan
    Route::get('/pemberian-pakan', [PemberianPakanController::class, 'index']);
    Route::post('/pemberian-pakan', [PemberianPakanController::class, 'store']);
    Route::get('/pemberian-pakan/{id_pemberian_pakan}', [PemberianPakanController::class, 'show'])->whereNumber('id_pemberian_pakan');
    Route::match(['put', 'patch'], '/pemberian-pakan/{id_pemberian_pakan}', [PemberianPakanController::class, 'update'])->whereNumber('id_pemberian_pakan');
    Route::delete('/pemberian-pakan/{id_pemberian_pakan}', [PemberianPakanController::class, 'destroy'])->whereNumber('id_pemberian_pakan');

    // Panen
    Route::get('/panen', [PanenController::class, 'index']);
    Route::post('/panen', [PanenController::class, 'store']);
    Route::get('/panen/{id_panen}', [PanenController::class, 'show'])->whereNumber('id_panen');
    Route::match(['put', 'patch'], '/panen/{id_panen}', [PanenController::class, 'update'])->whereNumber('id_panen');
    Route::delete('/panen/{id_panen}', [PanenController::class, 'destroy'])->whereNumber('id_panen');

    // Catatan Pembudidaya
    Route::get('/catatan', [CatatanController::class, 'index']);
    Route::post('/catatan', [CatatanController::class, 'store']);
    Route::get('/catatan/{id_catatan}', [CatatanController::class, 'show'])->whereNumber('id_catatan');
    Route::match(['put', 'patch'], '/catatan/{id_catatan}', [CatatanController::class, 'update'])->whereNumber('id_catatan');
    Route::delete('/catatan/{id_catatan}', [CatatanController::class, 'destroy'])->whereNumber('id_catatan');

    // Dasbor & Laporan Evaluasi
    Route::get('/dasbor/ringkasan', [DasborController::class, 'ringkasan']);
    Route::get('/laporan', [LaporanController::class, 'index']);

    // Langganan
    Route::get('/langganan', [LanggananController::class, 'index']);
    Route::post('/langganan/tingkatkan', [LanggananController::class, 'tingkatkan']);
    Route::post('/langganan/turunkan', [LanggananController::class, 'turunkan']);

    // Chatbot Dalam Aplikasi
    Route::get('/chatbot/pesan', [ChatbotController::class, 'pesan']);
    Route::post('/chatbot/pesan', [ChatbotController::class, 'kirimPesan']);
    Route::post('/chatbot/konfirmasi/{id_draf}', [ChatbotController::class, 'konfirmasi'])->whereNumber('id_draf');
    Route::post('/chatbot/batal/{id_draf}', [ChatbotController::class, 'batal'])->whereNumber('id_draf');
    Route::delete('/chatbot/pesan/{id_pesan}', [ChatbotController::class, 'hapusPesan'])->whereNumber('id_pesan');

    // Sinkronisasi Offline
    Route::get('/sinkronisasi/tarik', [SinkronisasiController::class, 'tarik']);
    Route::post('/sinkronisasi/kirim', [SinkronisasiController::class, 'kirim']);
});

Route::fallback(function () {
    return ApiResponse::gagal('Endpoint API tidak ditemukan', 404);
});
