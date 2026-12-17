<?php

namespace App\Http\Requests\Budidaya;

use Illuminate\Foundation\Http\FormRequest;
use Illuminate\Validation\Rule;

class UbahStatusSiklusRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $this->merge([
            'status' => is_string($this->status) ? strtolower(trim($this->status)) : $this->status,
        ]);
    }

    public function rules(): array
    {
        return [
            'status' => ['required', 'string', Rule::in(['persiapan', 'aktif', 'ditutup'])],
            'tanggal_selesai' => ['nullable', 'date_format:Y-m-d'],
        ];
    }

    public function messages(): array
    {
        return [
            'status.required' => 'Status siklus wajib diisi',
            'status.in' => 'Status siklus hanya boleh diubah menjadi persiapan, aktif, atau ditutup (status dipanen hanya melalui pencatatan panen)',
            'tanggal_selesai.date_format' => 'Format tanggal selesai harus YYYY-MM-DD',
        ];
    }
}
