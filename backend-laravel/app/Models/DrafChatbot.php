<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;
use Illuminate\Database\Eloquent\Relations\HasMany;

class DrafChatbot extends Model
{
    use HasFactory;

    protected $table = 'draf_chatbot';

    protected $primaryKey = 'id_draf';

    public $incrementing = true;

    protected $keyType = 'int';

    public const CREATED_AT = 'dibuat_pada';

    public const UPDATED_AT = 'diperbarui_pada';

    protected $fillable = [
        'id_pengguna',
        'pesan_asli',
        'jenis_data',
        'status',
        'muatan_json',
        'kolom_kurang_json',
        'ringkasan',
        'id_data_tersimpan',
    ];

    protected $hidden = [];

    protected $casts = [
        'id_draf' => 'integer',
        'id_pengguna' => 'integer',
        'muatan_json' => 'array',
        'kolom_kurang_json' => 'array',
        'id_data_tersimpan' => 'integer',
        'dibuat_pada' => 'datetime',
        'diperbarui_pada' => 'datetime',
    ];

    public function pengguna(): BelongsTo
    {
        return $this->belongsTo(Pengguna::class, 'id_pengguna', 'id_pengguna');
    }

    public function pesanChatbot(): HasMany
    {
        return $this->hasMany(PesanChatbot::class, 'id_draf', 'id_draf');
    }
}
