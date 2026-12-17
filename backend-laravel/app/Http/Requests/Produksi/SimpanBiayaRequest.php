<?php

namespace App\Http\Requests\Produksi;

use Illuminate\Foundation\Http\FormRequest;
use Illuminate\Validation\Rule;

class SimpanBiayaRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $this->merge([
            'kategori_biaya' => is_string($this->kategori_biaya) ? strtolower(trim($this->kategori_biaya)) : $this->kategori_biaya,
            'nama_item' => is_string($this->nama_item) ? trim($this->nama_item) : $this->nama_item,
            'jumlah' => $this->jumlah ?? 1,
            'satuan' => is_string($this->satuan) && trim($this->satuan) !== '' ? trim($this->satuan) : 'unit',
            'keterangan' => is_string($this->keterangan) && trim($this->keterangan) !== '' ? trim($this->keterangan) : null,
            'uuid_perangkat' => is_string($this->uuid_perangkat) && trim($this->uuid_perangkat) !== ''
                ? trim($this->uuid_perangkat)
                : null,
        ]);
    }

    public function rules(): array
    {
        $idBiaya = $this->route('id_biaya');

        return [
            'id_siklus' => ['required', 'integer', 'min:1'],
            'tanggal_biaya' => ['required', 'date_format:Y-m-d'],
            'kategori_biaya' => ['required', 'string', Rule::in(['benih', 'pakan', 'obat', 'pendukung', 'lainnya'])],
            'nama_item' => ['required', 'string', 'min:2', 'max:150'],
            'jumlah' => ['required', 'numeric', 'gt:0'],
            'satuan' => ['required', 'string', 'max:20'],
            'harga_satuan' => ['required', 'numeric', 'gt:0'],
            'keterangan' => ['nullable', 'string', 'max:255'],
            'uuid_perangkat' => [
                'nullable',
                'string',
                'max:100',
                Rule::unique('biaya_produksi', 'uuid_perangkat')->ignore($idBiaya, 'id_biaya'),
            ],
        ];
    }

    public function messages(): array
    {
        return [
            'id_siklus.required' => 'Siklus budidaya wajib dipilih',
            'tanggal_biaya.required' => 'Tanggal biaya wajib diisi',
            'tanggal_biaya.date_format' => 'Format tanggal biaya harus YYYY-MM-DD',
            'kategori_biaya.required' => 'Kategori biaya wajib dipilih',
            'kategori_biaya.in' => 'Kategori biaya harus salah satu dari: benih, pakan, obat, pendukung, lainnya',
            'nama_item.required' => 'Nama item wajib diisi',
            'nama_item.min' => 'Nama item minimal 2 karakter',
            'jumlah.required' => 'Jumlah wajib diisi',
            'jumlah.numeric' => 'Jumlah harus berupa angka',
            'jumlah.gt' => 'Jumlah harus lebih besar dari 0',
            'harga_satuan.required' => 'Harga satuan wajib diisi',
            'harga_satuan.numeric' => 'Harga satuan harus berupa angka',
            'harga_satuan.gt' => 'Harga satuan harus lebih besar dari 0',
            'uuid_perangkat.unique' => 'UUID perangkat sudah terdaftar untuk data biaya lain',
        ];
    }
}
