<?php

namespace App\Http\Requests\Budidaya;

use Illuminate\Foundation\Http\FormRequest;
use Illuminate\Validation\Rule;

class SimpanCatatanRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $this->merge([
            'judul' => is_string($this->judul) ? trim($this->judul) : $this->judul,
            'isi' => is_string($this->isi) ? trim($this->isi) : $this->isi,
            'kategori' => is_string($this->kategori) && trim($this->kategori) !== ''
                ? strtolower(trim($this->kategori))
                : 'umum',
            'id_kolam' => $this->id_kolam !== '' && $this->id_kolam !== null
                ? (int) $this->id_kolam
                : null,
            'uuid_perangkat' => is_string($this->uuid_perangkat) && trim($this->uuid_perangkat) !== ''
                ? trim($this->uuid_perangkat)
                : null,
        ]);
    }

    public function rules(): array
    {
        $idCatatan = $this->route('id_catatan');

        return [
            'id_kolam' => ['nullable', 'integer', 'min:1'],
            'judul' => ['required', 'string', 'min:2', 'max:150'],
            'isi' => ['required', 'string', 'min:2', 'max:5000'],
            'kategori' => [
                'nullable',
                'string',
                Rule::in(['umum', 'kualitas_air', 'pakan', 'kesehatan', 'panen', 'keuangan', 'lainnya']),
            ],
            'uuid_perangkat' => [
                'nullable',
                'string',
                'max:100',
                Rule::unique('catatan', 'uuid_perangkat')->ignore($idCatatan, 'id_catatan'),
            ],
        ];
    }

    public function messages(): array
    {
        return [
            'judul.required' => 'Judul catatan wajib diisi',
            'judul.min' => 'Judul catatan minimal 2 karakter',
            'judul.max' => 'Judul catatan maksimal 150 karakter',
            'isi.required' => 'Isi catatan wajib diisi',
            'isi.min' => 'Isi catatan minimal 2 karakter',
            'isi.max' => 'Isi catatan maksimal 5000 karakter',
            'kategori.in' => 'Kategori catatan tidak valid',
            'id_kolam.integer' => 'ID kolam tidak valid',
            'uuid_perangkat.unique' => 'UUID perangkat sudah digunakan pada catatan lain',
        ];
    }
}
