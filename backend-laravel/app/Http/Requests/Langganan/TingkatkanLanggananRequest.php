<?php

namespace App\Http\Requests\Langganan;

use Illuminate\Foundation\Http\FormRequest;
use Illuminate\Validation\Rule;

class TingkatkanLanggananRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $this->merge([
            'kode_paket' => is_string($this->kode_paket) && trim($this->kode_paket) !== ''
                ? strtolower(trim($this->kode_paket))
                : 'premium_bulanan',
        ]);
    }

    public function rules(): array
    {
        return [
            'kode_paket' => ['required', 'string', Rule::in(['premium_bulanan', 'premium_tahunan'])],
        ];
    }

    public function messages(): array
    {
        return [
            'kode_paket.required' => 'Kode paket wajib dipilih',
            'kode_paket.in' => 'Pilih kode paket premium_bulanan atau premium_tahunan',
        ];
    }
}
