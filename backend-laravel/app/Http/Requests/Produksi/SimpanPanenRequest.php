<?php

namespace App\Http\Requests\Produksi;

use Illuminate\Foundation\Http\FormRequest;
use Illuminate\Validation\Rule;

class SimpanPanenRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $this->merge([
            'nama_pembeli' => is_string($this->nama_pembeli) && trim($this->nama_pembeli) !== ''
                ? trim($this->nama_pembeli)
                : null,
            'keterangan' => is_string($this->keterangan) && trim($this->keterangan) !== ''
                ? trim($this->keterangan)
                : null,
            'uuid_perangkat' => is_string($this->uuid_perangkat) && trim($this->uuid_perangkat) !== ''
                ? trim($this->uuid_perangkat)
                : null,
        ]);
    }

    public function rules(): array
    {
        $idPanen = $this->route('id_panen');
        $wajibSiklus = $this->isMethod('post') ? 'required' : 'sometimes';

        return [
            'id_siklus' => [$wajibSiklus, 'integer', 'min:1'],
            'tanggal_panen' => ['required', 'date_format:Y-m-d'],
            'jumlah_ikan' => ['required', 'integer', 'min:1'],
            'total_berat_kg' => ['required', 'numeric', 'gt:0'],
            'harga_per_kg' => ['required', 'numeric', 'gt:0'],
            'nama_pembeli' => ['nullable', 'string', 'max:120'],
            'keterangan' => ['nullable', 'string', 'max:255'],
            'uuid_perangkat' => [
                'nullable',
                'string',
                'max:100',
                Rule::unique('panen', 'uuid_perangkat')->ignore($idPanen, 'id_panen'),
            ],
        ];
    }

    public function messages(): array
    {
        return [
            'id_siklus.required' => 'Siklus budidaya wajib dipilih',
            'tanggal_panen.required' => 'Tanggal panen wajib diisi',
            'tanggal_panen.date_format' => 'Format tanggal panen harus YYYY-MM-DD',
            'jumlah_ikan.required' => 'Jumlah ikan panen wajib diisi',
            'jumlah_ikan.integer' => 'Jumlah ikan panen harus bilangan bulat',
            'jumlah_ikan.min' => 'Jumlah ikan panen minimal 1 ekor',
            'total_berat_kg.required' => 'Total berat panen (kg) wajib diisi',
            'total_berat_kg.numeric' => 'Total berat panen harus berupa angka',
            'total_berat_kg.gt' => 'Total berat panen harus lebih besar dari 0 kg',
            'harga_per_kg.required' => 'Harga per kilogram wajib diisi',
            'harga_per_kg.numeric' => 'Harga per kilogram harus berupa angka',
            'harga_per_kg.gt' => 'Harga per kilogram harus lebih besar dari 0',
            'uuid_perangkat.unique' => 'UUID perangkat sudah digunakan untuk pencatatan panen lain',
        ];
    }
}
