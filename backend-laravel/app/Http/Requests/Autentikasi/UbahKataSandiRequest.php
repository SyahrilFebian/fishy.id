<?php

namespace App\Http\Requests\Autentikasi;

use Illuminate\Foundation\Http\FormRequest;

class UbahKataSandiRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        if (!$this->has('kata_sandi_baru_confirmation') && $this->has('kata_sandi_konfirmasi')) {
            $this->merge([
                'kata_sandi_baru_confirmation' => $this->input('kata_sandi_konfirmasi'),
            ]);
        }
    }

    public function rules(): array
    {
        return [
            'kata_sandi_lama' => ['required', 'string'],
            'kata_sandi_baru' => ['required', 'string', 'min:6', 'max:100', 'confirmed'],
        ];
    }

    public function messages(): array
    {
        return [
            'kata_sandi_lama.required' => 'Kata sandi lama wajib diisi',
            'kata_sandi_baru.required' => 'Kata sandi baru wajib diisi',
            'kata_sandi_baru.min' => 'Kata sandi baru minimal 6 karakter',
            'kata_sandi_baru.max' => 'Kata sandi baru maksimal 100 karakter',
            'kata_sandi_baru.confirmed' => 'Konfirmasi kata sandi baru tidak cocok',
        ];
    }
}
