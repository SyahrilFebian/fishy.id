<?php

namespace App\Http\Requests\Budidaya;

use Illuminate\Foundation\Http\FormRequest;

class SimpanLokasiRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $this->merge([
            'nama_lokasi' => is_string($this->nama_lokasi) ? trim($this->nama_lokasi) : $this->nama_lokasi,
            'alamat' => is_string($this->alamat) && trim($this->alamat) !== '' ? trim($this->alamat) : null,
            'keterangan' => is_string($this->keterangan) && trim($this->keterangan) !== '' ? trim($this->keterangan) : null,
        ]);
    }

    public function rules(): array
    {
        return [
            'nama_lokasi' => ['required', 'string', 'min:2', 'max:100'],
            'alamat' => ['nullable', 'string'],
            'keterangan' => ['nullable', 'string'],
        ];
    }

    public function messages(): array
    {
        return [
            'nama_lokasi.required' => 'Nama lokasi budidaya wajib diisi',
            'nama_lokasi.min' => 'Nama lokasi minimal 2 karakter',
            'nama_lokasi.max' => 'Nama lokasi maksimal 100 karakter',
        ];
    }
}
