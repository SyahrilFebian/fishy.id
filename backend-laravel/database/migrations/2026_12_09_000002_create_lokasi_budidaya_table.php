<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('lokasi_budidaya', function (Blueprint $table) {
            $table->engine = 'InnoDB';
            $table->charset = 'utf8mb4';
            $table->collation = 'utf8mb4_unicode_ci';

            $table->id('id_lokasi');
            $table->unsignedBigInteger('id_pengguna');
            $table->string('nama_lokasi', 100);
            $table->text('alamat')->nullable();
            $table->text('keterangan')->nullable();
            $table->timestamp('dibuat_pada')->useCurrent();
            $table->timestamp('diperbarui_pada')->useCurrent()->useCurrentOnUpdate();

            $table->index('id_pengguna', 'idx_lokasi_pengguna');
            $table->foreign('id_pengguna', 'fk_lokasi_pengguna')
                ->references('id_pengguna')
                ->on('pengguna')
                ->onDelete('restrict');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('lokasi_budidaya');
    }
};
