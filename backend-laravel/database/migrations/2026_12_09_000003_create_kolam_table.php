<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('kolam', function (Blueprint $table) {
            $table->engine = 'InnoDB';
            $table->charset = 'utf8mb4';
            $table->collation = 'utf8mb4_unicode_ci';

            $table->id('id_kolam');
            $table->unsignedBigInteger('id_lokasi');
            $table->string('kode_kolam', 30);
            $table->string('nama_kolam', 80);
            $table->string('jenis_kolam', 30);
            $table->decimal('luas_m2', 8, 2);
            $table->unsignedInteger('kapasitas_ikan')->default(0);
            $table->string('status', 30)->default('kosong');
            $table->timestamp('dibuat_pada')->useCurrent();
            $table->timestamp('diperbarui_pada')->useCurrent()->useCurrentOnUpdate();

            $table->unique(['id_lokasi', 'kode_kolam'], 'uq_kolam_lokasi_kode');
            $table->index('status', 'idx_kolam_status');
            $table->foreign('id_lokasi', 'fk_kolam_lokasi')
                ->references('id_lokasi')
                ->on('lokasi_budidaya')
                ->onDelete('restrict');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('kolam');
    }
};
