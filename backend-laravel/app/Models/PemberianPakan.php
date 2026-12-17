<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class PemberianPakan extends Model
{
    use HasFactory;

    protected $table = 'pemberian_pakan';

    protected $primaryKey = 'id_pemberian_pakan';

    public $incrementing = true;

    protected $keyType = 'int';

    public const CREATED_AT = 'dibuat_pada';

    public const UPDATED_AT = 'diperbarui_pada';

    protected $fillable = [
        'id_siklus',
        'tanggal_pemberian',
        'waktu_pemberian',
        'jenis_pakan',
        'jumlah_pakan_kg',
        'biaya_pakan',
        'keterangan',
        'uuid_perangkat',
        'versi',
    ];

    protected $hidden = [];

    protected $casts = [
        'id_pemberian_pakan' => 'integer',
        'id_siklus' => 'integer',
        'tanggal_pemberian' => 'date:Y-m-d',
        'jumlah_pakan_kg' => 'decimal:2',
        'biaya_pakan' => 'decimal:2',
        'versi' => 'integer',
        'dibuat_pada' => 'datetime',
        'diperbarui_pada' => 'datetime',
    ];

    public function siklusBudidaya(): BelongsTo
    {
        return $this->belongsTo(SiklusBudidaya::class, 'id_siklus', 'id_siklus');
    }
}
