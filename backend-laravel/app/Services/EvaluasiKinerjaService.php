<?php

namespace App\Services;

use Carbon\Carbon;
use Illuminate\Http\Request;
use Illuminate\Support\Collection;
use Illuminate\Support\Facades\DB;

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

    private function hitungTanggalEstimasiPanen(?string $tanggalMulai, int $targetUmurPanenBulan): ?string
    {
        if (!$tanggalMulai || !$targetUmurPanenBulan) {
            return null;
        }

        return Carbon::parse($tanggalMulai)
            ->addMonthsNoOverflow($targetUmurPanenBulan)
            ->format('Y-m-d');
    }

    private function hitungUmurBudidayaHari(?string $tanggalMulai, ?string $tanggalSelesai): int
    {
        if (!$tanggalMulai) {
            return 0;
        }

        $mulai = Carbon::parse($tanggalMulai)->startOfDay();
        $akhir = $tanggalSelesai
            ? Carbon::parse($tanggalSelesai)->startOfDay()
            : Carbon::today();

        if ($akhir->lt($mulai)) {
            return 0;
        }

        return $mulai->diffInDays($akhir);
    }

    /**
     * Mengambil daftar kolam milik pengguna sesuai filter lokasi dan kolam dalam satu query JOIN.
     */
    public function daftarKolamPengguna(int $idPengguna, Request $request): Collection
    {
        $idLokasi = $request->query('id_lokasi');
        $idKolam = $request->query('id_kolam');

        $query = DB::table('kolam AS k')
            ->join('lokasi_budidaya AS l', 'l.id_lokasi', '=', 'k.id_lokasi')
            ->where('l.id_pengguna', $idPengguna)
            ->select([
                'k.id_kolam',
                'k.kode_kolam',
                'k.nama_kolam',
                'k.id_lokasi',
                'k.status',
                'l.nama_lokasi',
            ]);

        if ($idLokasi !== null && $idLokasi !== '') {
            $query->where('k.id_lokasi', (int) $idLokasi);
        }
        if ($idKolam !== null && $idKolam !== '') {
            $query->where('k.id_kolam', (int) $idKolam);
        }

        return $query->orderBy('k.id_kolam')->get();
    }

    /**
     * Menghitung HPP/kg, keuntungan, dan catatan ketersediaan metrik HPP.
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

        $catatan = [];
        if ($hppPerKg === null) {
            $catatan[] = 'HPP per kg belum dapat dihitung karena data berat panen belum tersedia.';
        }

        return [
            'total_biaya_produksi' => $totalBiaya,
            'total_penggunaan_pakan_kg' => $totalPakanKg,
            'total_berat_panen_kg' => $totalBeratPanenKg,
            'total_pendapatan' => $totalPendapatan,
            'keuntungan' => $keuntungan,
            'hpp_per_kg' => $hppPerKg,
            'hpp_tersedia' => $hppPerKg !== null,
            'catatan_metrik' => $catatan,
        ];
    }

    /**
     * Menerapkan filter kepemilikan, lokasi, kolam, dan siklus pada query berbasiskan siklus_budidaya (`s`).
     */
    private function terapkanFilterScopeSiklus(
        $query,
        int $idPengguna,
        $idLokasi,
        $idKolam,
        $idSiklus,
        ?array $daftarIdSiklus,
        bool $sertakanDitutup
    ): void {
        $query->where('l.id_pengguna', $idPengguna);

        if ($idLokasi !== null && $idLokasi !== '') {
            $query->where('k.id_lokasi', (int) $idLokasi);
        }

        if ($idKolam !== null && $idKolam !== '') {
            $query->where('s.id_kolam', (int) $idKolam);
        }

        if ($idSiklus !== null && $idSiklus !== '') {
            $query->where('s.id_siklus', (int) $idSiklus);
        }

        if ($daftarIdSiklus !== null && count($daftarIdSiklus) > 0) {
            $query->whereIn('s.id_siklus', $daftarIdSiklus);
        } elseif (($idSiklus === null || $idSiklus === '') && !$sertakanDitutup) {
            $query->where('s.status', '!=', 'ditutup');
        }
    }

    /**
     * Membangun subquery agregat per siklus agar seluruh metrik dapat diambil dalam satu query SQL.
     */
    private function bangunSubqueryAgregatSiklus(
        string $tabel,
        string $kolomTanggal,
        string $selectAgregat,
        int $idPengguna,
        $idLokasi,
        $idKolam,
        $idSiklus,
        ?array $daftarIdSiklus,
        bool $sertakanDitutup,
        string $tanggalMulai,
        string $tanggalSelesai,
        string $kategoriBiaya = ''
    ) {
        $sub = DB::table("{$tabel} AS t")
            ->join('siklus_budidaya AS s', 's.id_siklus', '=', 't.id_siklus')
            ->join('kolam AS k', 'k.id_kolam', '=', 's.id_kolam')
            ->join('lokasi_budidaya AS l', 'l.id_lokasi', '=', 'k.id_lokasi')
            ->selectRaw("t.id_siklus, {$selectAgregat}");

        $this->terapkanFilterScopeSiklus(
            $sub,
            $idPengguna,
            $idLokasi,
            $idKolam,
            $idSiklus,
            $daftarIdSiklus,
            $sertakanDitutup
        );

        if ($kategoriBiaya !== '' && $tabel === 'biaya_produksi') {
            $sub->where('t.kategori_biaya', strtolower($kategoriBiaya));
        }

        if ($tanggalMulai !== '') {
            $sub->where("t.{$kolomTanggal}", '>=', $tanggalMulai);
        }

        if ($tanggalSelesai !== '') {
            $sub->where("t.{$kolomTanggal}", '<=', $tanggalSelesai);
        }

        return $sub->groupBy('t.id_siklus');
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
        $sertakanDitutup = $request->boolean('sertakan_ditutup');

        $biayaSub = $this->bangunSubqueryAgregatSiklus(
            'biaya_produksi',
            'tanggal_biaya',
            'COALESCE(SUM(t.total_biaya), 0) AS total_biaya',
            $idPengguna,
            $idLokasi,
            $idKolam,
            $idSiklus,
            $daftarIdSiklus,
            $sertakanDitutup,
            $tanggalMulai,
            $tanggalSelesai,
            $kategoriBiaya
        );

        $pakanSub = $this->bangunSubqueryAgregatSiklus(
            'pemberian_pakan',
            'tanggal_pemberian',
            'COALESCE(SUM(t.jumlah_pakan_kg), 0) AS total_pakan_kg',
            $idPengguna,
            $idLokasi,
            $idKolam,
            $idSiklus,
            $daftarIdSiklus,
            $sertakanDitutup,
            $tanggalMulai,
            $tanggalSelesai
        );

        $panenSub = $this->bangunSubqueryAgregatSiklus(
            'panen',
            'tanggal_panen',
            'COALESCE(SUM(t.total_berat_kg), 0) AS total_berat_kg, COALESCE(SUM(t.jumlah_ikan), 0) AS total_ikan, COALESCE(SUM(t.total_pendapatan), 0) AS total_pendapatan',
            $idPengguna,
            $idLokasi,
            $idKolam,
            $idSiklus,
            $daftarIdSiklus,
            $sertakanDitutup,
            $tanggalMulai,
            $tanggalSelesai
        );

        $query = DB::table('siklus_budidaya AS s')
            ->join('kolam AS k', 'k.id_kolam', '=', 's.id_kolam')
            ->join('lokasi_budidaya AS l', 'l.id_lokasi', '=', 'k.id_lokasi')
            ->leftJoinSub($biayaSub, 'bp', 'bp.id_siklus', '=', 's.id_siklus')
            ->leftJoinSub($pakanSub, 'pp', 'pp.id_siklus', '=', 's.id_siklus')
            ->leftJoinSub($panenSub, 'pn', 'pn.id_siklus', '=', 's.id_siklus')
            ->select([
                's.id_siklus',
                's.id_kolam',
                's.kode_siklus',
                's.nama_siklus',
                's.tanggal_mulai',
                's.tanggal_selesai',
                's.target_umur_panen_bulan',
                's.status',
                's.jumlah_tebar_awal',
                'k.kode_kolam',
                'k.nama_kolam',
                'k.id_lokasi',
                'l.nama_lokasi',
                DB::raw('COALESCE(bp.total_biaya, 0) AS total_biaya'),
                DB::raw('COALESCE(pp.total_pakan_kg, 0) AS total_pakan_kg'),
                DB::raw('COALESCE(pn.total_berat_kg, 0) AS total_berat_kg'),
                DB::raw('COALESCE(pn.total_ikan, 0) AS total_ikan'),
                DB::raw('COALESCE(pn.total_pendapatan, 0) AS total_pendapatan'),
            ]);

        $this->terapkanFilterScopeSiklus(
            $query,
            $idPengguna,
            $idLokasi,
            $idKolam,
            $idSiklus,
            $daftarIdSiklus,
            $sertakanDitutup
        );

        $siklusList = $query->orderByDesc('s.id_siklus')->get();
        if ($siklusList->isEmpty()) {
            return [];
        }

        $hasil = [];
        foreach ($siklusList as $siklus) {
            $id = (int) $siklus->id_siklus;
            $tanggalMulaiStr = $siklus->tanggal_mulai ? substr((string) $siklus->tanggal_mulai, 0, 10) : null;
            $tanggalSelesaiStr = $siklus->tanggal_selesai ? substr((string) $siklus->tanggal_selesai, 0, 10) : null;
            $targetBulan = (int) $siklus->target_umur_panen_bulan;

            $metrik = $this->hitungMetrikKeuangan(
                (float) $siklus->total_biaya,
                (float) $siklus->total_pakan_kg,
                (float) $siklus->total_berat_kg,
                (float) $siklus->total_pendapatan
            );

            $hasil[] = array_merge([
                'id_siklus' => $id,
                'kode_siklus' => $siklus->kode_siklus,
                'nama_siklus' => $siklus->nama_siklus,
                'tanggal_mulai' => $tanggalMulaiStr,
                'tanggal_selesai' => $tanggalSelesaiStr,
                'target_umur_panen_bulan' => $targetBulan,
                'tanggal_estimasi_panen' => $this->hitungTanggalEstimasiPanen($tanggalMulaiStr, $targetBulan),
                'umur_budidaya_hari' => $this->hitungUmurBudidayaHari($tanggalMulaiStr, $tanggalSelesaiStr),
                'status' => $siklus->status,
                'jumlah_tebar_awal' => (int) $siklus->jumlah_tebar_awal,
                'jumlah_ikan_panen' => (int) $siklus->total_ikan,
                'id_kolam' => (int) $siklus->id_kolam,
                'kode_kolam' => $siklus->kode_kolam,
                'nama_kolam' => $siklus->nama_kolam,
                'id_lokasi' => (int) $siklus->id_lokasi,
                'nama_lokasi' => $siklus->nama_lokasi,
            ], $metrik);
        }

        return $hasil;
    }

    /**
     * Ringkasan kinerja setiap kolam berdasarkan siklus-siklus pada kolam tersebut.
     */
    public function kinerjaPerKolam(
        int $idPengguna,
        Request $request,
        array $kinerjaSiklus,
        ?Collection $preloadedKolam = null
    ): array {
        $kolamList = $preloadedKolam ?? $this->daftarKolamPengguna($idPengguna, $request);
        $kelompokSiklus = collect($kinerjaSiklus)->groupBy('id_kolam');

        $hasil = [];
        foreach ($kolamList as $kolam) {
            $idKolam = (int) $kolam->id_kolam;
            $siklusKolam = $kelompokSiklus->get($idKolam, collect());
            $siklusAktif = $siklusKolam->firstWhere('status', 'aktif');

            $metrik = $this->hitungMetrikKeuangan(
                (float) $siklusKolam->sum('total_biaya_produksi'),
                (float) $siklusKolam->sum('total_penggunaan_pakan_kg'),
                (float) $siklusKolam->sum('total_berat_panen_kg'),
                (float) $siklusKolam->sum('total_pendapatan')
            );

            $hasil[] = array_merge([
                'id_kolam' => $idKolam,
                'kode_kolam' => $kolam->kode_kolam,
                'nama_kolam' => $kolam->nama_kolam,
                'id_lokasi' => (int) $kolam->id_lokasi,
                'nama_lokasi' => $kolam->nama_lokasi,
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
    public function rincianBiayaPerKategori(int $idPengguna, Request $request, ?array $daftarIdSiklus = null): array
    {
        if ($daftarIdSiklus !== null) {
            if (count($daftarIdSiklus) === 0) {
                return [];
            }
            $query = DB::table('biaya_produksi AS b')
                ->selectRaw('b.kategori_biaya, COALESCE(SUM(b.total_biaya), 0) AS total_biaya')
                ->whereIn('b.id_siklus', $daftarIdSiklus);
        } else {
            $query = DB::table('biaya_produksi AS b')
                ->join('siklus_budidaya AS s', 's.id_siklus', '=', 'b.id_siklus')
                ->join('kolam AS k', 'k.id_kolam', '=', 's.id_kolam')
                ->join('lokasi_budidaya AS l', 'l.id_lokasi', '=', 'k.id_lokasi')
                ->selectRaw('b.kategori_biaya, COALESCE(SUM(b.total_biaya), 0) AS total_biaya')
                ->where('l.id_pengguna', $idPengguna);

            if ($request->filled('id_lokasi')) {
                $query->where('k.id_lokasi', (int) $request->query('id_lokasi'));
            }
            if ($request->filled('id_kolam')) {
                $query->where('s.id_kolam', (int) $request->query('id_kolam'));
            }
            if ($request->filled('id_siklus')) {
                $query->where('b.id_siklus', (int) $request->query('id_siklus'));
            } elseif (!$request->boolean('sertakan_ditutup')) {
                $query->where('s.status', '!=', 'ditutup');
            }
        }

        if ($request->filled('kategori_biaya')) {
            $query->where('b.kategori_biaya', strtolower((string) $request->query('kategori_biaya')));
        }
        if ($request->filled('tanggal_mulai')) {
            $query->where('b.tanggal_biaya', '>=', (string) $request->query('tanggal_mulai'));
        }
        if ($request->filled('tanggal_selesai')) {
            $query->where('b.tanggal_biaya', '<=', (string) $request->query('tanggal_selesai'));
        }

        return $query->groupBy('b.kategori_biaya')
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
    public function hitungJumlahEntitas(int $idPengguna, Request $request, ?int $preloadedTotalKolam = null): array
    {
        $totalLokasi = DB::table('lokasi_budidaya')
            ->where('id_pengguna', $idPengguna)
            ->count();

        if ($preloadedTotalKolam !== null) {
            $totalKolam = $preloadedTotalKolam;
        } else {
            $kolamQuery = DB::table('kolam AS k')
                ->join('lokasi_budidaya AS l', 'l.id_lokasi', '=', 'k.id_lokasi')
                ->where('l.id_pengguna', $idPengguna);
            if ($request->filled('id_lokasi')) {
                $kolamQuery->where('k.id_lokasi', (int) $request->query('id_lokasi'));
            }
            if ($request->filled('id_kolam')) {
                $kolamQuery->where('k.id_kolam', (int) $request->query('id_kolam'));
            }
            $totalKolam = $kolamQuery->count();
        }

        $siklusQuery = DB::table('siklus_budidaya AS s')
            ->join('kolam AS k', 'k.id_kolam', '=', 's.id_kolam')
            ->join('lokasi_budidaya AS l', 'l.id_lokasi', '=', 'k.id_lokasi')
            ->where('l.id_pengguna', $idPengguna);

        if ($request->filled('id_lokasi')) {
            $siklusQuery->where('k.id_lokasi', (int) $request->query('id_lokasi'));
        }
        if ($request->filled('id_kolam')) {
            $siklusQuery->where('s.id_kolam', (int) $request->query('id_kolam'));
        }
        if ($request->filled('id_siklus')) {
            $siklusQuery->where('s.id_siklus', (int) $request->query('id_siklus'));
        }

        $siklusCounts = $siklusQuery
            ->selectRaw("COALESCE(SUM(CASE WHEN s.status = 'aktif' THEN 1 ELSE 0 END), 0) AS aktif_count, COALESCE(SUM(CASE WHEN s.status = 'dipanen' THEN 1 ELSE 0 END), 0) AS dipanen_count")
            ->first();

        return [
            'total_lokasi' => $totalLokasi,
            'total_kolam' => $totalKolam,
            'jumlah_siklus_aktif' => (int) ($siklusCounts->aktif_count ?? 0),
            'jumlah_siklus_dipanen' => (int) ($siklusCounts->dipanen_count ?? 0),
        ];
    }

    /**
     * Mengambil log aktivitas terbaru lintas modul (kolam, siklus, pakan, biaya, panen, catatan) milik pengguna dalam satu query UNION ALL.
     */
    public function aktivitasTerkini(int $idPengguna, Request $request, int $limit = 12): array
    {
        $idLokasi = $request->filled('id_lokasi') ? (int) $request->query('id_lokasi') : null;
        $idKolam = $request->filled('id_kolam') ? (int) $request->query('id_kolam') : null;
        $idSiklus = $request->filled('id_siklus') ? (int) $request->query('id_siklus') : null;

        $kolamQuery = DB::table('kolam AS k')
            ->join('lokasi_budidaya AS l', 'l.id_lokasi', '=', 'k.id_lokasi')
            ->where('l.id_pengguna', $idPengguna)
            ->when($idLokasi !== null, fn ($q) => $q->where('k.id_lokasi', $idLokasi))
            ->when($idKolam !== null, fn ($q) => $q->where('k.id_kolam', $idKolam))
            ->selectRaw("'kolam' AS tipe, k.id_kolam AS referensi_id, k.nama_kolam AS judul_utama, k.nama_kolam AS nama_kolam, k.jenis_kolam AS sub_a, k.status AS sub_b, CAST(k.luas_m2 AS DECIMAL(18,2)) AS num_a, CAST(0 AS DECIMAL(18,2)) AS num_b, NULL AS tgl_str, COALESCE(k.diperbarui_pada, k.dibuat_pada) AS waktu_raw")
            ->orderByDesc(DB::raw('COALESCE(k.diperbarui_pada, k.dibuat_pada)'))
            ->orderByDesc('k.id_kolam')
            ->limit($limit);

        $siklusQuery = DB::table('siklus_budidaya AS s')
            ->join('kolam AS k', 'k.id_kolam', '=', 's.id_kolam')
            ->join('lokasi_budidaya AS l', 'l.id_lokasi', '=', 'k.id_lokasi')
            ->where('l.id_pengguna', $idPengguna)
            ->when($idLokasi !== null, fn ($q) => $q->where('k.id_lokasi', $idLokasi))
            ->when($idKolam !== null, fn ($q) => $q->where('s.id_kolam', $idKolam))
            ->when($idSiklus !== null, fn ($q) => $q->where('s.id_siklus', $idSiklus))
            ->selectRaw("'siklus' AS tipe, s.id_siklus AS referensi_id, s.nama_siklus AS judul_utama, k.nama_kolam AS nama_kolam, s.status AS sub_a, NULL AS sub_b, CAST(s.jumlah_tebar_awal AS DECIMAL(18,2)) AS num_a, CAST(0 AS DECIMAL(18,2)) AS num_b, NULL AS tgl_str, COALESCE(s.diperbarui_pada, s.dibuat_pada) AS waktu_raw")
            ->orderByDesc(DB::raw('COALESCE(s.diperbarui_pada, s.dibuat_pada)'))
            ->orderByDesc('s.id_siklus')
            ->limit($limit);

        $pakanQuery = DB::table('pemberian_pakan AS p')
            ->join('siklus_budidaya AS s', 's.id_siklus', '=', 'p.id_siklus')
            ->join('kolam AS k', 'k.id_kolam', '=', 's.id_kolam')
            ->join('lokasi_budidaya AS l', 'l.id_lokasi', '=', 'k.id_lokasi')
            ->where('l.id_pengguna', $idPengguna)
            ->when($idLokasi !== null, fn ($q) => $q->where('k.id_lokasi', $idLokasi))
            ->when($idKolam !== null, fn ($q) => $q->where('s.id_kolam', $idKolam))
            ->when($idSiklus !== null, fn ($q) => $q->where('p.id_siklus', $idSiklus))
            ->selectRaw("'pakan' AS tipe, p.id_pemberian_pakan AS referensi_id, p.jenis_pakan AS judul_utama, k.nama_kolam AS nama_kolam, NULL AS sub_a, NULL AS sub_b, CAST(p.jumlah_pakan_kg AS DECIMAL(18,2)) AS num_a, CAST(0 AS DECIMAL(18,2)) AS num_b, DATE_FORMAT(p.tanggal_pemberian, '%Y-%m-%d') AS tgl_str, COALESCE(p.diperbarui_pada, p.dibuat_pada) AS waktu_raw")
            ->orderByDesc('p.dibuat_pada')
            ->orderByDesc('p.id_pemberian_pakan')
            ->limit($limit);

        $biayaQuery = DB::table('biaya_produksi AS b')
            ->join('siklus_budidaya AS s', 's.id_siklus', '=', 'b.id_siklus')
            ->join('kolam AS k', 'k.id_kolam', '=', 's.id_kolam')
            ->join('lokasi_budidaya AS l', 'l.id_lokasi', '=', 'k.id_lokasi')
            ->where('l.id_pengguna', $idPengguna)
            ->when($idLokasi !== null, fn ($q) => $q->where('k.id_lokasi', $idLokasi))
            ->when($idKolam !== null, fn ($q) => $q->where('s.id_kolam', $idKolam))
            ->when($idSiklus !== null, fn ($q) => $q->where('b.id_siklus', $idSiklus))
            ->selectRaw("'biaya' AS tipe, b.id_biaya AS referensi_id, b.nama_item AS judul_utama, k.nama_kolam AS nama_kolam, b.kategori_biaya AS sub_a, NULL AS sub_b, CAST(b.total_biaya AS DECIMAL(18,2)) AS num_a, CAST(0 AS DECIMAL(18,2)) AS num_b, NULL AS tgl_str, COALESCE(b.diperbarui_pada, b.dibuat_pada) AS waktu_raw")
            ->orderByDesc('b.dibuat_pada')
            ->orderByDesc('b.id_biaya')
            ->limit($limit);

        $panenQuery = DB::table('panen AS pn')
            ->join('siklus_budidaya AS s', 's.id_siklus', '=', 'pn.id_siklus')
            ->join('kolam AS k', 'k.id_kolam', '=', 's.id_kolam')
            ->join('lokasi_budidaya AS l', 'l.id_lokasi', '=', 'k.id_lokasi')
            ->where('l.id_pengguna', $idPengguna)
            ->when($idLokasi !== null, fn ($q) => $q->where('k.id_lokasi', $idLokasi))
            ->when($idKolam !== null, fn ($q) => $q->where('s.id_kolam', $idKolam))
            ->when($idSiklus !== null, fn ($q) => $q->where('pn.id_siklus', $idSiklus))
            ->selectRaw("'panen' AS tipe, pn.id_panen AS referensi_id, k.nama_kolam AS judul_utama, k.nama_kolam AS nama_kolam, NULL AS sub_a, NULL AS sub_b, CAST(pn.total_berat_kg AS DECIMAL(18,2)) AS num_a, CAST(pn.total_pendapatan AS DECIMAL(18,2)) AS num_b, NULL AS tgl_str, COALESCE(pn.diperbarui_pada, pn.dibuat_pada) AS waktu_raw")
            ->orderByDesc('pn.dibuat_pada')
            ->orderByDesc('pn.id_panen')
            ->limit($limit);

        $catatanQuery = DB::table('catatan AS c')
            ->leftJoin('kolam AS k', 'k.id_kolam', '=', 'c.id_kolam')
            ->where('c.id_pengguna', $idPengguna)
            ->when($idKolam !== null, fn ($q) => $q->where('c.id_kolam', $idKolam))
            ->when($idKolam === null && $idLokasi !== null, function ($q) use ($idLokasi) {
                $q->where(function ($sub) use ($idLokasi) {
                    $sub->whereNull('c.id_kolam')->orWhere('k.id_lokasi', $idLokasi);
                });
            })
            ->selectRaw("'catatan' AS tipe, c.id_catatan AS referensi_id, c.judul AS judul_utama, k.nama_kolam AS nama_kolam, c.kategori AS sub_a, NULL AS sub_b, CAST(0 AS DECIMAL(18,2)) AS num_a, CAST(0 AS DECIMAL(18,2)) AS num_b, NULL AS tgl_str, COALESCE(c.diperbarui_pada, c.dibuat_pada) AS waktu_raw")
            ->orderByDesc(DB::raw('COALESCE(c.diperbarui_pada, c.dibuat_pada)'))
            ->orderByDesc('c.id_catatan')
            ->limit($limit);

        $union = $kolamQuery
            ->unionAll($siklusQuery)
            ->unionAll($pakanQuery)
            ->unionAll($biayaQuery)
            ->unionAll($panenQuery)
            ->unionAll($catatanQuery);

        $rows = DB::query()
            ->fromSub($union, 'aktivitas_gabungan')
            ->orderByDesc('waktu_raw')
            ->orderByDesc('referensi_id')
            ->limit($limit)
            ->get();

        $hasil = [];
        foreach ($rows as $row) {
            $waktuIso = $row->waktu_raw ? Carbon::parse((string) $row->waktu_raw)->toIso8601String() : null;
            $kolamNama = $row->nama_kolam ?: '-';

            [$judul, $deskripsi] = match ($row->tipe) {
                'kolam' => [
                    'Kolam ' . $row->judul_utama,
                    sprintf('%s • %s m² • Status %s', ucfirst((string) $row->sub_a), rtrim(rtrim(number_format((float) $row->num_a, 2, '.', ''), '0'), '.'), (string) $row->sub_b),
                ],
                'siklus' => [
                    'Siklus ' . $row->judul_utama,
                    sprintf('Status %s • Tebar %d ekor', (string) $row->sub_a, (int) $row->num_a),
                ],
                'pakan' => [
                    'Pakan ' . $row->judul_utama,
                    sprintf('%s kg • %s (%s)', number_format((float) $row->num_a, 2, '.', ''), $kolamNama, (string) ($row->tgl_str ?? '')),
                ],
                'biaya' => [
                    'Biaya ' . $row->judul_utama,
                    sprintf('%s • Rp %s (%s)', ucfirst((string) $row->sub_a), number_format((float) $row->num_a, 0, ',', '.'), $kolamNama),
                ],
                'panen' => [
                    'Panen ' . $kolamNama,
                    sprintf('%s kg • Rp %s', number_format((float) $row->num_a, 2, '.', ''), number_format((float) $row->num_b, 0, ',', '.')),
                ],
                'catatan' => [
                    (string) $row->judul_utama,
                    sprintf('Catatan (%s) • %s', ucfirst(str_replace('_', ' ', (string) ($row->sub_a ?? 'umum'))), $row->nama_kolam ?? 'Umum'),
                ],
                default => [(string) $row->judul_utama, ''],
            };

            $hasil[] = [
                'tipe' => $row->tipe,
                'judul' => $judul,
                'deskripsi' => $deskripsi,
                'waktu' => $waktuIso,
                'nama_kolam' => $row->nama_kolam,
                'referensi_id' => (int) $row->referensi_id,
            ];
        }

        return $hasil;
    }
}
