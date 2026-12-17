<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class Catatan extends Model
{
    use HasFactory;

    protected $table = 'catatan';

    protected $primaryKey = 'id_catatan';

    public $incrementing = true;

    protected $keyType = 'int';

    public const CREATED_AT = 'dibuat_pada';

    public const UPDATED_AT = 'diperbarui_pada';

    protected $fillable = [
        'id_pengguna',
        'id_kolam',
        'judul',
        'isi',
        'kategori',
        'uuid_perangkat',
        'versi',
    ];

    protected $casts = [
        'id_catatan' => 'integer',
        'id_pengguna' => 'integer',
        'id_kolam' => 'integer',
        'versi' => 'integer',
        'dibuat_pada' => 'datetime',
        'diperbarui_pada' => 'datetime',
    ];

    public function pengguna(): BelongsTo
    {
        return $this->belongsTo(Pengguna::class, 'id_pengguna', 'id_pengguna');
    }

    public function kolam(): BelongsTo
    {
        return $this->belongsTo(Kolam::class, 'id_kolam', 'id_kolam');
    }
}
