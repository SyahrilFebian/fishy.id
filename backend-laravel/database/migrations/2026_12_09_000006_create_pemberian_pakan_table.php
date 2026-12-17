<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('pemberian_pakan', function (Blueprint $table) {
            $table->engine = 'InnoDB';
            $table->charset = 'utf8mb4';
            $table->collation = 'utf8mb4_unicode_ci';

            $table->id('id_pemberian_pakan');
            $table->unsignedBigInteger('id_siklus');
            $table->date('tanggal_pemberian');
            $table->time('waktu_pemberian');
            $table->string('jenis_pakan', 100);
            $table->decimal('jumlah_pakan_kg', 8, 2);
            $table->decimal('biaya_pakan', 14, 2)->default(0);
            $table->string('keterangan', 255)->nullable();
            $table->string('uuid_perangkat', 100)->nullable()->unique();
            $table->unsignedInteger('versi')->default(1);
            $table->timestamp('dibuat_pada')->useCurrent();
            $table->timestamp('diperbarui_pada')->useCurrent()->useCurrentOnUpdate();

            $table->index(['id_siklus', 'tanggal_pemberian'], 'idx_pakan_siklus_tanggal');
            $table->foreign('id_siklus', 'fk_pakan_siklus')
                ->references('id_siklus')
                ->on('siklus_budidaya')
                ->onDelete('restrict');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('pemberian_pakan');
    }
};
