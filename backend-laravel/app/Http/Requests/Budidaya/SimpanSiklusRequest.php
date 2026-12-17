<?php

namespace App\Http\Requests\Budidaya;

use Illuminate\Foundation\Http\FormRequest;
use Illuminate\Validation\Rule;

class SimpanSiklusRequest extends FormRequest
{
    public function authorize(): bool
    {
        return true;
    }

    protected function prepareForValidation(): void
    {
        $this->merge([
            'kode_siklus' => is_string($this->kode_siklus) ? strtoupper(trim($this->kode_siklus)) : $this->kode_siklus,
            'nama_siklus' => is_string($this->nama_siklus) ? trim($this->nama_siklus) : $this->nama_siklus,
            'jenis_ikan' => is_string($this->jenis_ikan) && trim($this->jenis_ikan) !== ''
                ? trim($this->jenis_ikan)
                : null,
            'berat_benih_awal_kg' => $this->berat_benih_awal_kg ?? 0,
            'kondisi_kolam' => is_string($this->kondisi_kolam) && trim($this->kondisi_kolam) !== ''
                ? trim($this->kondisi_kolam)
                : null,
            'status' => is_string($this->status) && trim($this->status) !== ''
                ? strtolower(trim($this->status))
                : 'aktif',
        ]);
    }

    public function rules(): array
    {
        return [
            'id_kolam' => ['required', 'integer', 'min:1'],
            'kode_siklus' => ['required', 'string', 'min:2', 'max:50'],
            'nama_siklus' => ['required', 'string', 'min:2', 'max:120'],
            'jenis_ikan' => ['nullable', 'string', 'max:80'],
            'tanggal_mulai' => ['required', 'date_format:Y-m-d'],
            'tanggal_selesai' => ['nullable', 'date_format:Y-m-d', 'after_or_equal:tanggal_mulai'],
            'jumlah_tebar_awal' => ['required', 'integer', 'min:1'],
            'berat_benih_awal_kg' => ['nullable', 'numeric', 'min:0'],
            'target_umur_panen_bulan' => ['required', 'integer', 'min:1', 'max:36'],
            'kondisi_kolam' => ['nullable', 'string'],
            'status' => ['required', 'string', Rule::in(['persiapan', 'aktif', 'ditutup'])],
        ];
    }

    public function messages(): array
    {
        return [
            'id_kolam.required' => 'Kolam wajib dipilih',
            'kode_siklus.required' => 'Kode siklus wajib diisi',
            'kode_siklus.min' => 'Kode siklus minimal 2 karakter',
            'nama_siklus.required' => 'Nama siklus wajib diisi',
            'nama_siklus.min' => 'Nama siklus minimal 2 karakter',
            'tanggal_mulai.required' => 'Tanggal mulai budidaya wajib diisi',
            'tanggal_mulai.date_format' => 'Format tanggal mulai harus YYYY-MM-DD',
            'tanggal_selesai.date_format' => 'Format tanggal selesai harus YYYY-MM-DD',
            'tanggal_selesai.after_or_equal' => 'Tanggal selesai tidak boleh lebih awal dari tanggal mulai',
            'jumlah_tebar_awal.required' => 'Jumlah tebar awal wajib diisi',
            'jumlah_tebar_awal.integer' => 'Jumlah tebar awal harus bilangan bulat',
            'jumlah_tebar_awal.min' => 'Jumlah tebar awal minimal 1 ekor',
            'berat_benih_awal_kg.numeric' => 'Berat benih awal harus berupa angka',
            'berat_benih_awal_kg.min' => 'Berat benih awal minimal 0 kg',
            'target_umur_panen_bulan.required' => 'Target umur panen (bulan) wajib diisi',
            'target_umur_panen_bulan.integer' => 'Target umur panen harus bilangan bulat',
            'target_umur_panen_bulan.min' => 'Target umur panen minimal 1 bulan',
            'target_umur_panen_bulan.max' => 'Target umur panen maksimal 36 bulan',
            'status.in' => 'Status siklus hanya boleh persiapan, aktif, atau ditutup (status dipanen hanya melalui pencatatan panen)',
        ];
    }
}
