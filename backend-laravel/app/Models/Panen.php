<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class Panen extends Model
{
    use HasFactory;

    protected $table = 'panen';

    protected $primaryKey = 'id_panen';

    public $incrementing = true;

    protected $keyType = 'int';

    public const CREATED_AT = 'dibuat_pada';

    public const UPDATED_AT = 'diperbarui_pada';

    protected $fillable = [
        'id_siklus',
        'tanggal_panen',
        'jumlah_ikan',
        'total_berat_kg',
        'harga_per_kg',
        'total_pendapatan',
        'nama_pembeli',
        'keterangan',
        'uuid_perangkat',
    ];

    protected $hidden = [];

    protected $casts = [
        'id_panen' => 'integer',
        'id_siklus' => 'integer',
        'tanggal_panen' => 'date:Y-m-d',
        'jumlah_ikan' => 'integer',
        'total_berat_kg' => 'decimal:2',
        'harga_per_kg' => 'decimal:2',
        'total_pendapatan' => 'decimal:2',
        'dibuat_pada' => 'datetime',
        'diperbarui_pada' => 'datetime',
    ];

    public function siklusBudidaya(): BelongsTo
    {
        return $this->belongsTo(SiklusBudidaya::class, 'id_siklus', 'id_siklus');
    }
}
