<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('siklus_budidaya', function (Blueprint $table) {
            $table->engine = 'InnoDB';
            $table->charset = 'utf8mb4';
            $table->collation = 'utf8mb4_unicode_ci';

            $table->id('id_siklus');
            $table->unsignedBigInteger('id_kolam');
            $table->string('kode_siklus', 50);
            $table->string('nama_siklus', 120);
            $table->date('tanggal_mulai');
            $table->date('tanggal_selesai')->nullable();
            $table->unsignedInteger('jumlah_tebar_awal');
            $table->decimal('berat_benih_awal_kg', 8, 2)->default(0);
            $table->unsignedSmallInteger('target_umur_panen_bulan');
            $table->text('kondisi_kolam')->nullable();
            $table->string('status', 30)->default('aktif');
            $table->timestamp('dibuat_pada')->useCurrent();
            $table->timestamp('diperbarui_pada')->useCurrent()->useCurrentOnUpdate();

            $table->index(['id_kolam', 'status'], 'idx_siklus_kolam_status');
            $table->index('tanggal_mulai', 'idx_siklus_tanggal_mulai');
            $table->foreign('id_kolam', 'fk_siklus_kolam')
                ->references('id_kolam')
                ->on('kolam')
                ->onDelete('restrict');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('siklus_budidaya');
    }
};
