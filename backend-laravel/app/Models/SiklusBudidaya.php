<?php

namespace App\Models;

use Carbon\Carbon;
use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;
use Illuminate\Database\Eloquent\Relations\HasMany;
use Illuminate\Database\Eloquent\Relations\HasOne;

class SiklusBudidaya extends Model
{
    use HasFactory;

    protected $table = 'siklus_budidaya';

    protected $primaryKey = 'id_siklus';

    public $incrementing = true;

    protected $keyType = 'int';

    public const CREATED_AT = 'dibuat_pada';

    public const UPDATED_AT = 'diperbarui_pada';

    protected $fillable = [
        'id_kolam',
        'kode_siklus',
        'nama_siklus',
        'jenis_ikan',
        'tanggal_mulai',
        'tanggal_selesai',
        'jumlah_tebar_awal',
        'berat_benih_awal_kg',
        'target_umur_panen_bulan',
        'kondisi_kolam',
        'status',
    ];

    protected $hidden = [];

    protected $casts = [
        'id_siklus' => 'integer',
        'id_kolam' => 'integer',
        'tanggal_mulai' => 'date:Y-m-d',
        'tanggal_selesai' => 'date:Y-m-d',
        'jumlah_tebar_awal' => 'integer',
        'berat_benih_awal_kg' => 'decimal:2',
        'target_umur_panen_bulan' => 'integer',
        'dibuat_pada' => 'datetime',
        'diperbarui_pada' => 'datetime',
    ];

    public function getTanggalEstimasiPanenAttribute(): ?string
    {
        if (!$this->tanggal_mulai || !$this->target_umur_panen_bulan) {
            return null;
        }

        return Carbon::parse($this->tanggal_mulai)
            ->addMonthsNoOverflow((int) $this->target_umur_panen_bulan)
            ->format('Y-m-d');
    }

    public function getUmurBudidayaHariAttribute(): int
    {
        if (!$this->tanggal_mulai) {
            return 0;
        }

        $mulai = Carbon::parse($this->tanggal_mulai)->startOfDay();
        $akhir = $this->tanggal_selesai
            ? Carbon::parse($this->tanggal_selesai)->startOfDay()
            : Carbon::today();

        if ($akhir->lt($mulai)) {
            return 0;
        }

        return $mulai->diffInDays($akhir);
    }

    public function kolam(): BelongsTo
    {
        return $this->belongsTo(Kolam::class, 'id_kolam', 'id_kolam');
    }

    public function biayaProduksi(): HasMany
    {
        return $this->hasMany(BiayaProduksi::class, 'id_siklus', 'id_siklus');
    }

    public function pemberianPakan(): HasMany
    {
        return $this->hasMany(PemberianPakan::class, 'id_siklus', 'id_siklus');
    }

    public function panen(): HasOne
    {
        return $this->hasOne(Panen::class, 'id_siklus', 'id_siklus');
    }
}
