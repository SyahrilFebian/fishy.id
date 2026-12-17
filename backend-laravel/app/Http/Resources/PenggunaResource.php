<?php

namespace App\Http\Resources;

use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

class PenggunaResource extends JsonResource
{
    public function toArray(Request $request): array
    {
        $lokasiUtama = $this->relationLoaded('lokasiBudidaya')
            ? $this->lokasiBudidaya->sortBy('id_lokasi')->first()
            : $this->lokasiBudidaya()->orderBy('id_lokasi', 'asc')->first();

        $alamatLokasi = $lokasiUtama?->alamat;
        if (is_string($alamatLokasi) && trim($alamatLokasi) === 'Alamat tambak belum diatur') {
            $alamatLokasi = null;
        }

        $alamatTampil = $this->alamat;
        if (($alamatTampil === null || trim((string) $alamatTampil) === '') && $lokasiUtama) {
            $alamatTampil = $alamatLokasi ?: $lokasiUtama->nama_lokasi;
        }

        $fotoUrl = null;
        if (!empty($this->foto_profil)) {
            $versi = $this->diperbarui_pada?->timestamp ?? time();
            $fotoUrl = "autentikasi/profil/foto?v={$versi}";
        }

        return [
            'id_pengguna' => $this->id_pengguna,
            'nama' => $this->nama,
            'email' => $this->email,
            'nomor_telepon' => $this->nomor_telepon,
            'alamat' => $alamatTampil,
            'foto_profil_url' => $fotoUrl,
            'lokasi_utama' => $lokasiUtama?->nama_lokasi,
            'peran' => $this->peran,
            'dibuat_pada' => $this->dibuat_pada?->toIso8601String(),
            'diperbarui_pada' => $this->diperbarui_pada?->toIso8601String(),
        ];
    }
}
