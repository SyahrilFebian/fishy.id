<?php

namespace App\Http\Requests\Produksi;

use Illuminate\Foundation\Http\FormRequest;
use Illuminate\Validation\Rule;

class SimpanPakanRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $waktu = is_string($this->waktu_pemberian) ? trim($this->waktu_pemberian) : $this->waktu_pemberian;
        if (is_string($waktu) && preg_match('/^([01]?\d|2[0-3]):([0-5]\d)$/', $waktu, $m)) {
            $waktu = str_pad($m[1], 2, '0', STR_PAD_LEFT) . ':' . $m[2] . ':00';
        }

        $this->merge([
            'waktu_pemberian' => $waktu,
            'jenis_pakan' => is_string($this->jenis_pakan) ? trim($this->jenis_pakan) : $this->jenis_pakan,
            'biaya_pakan' => $this->biaya_pakan ?? 0,
            'keterangan' => is_string($this->keterangan) && trim($this->keterangan) !== '' ? trim($this->keterangan) : null,
            'uuid_perangkat' => is_string($this->uuid_perangkat) && trim($this->uuid_perangkat) !== ''
                ? trim($this->uuid_perangkat)
                : null,
        ]);
    }

    public function rules(): array
    {
        $idPakan = $this->route('id_pemberian_pakan');

        return [
            'id_siklus' => ['required', 'integer', 'min:1'],
            'tanggal_pemberian' => ['required', 'date_format:Y-m-d'],
            'waktu_pemberian' => ['required', 'date_format:H:i:s'],
            'jenis_pakan' => ['required', 'string', 'min:2', 'max:100'],
            'jumlah_pakan_kg' => ['required', 'numeric', 'gt:0'],
            'biaya_pakan' => ['nullable', 'numeric', 'min:0'],
            'keterangan' => ['nullable', 'string', 'max:255'],
            'uuid_perangkat' => [
                'nullable',
                'string',
                'max:100',
                Rule::unique('pemberian_pakan', 'uuid_perangkat')->ignore($idPakan, 'id_pemberian_pakan'),
            ],
        ];
    }

    public function messages(): array
    {
        return [
            'id_siklus.required' => 'Siklus budidaya wajib dipilih',
            'tanggal_pemberian.required' => 'Tanggal pemberian pakan wajib diisi',
            'tanggal_pemberian.date_format' => 'Format tanggal pemberian harus YYYY-MM-DD',
            'waktu_pemberian.required' => 'Waktu pemberian pakan wajib diisi',
            'waktu_pemberian.date_format' => 'Format waktu pemberian harus HH:mm:ss atau HH:mm',
            'jenis_pakan.required' => 'Jenis pakan wajib diisi',
            'jenis_pakan.min' => 'Jenis pakan minimal 2 karakter',
            'jumlah_pakan_kg.required' => 'Jumlah pakan (kg) wajib diisi',
            'jumlah_pakan_kg.numeric' => 'Jumlah pakan harus berupa angka',
            'jumlah_pakan_kg.gt' => 'Jumlah pakan harus lebih besar dari 0 kg',
            'biaya_pakan.numeric' => 'Biaya pakan harus berupa angka',
            'biaya_pakan.min' => 'Biaya pakan minimal 0',
            'uuid_perangkat.unique' => 'UUID perangkat sudah terdaftar untuk catatan pakan lain',
        ];
    }
}
