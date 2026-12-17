<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;
use Illuminate\Database\Eloquent\Relations\HasMany;

class LokasiBudidaya extends Model
{
    use HasFactory;

    protected $table = 'lokasi_budidaya';

    protected $primaryKey = 'id_lokasi';

    public $incrementing = true;

    protected $keyType = 'int';

    public const CREATED_AT = 'dibuat_pada';

    public const UPDATED_AT = 'diperbarui_pada';

    protected $fillable = [
        'id_pengguna',
        'nama_lokasi',
        'alamat',
        'keterangan',
    ];

    protected $hidden = [];

    protected $casts = [
        'id_lokasi' => 'integer',
        'id_pengguna' => 'integer',
        'dibuat_pada' => 'datetime',
        'diperbarui_pada' => 'datetime',
    ];

    public function pengguna(): BelongsTo
    {
        return $this->belongsTo(Pengguna::class, 'id_pengguna', 'id_pengguna');
    }

    public function kolam(): HasMany
    {
        return $this->hasMany(Kolam::class, 'id_lokasi', 'id_lokasi');
    }
}
