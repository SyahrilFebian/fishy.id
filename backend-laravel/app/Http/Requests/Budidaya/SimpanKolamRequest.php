<?php

namespace App\Http\Requests\Budidaya;

use Illuminate\Foundation\Http\FormRequest;
use Illuminate\Validation\Rule;

class SimpanKolamRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $this->merge([
            'kode_kolam' => is_string($this->kode_kolam) ? strtoupper(trim($this->kode_kolam)) : $this->kode_kolam,
            'nama_kolam' => is_string($this->nama_kolam) ? trim($this->nama_kolam) : $this->nama_kolam,
            'jenis_kolam' => is_string($this->jenis_kolam) ? strtolower(trim($this->jenis_kolam)) : $this->jenis_kolam,
            'status' => is_string($this->status) && trim($this->status) !== '' ? strtolower(trim($this->status)) : 'kosong',
            'kapasitas_ikan' => $this->kapasitas_ikan ?? 0,
        ]);
    }

    public function rules(): array
    {
        return [
            'id_lokasi' => ['required', 'integer', 'min:1'],
            'kode_kolam' => ['required', 'string', 'min:2', 'max:30'],
            'nama_kolam' => ['required', 'string', 'min:2', 'max:80'],
            'jenis_kolam' => ['required', 'string', Rule::in(['terpal', 'beton', 'tanah', 'bioflok'])],
            'luas_m2' => ['required', 'numeric', 'gt:0'],
            'kapasitas_ikan' => ['nullable', 'integer', 'min:0'],
            'status' => ['nullable', 'string', Rule::in(['kosong', 'aktif', 'perawatan'])],
        ];
    }

    public function messages(): array
    {
        return [
            'id_lokasi.required' => 'Lokasi budidaya wajib dipilih',
            'id_lokasi.integer' => 'ID lokasi tidak valid',
            'kode_kolam.required' => 'Kode kolam wajib diisi',
            'kode_kolam.min' => 'Kode kolam minimal 2 karakter',
            'kode_kolam.max' => 'Kode kolam maksimal 30 karakter',
            'nama_kolam.required' => 'Nama kolam wajib diisi',
            'nama_kolam.min' => 'Nama kolam minimal 2 karakter',
            'nama_kolam.max' => 'Nama kolam maksimal 80 karakter',
            'jenis_kolam.required' => 'Jenis kolam wajib dipilih',
            'jenis_kolam.in' => 'Jenis kolam harus salah satu dari: terpal, beton, tanah, bioflok',
            'luas_m2.required' => 'Luas kolam wajib diisi',
            'luas_m2.numeric' => 'Luas kolam harus berupa angka',
            'luas_m2.gt' => 'Luas kolam harus lebih besar dari 0',
            'kapasitas_ikan.integer' => 'Kapasitas ikan harus bilangan bulat',
            'kapasitas_ikan.min' => 'Kapasitas ikan minimal 0',
            'status.in' => 'Status kolam harus salah satu dari: kosong, aktif, perawatan',
        ];
    }
}
