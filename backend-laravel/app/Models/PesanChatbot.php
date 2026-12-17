<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class PesanChatbot extends Model
{
    use HasFactory;

    protected $table = 'pesan_chatbot';

    protected $primaryKey = 'id_pesan';

    public $incrementing = true;

    protected $keyType = 'int';

    public const CREATED_AT = 'dibuat_pada';

    public const UPDATED_AT = null;

    protected $fillable = [
        'id_pengguna',
        'id_draf',
        'pengirim',
        'isi_pesan',
        'metadata_json',
    ];

    protected $hidden = [];

    protected $casts = [
        'id_pesan' => 'integer',
        'id_pengguna' => 'integer',
        'id_draf' => 'integer',
        'metadata_json' => 'array',
        'dibuat_pada' => 'datetime',
    ];

    public function pengguna(): BelongsTo
    {
        return $this->belongsTo(Pengguna::class, 'id_pengguna', 'id_pengguna');
    }

    public function drafChatbot(): BelongsTo
    {
        return $this->belongsTo(DrafChatbot::class, 'id_draf', 'id_draf');
    }
}
