<?php

namespace App\Http\Resources;

use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

class PemberianPakanResource extends JsonResource
{
    public function toArray(Request $request): array
    {
        $waktu = (string) $this->waktu_pemberian;
        if (strlen($waktu) === 5) {
            $waktu .= ':00';
        }

        return [
            'id_pemberian_pakan' => $this->id_pemberian_pakan,
            'id_siklus' => $this->id_siklus,
            'kode_siklus' => $this->siklusBudidaya?->kode_siklus,
            'nama_siklus' => $this->siklusBudidaya?->nama_siklus,
            'id_kolam' => $this->siklusBudidaya?->id_kolam,
            'nama_kolam' => $this->siklusBudidaya?->kolam?->nama_kolam,
            'id_lokasi' => $this->siklusBudidaya?->kolam?->id_lokasi,
            'nama_lokasi' => $this->siklusBudidaya?->kolam?->lokasiBudidaya?->nama_lokasi,
            'tanggal_pemberian' => $this->tanggal_pemberian?->format('Y-m-d'),
            'waktu_pemberian' => $waktu,
            'jenis_pakan' => $this->jenis_pakan,
            'jumlah_pakan_kg' => (float) $this->jumlah_pakan_kg,
            'biaya_pakan' => (float) $this->biaya_pakan,
            'keterangan' => $this->keterangan,
            'uuid_perangkat' => $this->uuid_perangkat,
            'versi' => (int) $this->versi,
            'dibuat_pada' => $this->dibuat_pada?->toIso8601String(),
            'diperbarui_pada' => $this->diperbarui_pada?->toIso8601String(),
        ];
    }
}
