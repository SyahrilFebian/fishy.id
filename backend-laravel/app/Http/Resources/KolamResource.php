<?php

namespace App\Http\Resources;

use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

class KolamResource extends JsonResource
{
    public function toArray(Request $request): array
    {
        return [
            'id_kolam' => $this->id_kolam,
            'id_lokasi' => $this->id_lokasi,
            'nama_lokasi' => $this->lokasiBudidaya?->nama_lokasi ?? $this->nama_lokasi ?? null,
            'kode_kolam' => $this->kode_kolam,
            'nama_kolam' => $this->nama_kolam,
            'jenis_kolam' => $this->jenis_kolam,
            'luas_m2' => (float) $this->luas_m2,
            'kapasitas_ikan' => (int) $this->kapasitas_ikan,
            'status' => $this->status,
            'kode_siklus_aktif' => $this->kode_siklus_aktif ?? null,
            'dibuat_pada' => $this->dibuat_pada?->toIso8601String(),
            'diperbarui_pada' => $this->diperbarui_pada?->toIso8601String(),
        ];
    }
}
