<?php

namespace App\Http\Resources;

use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

class PanenResource extends JsonResource
{
    public function toArray(Request $request): array
    {
        return [
            'id_panen' => $this->id_panen,
            'id_siklus' => $this->id_siklus,
            'kode_siklus' => $this->siklusBudidaya?->kode_siklus,
            'nama_siklus' => $this->siklusBudidaya?->nama_siklus,
            'status_siklus' => $this->siklusBudidaya?->status,
            'id_kolam' => $this->siklusBudidaya?->id_kolam,
            'nama_kolam' => $this->siklusBudidaya?->kolam?->nama_kolam,
            'status_kolam' => $this->siklusBudidaya?->kolam?->status,
            'id_lokasi' => $this->siklusBudidaya?->kolam?->id_lokasi,
            'nama_lokasi' => $this->siklusBudidaya?->kolam?->lokasiBudidaya?->nama_lokasi,
            'tanggal_panen' => $this->tanggal_panen?->format('Y-m-d'),
            'jumlah_ikan' => (int) $this->jumlah_ikan,
            'total_berat_kg' => (float) $this->total_berat_kg,
            'harga_per_kg' => (float) $this->harga_per_kg,
            'total_pendapatan' => (float) $this->total_pendapatan,
            'nama_pembeli' => $this->nama_pembeli,
            'keterangan' => $this->keterangan,
            'uuid_perangkat' => $this->uuid_perangkat,
            'dibuat_pada' => $this->dibuat_pada?->toIso8601String(),
            'diperbarui_pada' => $this->diperbarui_pada?->toIso8601String(),
        ];
    }
}
