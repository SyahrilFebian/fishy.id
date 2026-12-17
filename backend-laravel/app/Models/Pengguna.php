<?php

namespace App\Models;

use Illuminate\Database\Eloquent\Factories\HasFactory;
use Illuminate\Database\Eloquent\Relations\HasMany;
use Illuminate\Database\Eloquent\Relations\HasOne;
use Illuminate\Foundation\Auth\User as Authenticatable;
use Tymon\JWTAuth\Contracts\JWTSubject;

class Pengguna extends Authenticatable implements JWTSubject
{
    use HasFactory;

    protected $table = 'pengguna';

    protected $primaryKey = 'id_pengguna';

    public $incrementing = true;

    protected $keyType = 'int';

    public const CREATED_AT = 'dibuat_pada';

    public const UPDATED_AT = 'diperbarui_pada';

    protected $fillable = [
        'nama',
        'email',
        'kata_sandi_hash',
        'nomor_telepon',
        'alamat',
        'foto_profil',
        'peran',
    ];

    protected $hidden = [
        'kata_sandi_hash',
    ];

    protected $casts = [
        'id_pengguna' => 'integer',
        'dibuat_pada' => 'datetime',
        'diperbarui_pada' => 'datetime',
    ];

    public function getAuthPassword(): string
    {
        return $this->kata_sandi_hash;
    }

    public function getJWTIdentifier(): mixed
    {
        return $this->getKey();
    }

    public function getJWTCustomClaims(): array
    {
        return [
            'email' => $this->email,
            'nama' => $this->nama,
            'peran' => $this->peran,
        ];
    }

    public function lokasiBudidaya(): HasMany
    {
        return $this->hasMany(LokasiBudidaya::class, 'id_pengguna', 'id_pengguna');
    }

    public function langganan(): HasOne
    {
        return $this->hasOne(Langganan::class, 'id_pengguna', 'id_pengguna');
    }

    public function transaksiLangganan(): HasMany
    {
        return $this->hasMany(TransaksiLangganan::class, 'id_pengguna', 'id_pengguna');
    }

    public function drafChatbot(): HasMany
    {
        return $this->hasMany(DrafChatbot::class, 'id_pengguna', 'id_pengguna');
    }

    public function pesanChatbot(): HasMany
    {
        return $this->hasMany(PesanChatbot::class, 'id_pengguna', 'id_pengguna');
    }

    public function catatan(): HasMany
    {
        return $this->hasMany(Catatan::class, 'id_pengguna', 'id_pengguna');
    }
}
