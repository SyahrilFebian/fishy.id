<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('catatan', function (Blueprint $table) {
            $table->bigIncrements('id_catatan');
            $table->unsignedBigInteger('id_pengguna');
            $table->unsignedBigInteger('id_kolam')->nullable();
            $table->string('judul', 150);
            $table->text('isi');
            $table->string('kategori', 40)->default('umum');
            $table->string('uuid_perangkat', 100)->nullable()->unique();
            $table->unsignedInteger('versi')->default(1);
            $table->timestamp('dibuat_pada')->nullable();
            $table->timestamp('diperbarui_pada')->nullable();

            $table->index(['id_pengguna', 'kategori'], 'idx_catatan_pengguna_kategori');
            $table->index(['id_pengguna', 'diperbarui_pada'], 'idx_catatan_pengguna_waktu');

            $table->foreign('id_pengguna', 'fk_catatan_pengguna')
                ->references('id_pengguna')
                ->on('pengguna')
                ->restrictOnDelete();

            $table->foreign('id_kolam', 'fk_catatan_kolam')
                ->references('id_kolam')
                ->on('kolam')
                ->nullOnDelete();
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('catatan');
    }
};
