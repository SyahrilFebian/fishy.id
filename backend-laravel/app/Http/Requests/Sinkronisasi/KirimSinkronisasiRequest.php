<?php

namespace App\Http\Requests\Sinkronisasi;

use Illuminate\Foundation\Http\FormRequest;

class KirimSinkronisasiRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    public function rules(): array
    {
        return [
            'operasi' => ['required', 'array'],
            'operasi.*' => ['array'],
        ];
    }

    public function messages(): array
    {
        return [
            'operasi.required' => 'Daftar operasi sinkronisasi wajib diisi',
            'operasi.array' => 'operasi harus berupa array',
        ];
    }
}
