<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('draf_chatbot', function (Blueprint $table) {
            $table->engine = 'InnoDB';
            $table->charset = 'utf8mb4';
            $table->collation = 'utf8mb4_unicode_ci';

            $table->id('id_draf');
            $table->unsignedBigInteger('id_pengguna');
            $table->text('pesan_asli');
            $table->string('jenis_data', 50)->nullable();
            $table->string('status', 40)->default('perlu_klarifikasi');
            $table->json('muatan_json');
            $table->json('kolom_kurang_json')->nullable();
            $table->text('ringkasan')->nullable();
            $table->unsignedBigInteger('id_data_tersimpan')->nullable();
            $table->timestamp('dibuat_pada')->useCurrent();
            $table->timestamp('diperbarui_pada')->useCurrent()->useCurrentOnUpdate();

            $table->index(['id_pengguna', 'status'], 'idx_draf_pengguna_status');
            $table->foreign('id_pengguna', 'fk_draf_pengguna')
                ->references('id_pengguna')
                ->on('pengguna')
                ->onDelete('restrict');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('draf_chatbot');
    }
};
