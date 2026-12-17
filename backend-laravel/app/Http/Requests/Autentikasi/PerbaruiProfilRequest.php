<?php

namespace App\Http\Requests\Autentikasi;

use Illuminate\Foundation\Http\FormRequest;

class PerbaruiProfilRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $this->merge([
            'nama' => is_string($this->nama) ? trim($this->nama) : $this->nama,
            'nomor_telepon' => is_string($this->nomor_telepon) && trim($this->nomor_telepon) !== ''
                ? trim($this->nomor_telepon)
                : null,
            'alamat' => is_string($this->alamat) && trim($this->alamat) !== ''
                ? trim($this->alamat)
                : null,
        ]);
    }

    public function rules(): array
    {
        return [
            'nama' => ['required', 'string', 'min:2', 'max:100'],
            'nomor_telepon' => ['nullable', 'string', 'max:20', 'regex:/^[0-9+\-\s()]{6,20}$/'],
            'alamat' => ['nullable', 'string', 'max:255'],
        ];
    }

    public function messages(): array
    {
        return [
            'nama.required' => 'Nama wajib diisi',
            'nama.min' => 'Nama minimal 2 karakter',
            'nama.max' => 'Nama maksimal 100 karakter',
            'nomor_telepon.max' => 'Nomor telepon maksimal 20 karakter',
            'nomor_telepon.regex' => 'Format nomor telepon tidak valid (6-20 digit/karakter telepon)',
            'alamat.max' => 'Alamat maksimal 255 karakter',
        ];
    }
}
