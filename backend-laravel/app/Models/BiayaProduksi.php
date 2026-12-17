<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class BiayaProduksi extends Model
{
    use HasFactory;

    protected $table = 'biaya_produksi';

    protected $primaryKey = 'id_biaya';

    public $incrementing = true;

    protected $keyType = 'int';

    public const CREATED_AT = 'dibuat_pada';

    public const UPDATED_AT = 'diperbarui_pada';

    protected $fillable = [
        'id_siklus',
        'tanggal_biaya',
        'kategori_biaya',
        'nama_item',
        'jumlah',
        'satuan',
        'harga_satuan',
        'total_biaya',
        'keterangan',
        'uuid_perangkat',
        'versi',
    ];

    protected $hidden = [];

    protected $casts = [
        'id_biaya' => 'integer',
        'id_siklus' => 'integer',
        'tanggal_biaya' => 'date:Y-m-d',
        'jumlah' => 'decimal:2',
        'harga_satuan' => 'decimal:2',
        'total_biaya' => 'decimal:2',
        'versi' => 'integer',
        'dibuat_pada' => 'datetime',
        'diperbarui_pada' => 'datetime',
    ];

    public function siklusBudidaya(): BelongsTo
    {
        return $this->belongsTo(SiklusBudidaya::class, 'id_siklus', 'id_siklus');
    }
}
