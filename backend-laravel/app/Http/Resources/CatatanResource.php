<?php

namespace App\Http\Resources;

use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

class CatatanResource extends JsonResource
{
    public function toArray(Request $request): array
    {
        return [
            'id_catatan' => $this->id_catatan,
            'id_pengguna' => $this->id_pengguna,
            'id_kolam' => $this->id_kolam,
            'nama_kolam' => $this->kolam?->nama_kolam,
            'judul' => $this->judul,
            'isi' => $this->isi,
            'kategori' => $this->kategori ?? 'umum',
            'uuid_perangkat' => $this->uuid_perangkat,
            'versi' => (int) ($this->versi ?? 1),
            'dibuat_pada' => $this->dibuat_pada?->toIso8601String(),
            'diperbarui_pada' => $this->diperbarui_pada?->toIso8601String(),
        ];
    }
}
