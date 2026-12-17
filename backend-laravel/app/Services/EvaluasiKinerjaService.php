<?php

namespace App\Services;

use App\Models\BiayaProduksi;
use App\Models\Catatan;
use App\Models\Kolam;
use App\Models\LokasiBudidaya;
use App\Models\Panen;
use App\Models\PemberianPakan;
use App\Models\SiklusBudidaya;
use Illuminate\Http\Request;

/**
 * Layanan perhitungan metrik evaluasi kinerja budidaya per siklus, per kolam, dan agregat.
 * Sumber utama pengeluaran hanya dari tabel biaya_produksi (biaya_pakan pada pemberian_pakan tidak dijumlahkan ulang).
 */
class EvaluasiKinerjaService
{
    public function bulatkan2(float|int|string|null $nilai): float
    {
        return round((float) ($nilai ?? 0), 2);
    }

    /**
     * Menghitung HPP/kg, FCR, keuntungan, dan catatan ketersediaan metrik.
     */
    public function hitungMetrikKeuangan(
        float $totalBiaya,
        float $totalPakanKg,
        float $totalBeratPanenKg,
        float $totalPendapatan
    ): array {
        $totalBiaya = $this->bulatkan2($totalBiaya);
        $totalPakanKg = $this->bulatkan2($totalPakanKg);
        $totalBeratPanenKg = $this->bulatkan2($totalBeratPanenKg);
        $totalPendapatan = $this->bulatkan2($totalPendapatan);
        $keuntungan = $this->bulatkan2($totalPendapatan - $totalBiaya);

        $hppPerKg = $totalBeratPanenKg > 0
            ? $this->bulatkan2($totalBiaya / $totalBeratPanenKg)
            : null;

        $estimasiFcr = ($totalPakanKg > 0 && $totalBeratPanenKg > 0)
            ? $this->bulatkan2($totalPakanKg / $totalBeratPanenKg)
            : null;

        $catatan = [];
        if ($hppPerKg === null) {
            $catatan[] = 'HPP per kg belum dapat dihitung karena data berat panen belum tersedia.';
        }
        if ($estimasiFcr === null) {
            $catatan[] = 'FCR belum dapat dihitung karena data penggunaan pakan dan berat panen belum lengkap.';
        }

        return [
            'total_biaya_produksi' => $totalBiaya,
            'total_penggunaan_pakan_kg' => $totalPakanKg,
            'total_berat_panen_kg' => $totalBeratPanenKg,
            'total_pendapatan' => $totalPendapatan,
            'keuntungan' => $keuntungan,
            'hpp_per_kg' => $hppPerKg,
            'estimasi_fcr' => $estimasiFcr,
            'hpp_tersedia' => $hppPerKg !== null,
            'fcr_tersedia' => $estimasiFcr !== null,
            'catatan_metrik' => $catatan,
        ];
    }

    /**
     * Mengambil kinerja per siklus budidaya sesuai filter lokasi, kolam, siklus, dan rentang tanggal.
     */
    public function kinerjaSiklus(int $idPengguna, Request $request, ?array $daftarIdSiklus = null): array
    {
        $idLokasi = $request->query('id_lokasi');
        $idKolam = $request->query('id_kolam');
        $idSiklus = $request->query('id_siklus');
        $tanggalMulai = trim((string) $request->query('tanggal_mulai', ''));
        $tanggalSelesai = trim((string) $request->query('tanggal_selesai', ''));
        $kategoriBiaya = trim((string) $request->query('kategori_biaya', ''));

        $query = SiklusBudidaya::query()
            ->with(['kolam.lokasiBudidaya', 'panen'])
            ->whereHas('kolam.lokasiBudidaya', function ($q) use ($idPengguna) {
                $q->where('id_pengguna', $idPengguna);
            });

        if ($idLokasi !== null && $idLokasi !== '') {
            $query->whereHas('kolam', fn ($q) => $q->where('id_lokasi', (int) $idLokasi));
        }

        if ($idKolam !== null && $idKolam !== '') {
            $query->where('id_kolam', (int) $idKolam);
        }

        if ($idSiklus !== null && $idSiklus !== '') {
            $query->where('id_siklus', (int) $idSiklus);
        }

        if ($daftarIdSiklus !== null && count($daftarIdSiklus) > 0) {
            $query->whereIn('id_siklus', $daftarIdSiklus);
        } elseif ($idSiklus === null || $idSiklus === '') {
            if (!$request->boolean('sertakan_ditutup')) {
                $query->where('status', '!=', 'ditutup');
            }
        }

        $siklusList = $query->orderByDesc('id_siklus')->get();
        if ($siklusList->isEmpty()) {
            return [];
        }

        $ids = $siklusList->pluck('id_siklus')->all();

        // Agregasi biaya_produksi (sumber utama pengeluaran)
        $biayaQuery = BiayaProduksi::query()
            ->selectRaw('id_siklus, COALESCE(SUM(total_biaya), 0) AS total_biaya')
            ->whereIn('id_siklus', $ids);
        if ($kategoriBiaya !== '') {
            $biayaQuery->where('kategori_biaya', strtolower($kategoriBiaya));
        }
        if ($tanggalMulai !== '') {
            $biayaQuery->where('tanggal_biaya', '>=', $tanggalMulai);
        }
        if ($tanggalSelesai !== '') {
            $biayaQuery->where('tanggal_biaya', '<=', $tanggalSelesai);
        }
        $biayaPerSiklus = $biayaQuery->groupBy('id_siklus')->pluck('total_biaya', 'id_siklus');

        // Agregasi pemberian_pakan
        $pakanQuery = PemberianPakan::query()
            ->selectRaw('id_siklus, COALESCE(SUM(jumlah_pakan_kg), 0) AS total_pakan_kg')
            ->whereIn('id_siklus', $ids);
        if ($tanggalMulai !== '') {
            $pakanQuery->where('tanggal_pemberian', '>=', $tanggalMulai);
        }
        if ($tanggalSelesai !== '') {
            $pakanQuery->where('tanggal_pemberian', '<=', $tanggalSelesai);
        }
        $pakanPerSiklus = $pakanQuery->groupBy('id_siklus')->pluck('total_pakan_kg', 'id_siklus');

        // Agregasi panen
        $panenQuery = Panen::query()
            ->selectRaw('id_siklus, COALESCE(SUM(total_berat_kg), 0) AS total_berat_kg, COALESCE(SUM(jumlah_ikan), 0) AS total_ikan, COALESCE(SUM(total_pendapatan), 0) AS total_pendapatan')
            ->whereIn('id_siklus', $ids);
        if ($tanggalMulai !== '') {
            $panenQuery->where('tanggal_panen', '>=', $tanggalMulai);
        }
        if ($tanggalSelesai !== '') {
            $panenQuery->where('tanggal_panen', '<=', $tanggalSelesai);
        }
        $panenPerSiklus = $panenQuery->groupBy('id_siklus')->get()->keyBy('id_siklus');

        $hasil = [];
        foreach ($siklusList as $siklus) {
            $id = $siklus->id_siklus;
            $panenAgg = $panenPerSiklus->get($id);

            $metrik = $this->hitungMetrikKeuangan(
                (float) ($biayaPerSiklus->get($id) ?? 0),
                (float) ($pakanPerSiklus->get($id) ?? 0),
                (float) ($panenAgg->total_berat_kg ?? 0),
                (float) ($panenAgg->total_pendapatan ?? 0)
            );

            $hasil[] = array_merge([
                'id_siklus' => $id,
                'kode_siklus' => $siklus->kode_siklus,
                'nama_siklus' => $siklus->nama_siklus,
                'tanggal_mulai' => $siklus->tanggal_mulai?->format('Y-m-d'),
                'tanggal_selesai' => $siklus->tanggal_selesai?->format('Y-m-d'),
                'target_umur_panen_bulan' => (int) $siklus->target_umur_panen_bulan,
                'tanggal_estimasi_panen' => $siklus->tanggal_estimasi_panen,
                'umur_budidaya_hari' => $siklus->umur_budidaya_hari,
                'status' => $siklus->status,
                'jumlah_tebar_awal' => (int) $siklus->jumlah_tebar_awal,
                'jumlah_ikan_panen' => (int) ($panenAgg->total_ikan ?? 0),
                'id_kolam' => $siklus->id_kolam,
                'kode_kolam' => $siklus->kolam?->kode_kolam,
                'nama_kolam' => $siklus->kolam?->nama_kolam,
                'id_lokasi' => $siklus->kolam?->id_lokasi,
                'nama_lokasi' => $siklus->kolam?->lokasiBudidaya?->nama_lokasi,
            ], $metrik);
        }

        return $hasil;
    }

    /**
     * Ringkasan kinerja setiap kolam berdasarkan siklus-siklus pada kolam tersebut.
     */
    public function kinerjaPerKolam(int $idPengguna, Request $request, array $kinerjaSiklus): array
    {
        $idLokasi = $request->query('id_lokasi');
        $idKolam = $request->query('id_kolam');

        $kolamQuery = Kolam::query()
            ->with('lokasiBudidaya')
            ->whereHas('lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna));

        if ($idLokasi !== null && $idLokasi !== '') {
            $kolamQuery->where('id_lokasi', (int) $idLokasi);
        }
        if ($idKolam !== null && $idKolam !== '') {
            $kolamQuery->where('id_kolam', (int) $idKolam);
        }

        $kolamList = $kolamQuery->orderBy('id_kolam')->get();
        $kelompokSiklus = collect($kinerjaSiklus)->groupBy('id_kolam');

        $hasil = [];
        foreach ($kolamList as $kolam) {
            $siklusKolam = $kelompokSiklus->get($kolam->id_kolam, collect());
            $siklusAktif = $siklusKolam->firstWhere('status', 'aktif');

            $metrik = $this->hitungMetrikKeuangan(
                (float) $siklusKolam->sum('total_biaya_produksi'),
                (float) $siklusKolam->sum('total_penggunaan_pakan_kg'),
                (float) $siklusKolam->sum('total_berat_panen_kg'),
                (float) $siklusKolam->sum('total_pendapatan')
            );

            $hasil[] = array_merge([
                'id_kolam' => $kolam->id_kolam,
                'kode_kolam' => $kolam->kode_kolam,
                'nama_kolam' => $kolam->nama_kolam,
                'id_lokasi' => $kolam->id_lokasi,
                'nama_lokasi' => $kolam->lokasiBudidaya?->nama_lokasi,
                'status_kolam' => $kolam->status,
                'jumlah_siklus' => $siklusKolam->count(),
                'kode_siklus_aktif' => $siklusAktif['kode_siklus'] ?? null,
                'tanggal_estimasi_panen' => $siklusAktif['tanggal_estimasi_panen'] ?? null,
            ], $metrik);
        }

        return $hasil;
    }

    /**
     * Rincian total biaya produksi per kategori berdasarkan filter cakupan.
     */
    public function rincianBiayaPerKategori(int $idPengguna, Request $request): array
    {
        $query = BiayaProduksi::query()
            ->selectRaw('kategori_biaya, COALESCE(SUM(total_biaya), 0) AS total_biaya')
            ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna));

        if ($request->filled('id_lokasi')) {
            $idLokasi = (int) $request->query('id_lokasi');
            $query->whereHas('siklusBudidaya.kolam', fn ($q) => $q->where('id_lokasi', $idLokasi));
        }
        if ($request->filled('id_kolam')) {
            $idKolam = (int) $request->query('id_kolam');
            $query->whereHas('siklusBudidaya', fn ($q) => $q->where('id_kolam', $idKolam));
        }
        if ($request->filled('id_siklus')) {
            $query->where('id_siklus', (int) $request->query('id_siklus'));
        } elseif (!$request->boolean('sertakan_ditutup')) {
            $query->whereHas('siklusBudidaya', fn ($q) => $q->where('status', '!=', 'ditutup'));
        }
        if ($request->filled('kategori_biaya')) {
            $query->where('kategori_biaya', strtolower((string) $request->query('kategori_biaya')));
        }
        if ($request->filled('tanggal_mulai')) {
            $query->where('tanggal_biaya', '>=', (string) $request->query('tanggal_mulai'));
        }
        if ($request->filled('tanggal_selesai')) {
            $query->where('tanggal_biaya', '<=', (string) $request->query('tanggal_selesai'));
        }

        return $query->groupBy('kategori_biaya')
            ->orderByDesc('total_biaya')
            ->get()
            ->map(fn ($row) => [
                'kategori_biaya' => $row->kategori_biaya,
                'total_biaya' => $this->bulatkan2($row->total_biaya),
            ])
            ->values()
            ->all();
    }

    /**
     * Hitung jumlah lokasi, kolam, siklus aktif, dan siklus dipanen sesuai cakupan.
     */
    public function hitungJumlahEntitas(int $idPengguna, Request $request): array
    {
        $totalLokasi = LokasiBudidaya::where('id_pengguna', $idPengguna)->count();

        $kolamQuery = Kolam::whereHas('lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna));
        if ($request->filled('id_lokasi')) {
            $kolamQuery->where('id_lokasi', (int) $request->query('id_lokasi'));
        }
        if ($request->filled('id_kolam')) {
            $kolamQuery->where('id_kolam', (int) $request->query('id_kolam'));
        }
        $totalKolam = $kolamQuery->count();

        $siklusBase = SiklusBudidaya::whereHas('kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna));
        if ($request->filled('id_lokasi')) {
            $idLokasi = (int) $request->query('id_lokasi');
            $siklusBase->whereHas('kolam', fn ($q) => $q->where('id_lokasi', $idLokasi));
        }
        if ($request->filled('id_kolam')) {
            $siklusBase->where('id_kolam', (int) $request->query('id_kolam'));
        }
        if ($request->filled('id_siklus')) {
            $siklusBase->where('id_siklus', (int) $request->query('id_siklus'));
        }

        $jumlahSiklusAktif = (clone $siklusBase)->where('status', 'aktif')->count();
        $jumlahSiklusDipanen = (clone $siklusBase)->where('status', 'dipanen')->count();

        return [
            'total_lokasi' => $totalLokasi,
            'total_kolam' => $totalKolam,
            'jumlah_siklus_aktif' => $jumlahSiklusAktif,
            'jumlah_siklus_dipanen' => $jumlahSiklusDipanen,
        ];
    }

    /**
     * Mengambil log aktivitas terbaru lintas modul (kolam, siklus, pakan, biaya, panen, catatan) milik pengguna.
     */
    public function aktivitasTerkini(int $idPengguna, Request $request, int $limit = 12): array
    {
        $idLokasi = $request->filled('id_lokasi') ? (int) $request->query('id_lokasi') : null;
        $idKolam = $request->filled('id_kolam') ? (int) $request->query('id_kolam') : null;
        $idSiklus = $request->filled('id_siklus') ? (int) $request->query('id_siklus') : null;

        $items = [];

        $kolamQuery = Kolam::with('lokasiBudidaya')
            ->whereHas('lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna));
        if ($idLokasi !== null) {
            $kolamQuery->where('id_lokasi', $idLokasi);
        }
        if ($idKolam !== null) {
            $kolamQuery->where('id_kolam', $idKolam);
        }
        foreach ($kolamQuery->orderByDesc('diperbarui_pada')->orderByDesc('id_kolam')->limit(5)->get() as $kolam) {
            $ts = $kolam->diperbarui_pada ?? $kolam->dibuat_pada;
            $items[] = [
                'tipe' => 'kolam',
                'judul' => 'Kolam ' . $kolam->nama_kolam,
                'deskripsi' => sprintf('%s • %s m² • Status %s', ucfirst($kolam->jenis_kolam), rtrim(rtrim(number_format((float) $kolam->luas_m2, 2, '.', ''), '0'), '.'), $kolam->status),
                'waktu' => $ts?->toIso8601String(),
                'nama_kolam' => $kolam->nama_kolam,
                'referensi_id' => $kolam->id_kolam,
                '_sort' => ($ts?->getTimestamp() ?? 0) * 1000000 + $kolam->id_kolam,
            ];
        }

        $siklusQuery = SiklusBudidaya::with('kolam')
            ->whereHas('kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna));
        if ($idLokasi !== null) {
            $siklusQuery->whereHas('kolam', fn ($q) => $q->where('id_lokasi', $idLokasi));
        }
        if ($idKolam !== null) {
            $siklusQuery->where('id_kolam', $idKolam);
        }
        if ($idSiklus !== null) {
            $siklusQuery->where('id_siklus', $idSiklus);
        }
        foreach ($siklusQuery->orderByDesc('diperbarui_pada')->orderByDesc('id_siklus')->limit(5)->get() as $siklus) {
            $ts = $siklus->diperbarui_pada ?? $siklus->dibuat_pada;
            $items[] = [
                'tipe' => 'siklus',
                'judul' => 'Siklus ' . $siklus->nama_siklus,
                'deskripsi' => sprintf('Status %s • Tebar %d ekor', $siklus->status, (int) $siklus->jumlah_tebar_awal),
                'waktu' => $ts?->toIso8601String(),
                'nama_kolam' => $siklus->kolam?->nama_kolam,
                'referensi_id' => $siklus->id_siklus,
                '_sort' => ($ts?->getTimestamp() ?? 0) * 1000000 + $siklus->id_siklus,
            ];
        }

        $pakanQuery = PemberianPakan::with('siklusBudidaya.kolam')
            ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna));
        if ($idLokasi !== null) {
            $pakanQuery->whereHas('siklusBudidaya.kolam', fn ($q) => $q->where('id_lokasi', $idLokasi));
        }
        if ($idKolam !== null) {
            $pakanQuery->whereHas('siklusBudidaya', fn ($q) => $q->where('id_kolam', $idKolam));
        }
        if ($idSiklus !== null) {
            $pakanQuery->where('id_siklus', $idSiklus);
        }
        foreach ($pakanQuery->orderByDesc('dibuat_pada')->orderByDesc('id_pemberian_pakan')->limit(5)->get() as $pakan) {
            $ts = $pakan->diperbarui_pada ?? $pakan->dibuat_pada;
            $kolamNama = $pakan->siklusBudidaya?->kolam?->nama_kolam ?? '-';
            $items[] = [
                'tipe' => 'pakan',
                'judul' => 'Pakan ' . $pakan->jenis_pakan,
                'deskripsi' => sprintf('%s kg • %s (%s)', number_format((float) $pakan->jumlah_pakan_kg, 2, '.', ''), $kolamNama, $pakan->tanggal_pemberian?->format('Y-m-d')),
                'waktu' => $ts?->toIso8601String(),
                'nama_kolam' => $kolamNama,
                'referensi_id' => $pakan->id_pemberian_pakan,
                '_sort' => ($ts?->getTimestamp() ?? 0) * 1000000 + $pakan->id_pemberian_pakan,
            ];
        }

        $biayaQuery = BiayaProduksi::with('siklusBudidaya.kolam')
            ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna));
        if ($idLokasi !== null) {
            $biayaQuery->whereHas('siklusBudidaya.kolam', fn ($q) => $q->where('id_lokasi', $idLokasi));
        }
        if ($idKolam !== null) {
            $biayaQuery->whereHas('siklusBudidaya', fn ($q) => $q->where('id_kolam', $idKolam));
        }
        if ($idSiklus !== null) {
            $biayaQuery->where('id_siklus', $idSiklus);
        }
        foreach ($biayaQuery->orderByDesc('dibuat_pada')->orderByDesc('id_biaya')->limit(5)->get() as $biaya) {
            $ts = $biaya->diperbarui_pada ?? $biaya->dibuat_pada;
            $kolamNama = $biaya->siklusBudidaya?->kolam?->nama_kolam ?? '-';
            $items[] = [
                'tipe' => 'biaya',
                'judul' => 'Biaya ' . $biaya->nama_item,
                'deskripsi' => sprintf('%s • Rp %s (%s)', ucfirst($biaya->kategori_biaya), number_format((float) $biaya->total_biaya, 0, ',', '.'), $kolamNama),
                'waktu' => $ts?->toIso8601String(),
                'nama_kolam' => $kolamNama,
                'referensi_id' => $biaya->id_biaya,
                '_sort' => ($ts?->getTimestamp() ?? 0) * 1000000 + $biaya->id_biaya,
            ];
        }

        $panenQuery = Panen::with('siklusBudidaya.kolam')
            ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna));
        if ($idLokasi !== null) {
            $panenQuery->whereHas('siklusBudidaya.kolam', fn ($q) => $q->where('id_lokasi', $idLokasi));
        }
        if ($idKolam !== null) {
            $panenQuery->whereHas('siklusBudidaya', fn ($q) => $q->where('id_kolam', $idKolam));
        }
        if ($idSiklus !== null) {
            $panenQuery->where('id_siklus', $idSiklus);
        }
        foreach ($panenQuery->orderByDesc('dibuat_pada')->orderByDesc('id_panen')->limit(5)->get() as $panen) {
            $ts = $panen->diperbarui_pada ?? $panen->dibuat_pada;
            $kolamNama = $panen->siklusBudidaya?->kolam?->nama_kolam ?? '-';
            $items[] = [
                'tipe' => 'panen',
                'judul' => 'Panen ' . $kolamNama,
                'deskripsi' => sprintf('%s kg • Rp %s', number_format((float) $panen->total_berat_kg, 2, '.', ''), number_format((float) $panen->total_pendapatan, 0, ',', '.')),
                'waktu' => $ts?->toIso8601String(),
                'nama_kolam' => $kolamNama,
                'referensi_id' => $panen->id_panen,
                '_sort' => ($ts?->getTimestamp() ?? 0) * 1000000 + $panen->id_panen,
            ];
        }

        $catatanQuery = Catatan::with('kolam')->where('id_pengguna', $idPengguna);
        if ($idKolam !== null) {
            $catatanQuery->where('id_kolam', $idKolam);
        } elseif ($idLokasi !== null) {
            $catatanQuery->where(function ($q) use ($idLokasi) {
                $q->whereNull('id_kolam')
                    ->orWhereHas('kolam', fn ($kq) => $kq->where('id_lokasi', $idLokasi));
            });
        }
        foreach ($catatanQuery->orderByDesc('diperbarui_pada')->orderByDesc('id_catatan')->limit(5)->get() as $catatan) {
            $ts = $catatan->diperbarui_pada ?? $catatan->dibuat_pada;
            $items[] = [
                'tipe' => 'catatan',
                'judul' => $catatan->judul,
                'deskripsi' => sprintf('Catatan (%s) • %s', ucfirst(str_replace('_', ' ', $catatan->kategori ?? 'umum')), $catatan->kolam?->nama_kolam ?? 'Umum'),
                'waktu' => $ts?->toIso8601String(),
                'nama_kolam' => $catatan->kolam?->nama_kolam,
                'referensi_id' => $catatan->id_catatan,
                '_sort' => ($ts?->getTimestamp() ?? 0) * 1000000 + $catatan->id_catatan,
            ];
        }

        usort($items, fn (array $a, array $b) => $b['_sort'] <=> $a['_sort']);

        return collect($items)
            ->take($limit)
            ->map(function (array $row) {
                unset($row['_sort']);
                return $row;
            })
            ->values()
            ->all();
    }
}
