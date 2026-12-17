<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        if (!Schema::hasColumn('siklus_budidaya', 'jenis_ikan')) {
            Schema::table('siklus_budidaya', function (Blueprint $table) {
                $table->string('jenis_ikan', 80)->nullable()->after('nama_siklus');
            });
        }

        if (!Schema::hasColumn('panen', 'nama_pembeli')) {
            Schema::table('panen', function (Blueprint $table) {
                $table->string('nama_pembeli', 120)->nullable()->after('total_pendapatan');
            });
        }
    }

    public function down(): void
    {
        if (Schema::hasColumn('panen', 'nama_pembeli')) {
            Schema::table('panen', function (Blueprint $table) {
                $table->dropColumn('nama_pembeli');
            });
        }

        if (Schema::hasColumn('siklus_budidaya', 'jenis_ikan')) {
            Schema::table('siklus_budidaya', function (Blueprint $table) {
                $table->dropColumn('jenis_ikan');
            });
        }
    }
};
