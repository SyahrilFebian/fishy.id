<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class TransaksiLangganan extends Model
{
    use HasFactory;

    protected $table = 'transaksi_langganan';

    protected $primaryKey = 'id_transaksi_langganan';

    public $incrementing = true;

    protected $keyType = 'int';

    public const CREATED_AT = 'dibuat_pada';

    public const UPDATED_AT = null;

    protected $fillable = [
        'id_pengguna',
        'kode_paket',
        'jumlah_pembayaran',
        'status',
        'keterangan',
    ];

    protected $hidden = [];

    protected $casts = [
        'id_transaksi_langganan' => 'integer',
        'id_pengguna' => 'integer',
        'jumlah_pembayaran' => 'decimal:2',
        'dibuat_pada' => 'datetime',
    ];

    public function pengguna(): BelongsTo
    {
        return $this->belongsTo(Pengguna::class, 'id_pengguna', 'id_pengguna');
    }
}
