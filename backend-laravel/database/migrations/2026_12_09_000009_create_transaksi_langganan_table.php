<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('transaksi_langganan', function (Blueprint $table) {
            $table->engine = 'InnoDB';
            $table->charset = 'utf8mb4';
            $table->collation = 'utf8mb4_unicode_ci';

            $table->id('id_transaksi_langganan');
            $table->unsignedBigInteger('id_pengguna');
            $table->string('kode_paket', 50);
            $table->decimal('jumlah_pembayaran', 14, 2)->default(0);
            $table->string('status', 30);
            $table->text('keterangan')->nullable();
            $table->timestamp('dibuat_pada')->useCurrent();

            $table->index(['id_pengguna', 'dibuat_pada'], 'idx_trx_langganan_pengguna');
            $table->foreign('id_pengguna', 'fk_trx_langganan_pengguna')
                ->references('id_pengguna')
                ->on('pengguna')
                ->onDelete('restrict');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('transaksi_langganan');
    }
};
