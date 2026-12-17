<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('biaya_produksi', function (Blueprint $table) {
            $table->engine = 'InnoDB';
            $table->charset = 'utf8mb4';
            $table->collation = 'utf8mb4_unicode_ci';

            $table->id('id_biaya');
            $table->unsignedBigInteger('id_siklus');
            $table->date('tanggal_biaya');
            $table->string('kategori_biaya', 30);
            $table->string('nama_item', 150);
            $table->decimal('jumlah', 10, 2)->default(1);
            $table->string('satuan', 20)->default('unit');
            $table->decimal('harga_satuan', 14, 2)->default(0);
            $table->decimal('total_biaya', 14, 2);
            $table->string('keterangan', 255)->nullable();
            $table->string('uuid_perangkat', 100)->nullable()->unique();
            $table->unsignedInteger('versi')->default(1);
            $table->timestamp('dibuat_pada')->useCurrent();
            $table->timestamp('diperbarui_pada')->useCurrent()->useCurrentOnUpdate();

            $table->index(['id_siklus', 'tanggal_biaya'], 'idx_biaya_siklus_tanggal');
            $table->index('kategori_biaya', 'idx_biaya_kategori');
            $table->foreign('id_siklus', 'fk_biaya_siklus')
                ->references('id_siklus')
                ->on('siklus_budidaya')
                ->onDelete('restrict');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('biaya_produksi');
    }
};
