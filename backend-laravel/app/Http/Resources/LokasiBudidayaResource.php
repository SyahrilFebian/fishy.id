<?php

namespace App\Http\Resources;

use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

class LokasiBudidayaResource extends JsonResource
{
    public function toArray(Request $request): array
    {
        return [
            'id_lokasi' => $this->id_lokasi,
            'id_pengguna' => $this->id_pengguna,
            'nama_lokasi' => $this->nama_lokasi,
            'alamat' => $this->alamat,
            'keterangan' => $this->keterangan,
            'jumlah_kolam' => (int) ($this->jumlah_kolam ?? $this->kolam()->count()),
            'jumlah_siklus_aktif' => (int) ($this->jumlah_siklus_aktif ?? 0),
            'dibuat_pada' => $this->dibuat_pada?->toIso8601String(),
            'diperbarui_pada' => $this->diperbarui_pada?->toIso8601String(),
        ];
    }
}
