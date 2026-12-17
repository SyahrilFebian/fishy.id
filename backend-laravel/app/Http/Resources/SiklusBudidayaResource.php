<?php

namespace App\Http\Resources;

use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

class SiklusBudidayaResource extends JsonResource
{
    public function toArray(Request $request): array
    {
        return [
            'id_siklus' => $this->id_siklus,
            'id_kolam' => $this->id_kolam,
            'kode_kolam' => $this->kolam?->kode_kolam,
            'nama_kolam' => $this->kolam?->nama_kolam,
            'id_lokasi' => $this->kolam?->id_lokasi,
            'nama_lokasi' => $this->kolam?->lokasiBudidaya?->nama_lokasi,
            'kode_siklus' => $this->kode_siklus,
            'nama_siklus' => $this->nama_siklus,
            'jenis_ikan' => $this->jenis_ikan,
            'tanggal_mulai' => $this->tanggal_mulai?->format('Y-m-d'),
            'tanggal_selesai' => $this->tanggal_selesai?->format('Y-m-d'),
            'jumlah_tebar_awal' => (int) $this->jumlah_tebar_awal,
            'berat_benih_awal_kg' => (float) $this->berat_benih_awal_kg,
            'target_umur_panen_bulan' => (int) $this->target_umur_panen_bulan,
            'tanggal_estimasi_panen' => $this->tanggal_estimasi_panen,
            'umur_budidaya_hari' => $this->umur_budidaya_hari,
            'kondisi_kolam' => $this->kondisi_kolam,
            'status' => $this->status,
            'dibuat_pada' => $this->dibuat_pada?->toIso8601String(),
            'diperbarui_pada' => $this->diperbarui_pada?->toIso8601String(),
        ];
    }
}
