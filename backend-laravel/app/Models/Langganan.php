<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class Langganan extends Model
{
    use HasFactory;

    protected $table = 'langganan';

    protected $primaryKey = 'id_langganan';

    public $incrementing = true;

    protected $keyType = 'int';

    public const CREATED_AT = 'dibuat_pada';

    public const UPDATED_AT = 'diperbarui_pada';

    protected $fillable = [
        'id_pengguna',
        'paket',
        'status',
        'uji_coba_dimulai_pada',
        'uji_coba_berakhir_pada',
        'premium_dimulai_pada',
        'premium_berakhir_pada',
    ];

    protected $hidden = [];

    protected $casts = [
        'id_langganan' => 'integer',
        'id_pengguna' => 'integer',
        'uji_coba_dimulai_pada' => 'datetime',
        'uji_coba_berakhir_pada' => 'datetime',
        'premium_dimulai_pada' => 'datetime',
        'premium_berakhir_pada' => 'datetime',
        'dibuat_pada' => 'datetime',
        'diperbarui_pada' => 'datetime',
    ];

    public function pengguna(): BelongsTo
    {
        return $this->belongsTo(Pengguna::class, 'id_pengguna', 'id_pengguna');
    }
}
