<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('langganan', function (Blueprint $table) {
            $table->engine = 'InnoDB';
            $table->charset = 'utf8mb4';
            $table->collation = 'utf8mb4_unicode_ci';

            $table->id('id_langganan');
            $table->unsignedBigInteger('id_pengguna')->unique();
            $table->string('paket', 20)->default('gratis');
            $table->string('status', 20)->default('aktif');
            $table->dateTime('uji_coba_dimulai_pada');
            $table->dateTime('uji_coba_berakhir_pada');
            $table->dateTime('premium_dimulai_pada')->nullable();
            $table->dateTime('premium_berakhir_pada')->nullable();
            $table->timestamp('dibuat_pada')->useCurrent();
            $table->timestamp('diperbarui_pada')->useCurrent()->useCurrentOnUpdate();

            $table->foreign('id_pengguna', 'fk_langganan_pengguna')
                ->references('id_pengguna')
                ->on('pengguna')
                ->onDelete('restrict');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('langganan');
    }
};
