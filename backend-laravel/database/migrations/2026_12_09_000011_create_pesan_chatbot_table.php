<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('pesan_chatbot', function (Blueprint $table) {
            $table->engine = 'InnoDB';
            $table->charset = 'utf8mb4';
            $table->collation = 'utf8mb4_unicode_ci';

            $table->id('id_pesan');
            $table->unsignedBigInteger('id_pengguna');
            $table->unsignedBigInteger('id_draf')->nullable();
            $table->string('pengirim', 20);
            $table->text('isi_pesan');
            $table->json('metadata_json')->nullable();
            $table->timestamp('dibuat_pada')->useCurrent();

            $table->index(['id_pengguna', 'dibuat_pada'], 'idx_pesan_pengguna_waktu');
            $table->index('id_draf', 'idx_pesan_draf');
            $table->foreign('id_pengguna', 'fk_pesan_pengguna')
                ->references('id_pengguna')
                ->on('pengguna')
                ->onDelete('restrict');
            $table->foreign('id_draf', 'fk_pesan_draf')
                ->references('id_draf')
                ->on('draf_chatbot')
                ->onDelete('set null');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('pesan_chatbot');
    }
};
