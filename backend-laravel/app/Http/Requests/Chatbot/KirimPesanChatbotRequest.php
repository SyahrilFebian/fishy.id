<?php

namespace App\Http\Requests\Chatbot;

use Illuminate\Foundation\Http\FormRequest;

class KirimPesanChatbotRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $this->merge([
            'pesan' => is_string($this->pesan) ? trim($this->pesan) : $this->pesan,
        ]);
    }

    public function rules(): array
    {
        return [
            'pesan' => ['required', 'string', 'min:1', 'max:1000'],
            'id_draf' => ['nullable', 'integer', 'min:1'],
        ];
    }

    public function messages(): array
    {
        return [
            'pesan.required' => 'Pesan tidak boleh kosong',
            'pesan.max' => 'Pesan maksimal 1000 karakter',
        ];
    }
}
