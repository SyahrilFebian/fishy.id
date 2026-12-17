<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('panen', function (Blueprint $table) {
            $table->engine = 'InnoDB';
            $table->charset = 'utf8mb4';
            $table->collation = 'utf8mb4_unicode_ci';

            $table->id('id_panen');
            $table->unsignedBigInteger('id_siklus')->unique();
            $table->date('tanggal_panen');
            $table->unsignedInteger('jumlah_ikan');
            $table->decimal('total_berat_kg', 10, 2);
            $table->decimal('harga_per_kg', 12, 2);
            $table->decimal('total_pendapatan', 14, 2);
            $table->string('keterangan', 255)->nullable();
            $table->string('uuid_perangkat', 100)->nullable()->unique();
            $table->timestamp('dibuat_pada')->useCurrent();
            $table->timestamp('diperbarui_pada')->useCurrent()->useCurrentOnUpdate();

            $table->index('tanggal_panen', 'idx_panen_tanggal');
            $table->foreign('id_siklus', 'fk_panen_siklus')
                ->references('id_siklus')
                ->on('siklus_budidaya')
                ->onDelete('restrict');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('panen');
    }
};
