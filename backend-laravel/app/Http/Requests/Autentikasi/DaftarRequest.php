<?php

namespace App\Http\Requests\Autentikasi;

use Illuminate\Foundation\Http\FormRequest;

class DaftarRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $this->merge([
            'nama' => is_string($this->nama) ? trim($this->nama) : $this->nama,
            'email' => is_string($this->email) ? strtolower(trim($this->email)) : $this->email,
            'nomor_telepon' => is_string($this->nomor_telepon) && trim($this->nomor_telepon) !== ''
                ? trim($this->nomor_telepon)
                : null,
        ]);
    }

    public function rules(): array
    {
        return [
            'nama' => ['required', 'string', 'min:2', 'max:100'],
            'email' => ['required', 'string', 'email', 'max:120', 'unique:pengguna,email'],
            'kata_sandi' => ['required', 'string', 'min:6', 'max:100'],
            'nomor_telepon' => ['nullable', 'string', 'max:20'],
        ];
    }

    public function messages(): array
    {
        return [
            'nama.required' => 'Nama wajib diisi',
            'nama.min' => 'Nama minimal 2 karakter',
            'nama.max' => 'Nama maksimal 100 karakter',
            'email.required' => 'Email wajib diisi',
            'email.email' => 'Format email tidak valid',
            'email.max' => 'Email maksimal 120 karakter',
            'email.unique' => 'Email sudah digunakan',
            'kata_sandi.required' => 'Kata sandi wajib diisi',
            'kata_sandi.min' => 'Kata sandi minimal 6 karakter',
            'nomor_telepon.max' => 'Nomor telepon maksimal 20 karakter',
        ];
    }
}
