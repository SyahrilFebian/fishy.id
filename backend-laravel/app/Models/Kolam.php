<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;
use Illuminate\Database\Eloquent\Relations\HasMany;

class Kolam extends Model
{
    use HasFactory;

    protected $table = 'kolam';

    protected $primaryKey = 'id_kolam';

    public $incrementing = true;

    protected $keyType = 'int';

    public const CREATED_AT = 'dibuat_pada';

    public const UPDATED_AT = 'diperbarui_pada';

    protected $fillable = [
        'id_lokasi',
        'kode_kolam',
        'nama_kolam',
        'jenis_kolam',
        'luas_m2',
        'kapasitas_ikan',
        'status',
    ];

    protected $hidden = [];

    protected $casts = [
        'id_kolam' => 'integer',
        'id_lokasi' => 'integer',
        'luas_m2' => 'decimal:2',
        'kapasitas_ikan' => 'integer',
        'dibuat_pada' => 'datetime',
        'diperbarui_pada' => 'datetime',
    ];

    public function lokasiBudidaya(): BelongsTo
    {
        return $this->belongsTo(LokasiBudidaya::class, 'id_lokasi', 'id_lokasi');
    }

    public function siklusBudidaya(): HasMany
    {
        return $this->hasMany(SiklusBudidaya::class, 'id_kolam', 'id_kolam');
    }

    public function catatan(): HasMany
    {
        return $this->hasMany(Catatan::class, 'id_kolam', 'id_kolam');
    }
}
