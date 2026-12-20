<?php

namespace App\Services;

use App\Http\Resources\BiayaProduksiResource;
use App\Http\Resources\CatatanResource;
use App\Http\Resources\KolamResource;
use App\Http\Resources\LokasiBudidayaResource;
use App\Http\Resources\PanenResource;
use App\Http\Resources\PemberianPakanResource;
use App\Http\Resources\SiklusBudidayaResource;
use App\Models\BiayaProduksi;
use App\Models\Catatan;
use App\Models\Kolam;
use App\Models\LokasiBudidaya;
use App\Models\Panen;
use App\Models\PemberianPakan;
use App\Models\SiklusBudidaya;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Validator;
use Illuminate\Validation\Rule;

/**
 * Menangani tarik snapshot offline dan kirim mutasi antrean offline (biaya_produksi, pemberian_pakan & catatan).
 */
class SinkronisasiService
{
    private const ENTITAS_DIIZINKAN = ['biaya_produksi', 'pemberian_pakan', 'catatan'];

    public function __construct(
        private readonly KepemilikanService $kepemilikanService
    ) {
    }

    /**
     * Mengambil snapshot lengkap milik pengguna untuk penyimpanan lokal SQLite Android.
     */
    public function tarikSnapshot(int $idPengguna): array
    {
        $lokasi = LokasiBudidaya::query()
            ->where('id_pengguna', $idPengguna)
            ->withCount(['kolam as jumlah_kolam'])
            ->selectSub(function ($sub) {
                $sub->from('siklus_budidaya')
                    ->join('kolam', 'kolam.id_kolam', '=', 'siklus_budidaya.id_kolam')
                    ->whereColumn('kolam.id_lokasi', 'lokasi_budidaya.id_lokasi')
                    ->where('siklus_budidaya.status', 'aktif')
                    ->selectRaw('COUNT(*)');
            }, 'jumlah_siklus_aktif')
            ->orderBy('id_lokasi', 'asc')
            ->get();

        $kolam = Kolam::query()
            ->select('kolam.*')
            ->with('lokasiBudidaya')
            ->whereHas('lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna))
            ->selectSub(function ($sub) {
                $sub->from('siklus_budidaya')
                    ->whereColumn('siklus_budidaya.id_kolam', 'kolam.id_kolam')
                    ->where('siklus_budidaya.status', 'aktif')
                    ->orderByDesc('siklus_budidaya.id_siklus')
                    ->limit(1)
                    ->select('kode_siklus');
            }, 'kode_siklus_aktif')
            ->orderByDesc('id_kolam')
            ->get();

        $siklus = SiklusBudidaya::query()
            ->with(['kolam.lokasiBudidaya'])
            ->whereHas('kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna))
            ->orderByDesc('id_siklus')
            ->get();

        $biaya = BiayaProduksi::query()
            ->with(['siklusBudidaya.kolam.lokasiBudidaya'])
            ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna))
            ->orderByDesc('tanggal_biaya')
            ->orderByDesc('id_biaya')
            ->get();

        $pakan = PemberianPakan::query()
            ->with(['siklusBudidaya.kolam.lokasiBudidaya'])
            ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna))
            ->orderByDesc('tanggal_pemberian')
            ->orderByDesc('waktu_pemberian')
            ->orderByDesc('id_pemberian_pakan')
            ->get();

        $panen = Panen::query()
            ->with(['siklusBudidaya.kolam.lokasiBudidaya'])
            ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna))
            ->orderByDesc('tanggal_panen')
            ->orderByDesc('id_panen')
            ->get();

        $catatan = Catatan::query()
            ->with('kolam')
            ->where('id_pengguna', $idPengguna)
            ->orderByDesc('diperbarui_pada')
            ->orderByDesc('id_catatan')
            ->get();

        return [
            'waktu_server' => now()->toIso8601String(),
            'lokasi_budidaya' => LokasiBudidayaResource::collection($lokasi)->resolve(),
            'kolam' => KolamResource::collection($kolam)->resolve(),
            'siklus_budidaya' => SiklusBudidayaResource::collection($siklus)->resolve(),
            'biaya_produksi' => BiayaProduksiResource::collection($biaya)->resolve(),
            'pemberian_pakan' => PemberianPakanResource::collection($pakan)->resolve(),
            'panen' => PanenResource::collection($panen)->resolve(),
            'catatan' => CatatanResource::collection($catatan)->resolve(),
        ];
    }

    /**
     * Memproses antrean operasi offline dengan deduplikasi UUID dan deteksi konflik versi.
     */
    public function prosesKirim(int $idPengguna, array $daftarOperasi): array
    {
        return DB::transaction(function () use ($idPengguna, $daftarOperasi) {
            $hasil = [];

            foreach ($daftarOperasi as $op) {
                $uuid = trim((string) ($op['uuid_perangkat'] ?? ''));
                $entitas = trim((string) ($op['jenis_entitas'] ?? ''));
                $aksi = strtolower(trim((string) ($op['aksi'] ?? 'buat')));
                $idServer = isset($op['id_server']) && $op['id_server'] !== '' ? (int) $op['id_server'] : null;
                $versiDasar = isset($op['versi_dasar']) && $op['versi_dasar'] !== '' ? (int) $op['versi_dasar'] : null;
                $resolusi = isset($op['resolusi']) ? strtolower(trim((string) $op['resolusi'])) : null;
                $muatan = is_array($op['muatan'] ?? null) ? $op['muatan'] : [];

                if ($uuid === '' || strlen($uuid) > 100) {
                    $hasil[] = [
                        'uuid_perangkat' => $uuid,
                        'jenis_entitas' => $entitas,
                        'status' => 'tidak_valid',
                        'pesan' => 'UUID perangkat wajib diisi dan maksimal 100 karakter.',
                    ];
                    continue;
                }

                if ($entitas === 'panen') {
                    $hasil[] = [
                        'uuid_perangkat' => $uuid,
                        'jenis_entitas' => $entitas,
                        'status' => 'ditolak',
                        'pesan' => 'Pencatatan panen wajib dilakukan secara online karena memperbarui status siklus dan kolam.',
                    ];
                    continue;
                }

                if (!in_array($entitas, self::ENTITAS_DIIZINKAN, true)) {
                    $hasil[] = [
                        'uuid_perangkat' => $uuid,
                        'jenis_entitas' => $entitas,
                        'status' => 'tidak_didukung',
                        'pesan' => 'Jenis entitas tidak didukung untuk sinkronisasi offline.',
                    ];
                    continue;
                }

                if (!in_array($aksi, ['buat', 'ubah', 'hapus'], true)) {
                    $hasil[] = [
                        'uuid_perangkat' => $uuid,
                        'jenis_entitas' => $entitas,
                        'status' => 'tidak_valid',
                        'pesan' => 'Aksi sinkronisasi harus salah satu dari: buat, ubah, hapus.',
                    ];
                    continue;
                }

                if ($aksi === 'buat') {
                    $hasil[] = $this->prosesBuat($idPengguna, $entitas, $uuid, $muatan);
                } elseif ($aksi === 'ubah') {
                    $hasil[] = $this->prosesUbah($idPengguna, $entitas, $uuid, $idServer, $versiDasar, $resolusi, $muatan);
                } else {
                    $hasil[] = $this->prosesHapus($idPengguna, $entitas, $uuid, $idServer);
                }
            }

            return $hasil;
        });
    }

    private function prosesBuat(int $idPengguna, string $entitas, string $uuid, array $muatan): array
    {
        $adaUuid = $this->cariByUuid($entitas, $uuid);
        if ($adaUuid) {
            if (!$this->milikPengguna($entitas, $adaUuid, $idPengguna)) {
                return [
                    'uuid_perangkat' => $uuid,
                    'jenis_entitas' => $entitas,
                    'status' => 'gagal',
                    'pesan' => 'UUID perangkat bertabrakan dengan data milik pengguna lain.',
                ];
            }

            return [
                'uuid_perangkat' => $uuid,
                'jenis_entitas' => $entitas,
                'status' => 'diduplikasi',
                'id_server' => $adaUuid->getKey(),
                'versi' => (int) $adaUuid->versi,
            ];
        }

        if ($entitas === 'catatan') {
            $valid = $this->validasiMuatan($entitas, $muatan);
            if ($valid['gagal']) {
                return [
                    'uuid_perangkat' => $uuid,
                    'jenis_entitas' => $entitas,
                    'status' => 'gagal',
                    'pesan' => $valid['pesan'],
                ];
            }
            $data = $valid['data'];
            if (!empty($data['id_kolam'])) {
                if (!$this->kepemilikanService->kolamMilikPengguna((int) $data['id_kolam'], $idPengguna)) {
                    return [
                        'uuid_perangkat' => $uuid,
                        'jenis_entitas' => $entitas,
                        'status' => 'gagal',
                        'pesan' => 'Kolam tidak ditemukan atau bukan milik Anda.',
                    ];
                }
            }
            $record = Catatan::create([
                'id_pengguna' => $idPengguna,
                'id_kolam' => $data['id_kolam'] ?? null,
                'judul' => $data['judul'],
                'isi' => $data['isi'],
                'kategori' => $data['kategori'] ?? 'umum',
                'uuid_perangkat' => $uuid,
                'versi' => 1,
            ]);

            return [
                'uuid_perangkat' => $uuid,
                'jenis_entitas' => $entitas,
                'status' => 'tersinkron',
                'id_server' => $record->getKey(),
                'versi' => 1,
            ];
        }

        $idSiklus = (int) ($muatan['id_siklus'] ?? 0);
        $siklus = $this->kepemilikanService->siklusMilikPengguna($idSiklus, $idPengguna);
        if (!$siklus) {
            return [
                'uuid_perangkat' => $uuid,
                'jenis_entitas' => $entitas,
                'status' => 'gagal',
                'pesan' => 'Siklus budidaya tidak ditemukan atau bukan milik Anda.',
            ];
        }

        $valid = $this->validasiMuatan($entitas, $muatan);
        if ($valid['gagal']) {
            return [
                'uuid_perangkat' => $uuid,
                'jenis_entitas' => $entitas,
                'status' => 'gagal',
                'pesan' => $valid['pesan'],
            ];
        }

        $data = $valid['data'];
        if ($entitas === 'biaya_produksi') {
            $jumlah = (float) $data['jumlah'];
            $hargaSatuan = (float) $data['harga_satuan'];
            $record = BiayaProduksi::create([
                'id_siklus' => $siklus->id_siklus,
                'tanggal_biaya' => $data['tanggal_biaya'],
                'kategori_biaya' => $data['kategori_biaya'],
                'nama_item' => $data['nama_item'],
                'jumlah' => $jumlah,
                'satuan' => $data['satuan'],
                'harga_satuan' => $hargaSatuan,
                'total_biaya' => round($jumlah * $hargaSatuan, 2),
                'keterangan' => $data['keterangan'] ?? null,
                'uuid_perangkat' => $uuid,
                'versi' => 1,
            ]);
        } else {
            $record = PemberianPakan::create([
                'id_siklus' => $siklus->id_siklus,
                'tanggal_pemberian' => $data['tanggal_pemberian'],
                'waktu_pemberian' => $data['waktu_pemberian'],
                'jenis_pakan' => $data['jenis_pakan'],
                'jumlah_pakan_kg' => (float) $data['jumlah_pakan_kg'],
                'biaya_pakan' => (float) ($data['biaya_pakan'] ?? 0),
                'keterangan' => $data['keterangan'] ?? null,
                'uuid_perangkat' => $uuid,
                'versi' => 1,
            ]);
        }

        return [
            'uuid_perangkat' => $uuid,
            'jenis_entitas' => $entitas,
            'status' => 'tersinkron',
            'id_server' => $record->getKey(),
            'versi' => 1,
        ];
    }

    private function prosesUbah(
        int $idPengguna,
        string $entitas,
        string $uuid,
        ?int $idServer,
        ?int $versiDasar,
        ?string $resolusi,
        array $muatan
    ): array {
        $existing = $this->cariMilikPenggunaDenganKunci($entitas, $idPengguna, $idServer, $uuid);

        if (!$existing) {
            return [
                'uuid_perangkat' => $uuid,
                'jenis_entitas' => $entitas,
                'status' => 'tidak_ditemukan',
                'pesan' => 'Data sudah dihapus di server.',
            ];
        }

        if ($versiDasar !== null && (int) $existing->versi > $versiDasar && $resolusi !== 'menang_perangkat') {
            if ($entitas === 'catatan') {
                $existing->load('kolam');
                $dataServer = (new CatatanResource($existing))->resolve();
            } else {
                $existing->load(['siklusBudidaya.kolam.lokasiBudidaya']);
                $dataServer = $entitas === 'biaya_produksi'
                    ? (new BiayaProduksiResource($existing))->resolve()
                    : (new PemberianPakanResource($existing))->resolve();
            }

            if ($resolusi === 'menang_server') {
                return [
                    'uuid_perangkat' => $uuid,
                    'jenis_entitas' => $entitas,
                    'status' => 'selesai_server',
                    'id_server' => $existing->getKey(),
                    'versi' => (int) $existing->versi,
                    'data_server' => $dataServer,
                ];
            }

            return [
                'uuid_perangkat' => $uuid,
                'jenis_entitas' => $entitas,
                'status' => 'konflik',
                'id_server' => $existing->getKey(),
                'versi_server' => (int) $existing->versi,
                'data_server' => $dataServer,
                'pesan' => 'Data telah diubah di perangkat lain. Pilih versi yang ingin dipertahankan.',
            ];
        }

        if ($entitas === 'catatan') {
            $valid = $this->validasiMuatan($entitas, $muatan);
            if ($valid['gagal']) {
                return [
                    'uuid_perangkat' => $uuid,
                    'jenis_entitas' => $entitas,
                    'status' => 'gagal',
                    'pesan' => $valid['pesan'],
                ];
            }
            $data = $valid['data'];
            if (!empty($data['id_kolam'])) {
                if (!$this->kepemilikanService->kolamMilikPengguna((int) $data['id_kolam'], $idPengguna)) {
                    return [
                        'uuid_perangkat' => $uuid,
                        'jenis_entitas' => $entitas,
                        'status' => 'gagal',
                        'pesan' => 'Kolam tidak ditemukan atau bukan milik Anda.',
                    ];
                }
            }
            $versiBaru = ((int) $existing->versi) + 1;
            $existing->update([
                'id_kolam' => $data['id_kolam'] ?? null,
                'judul' => $data['judul'],
                'isi' => $data['isi'],
                'kategori' => $data['kategori'] ?? $existing->kategori,
                'versi' => $versiBaru,
            ]);

            return [
                'uuid_perangkat' => $uuid,
                'jenis_entitas' => $entitas,
                'status' => 'tersinkron',
                'id_server' => $existing->getKey(),
                'versi' => $versiBaru,
            ];
        }

        $idSiklus = (int) ($muatan['id_siklus'] ?? $existing->id_siklus);
        $siklus = $this->kepemilikanService->siklusMilikPengguna($idSiklus, $idPengguna);
        if (!$siklus) {
            return [
                'uuid_perangkat' => $uuid,
                'jenis_entitas' => $entitas,
                'status' => 'gagal',
                'pesan' => 'Siklus budidaya tidak valid.',
            ];
        }

        $valid = $this->validasiMuatan($entitas, $muatan);
        if ($valid['gagal']) {
            return [
                'uuid_perangkat' => $uuid,
                'jenis_entitas' => $entitas,
                'status' => 'gagal',
                'pesan' => $valid['pesan'],
            ];
        }

        $data = $valid['data'];
        $versiBaru = ((int) $existing->versi) + 1;

        if ($entitas === 'biaya_produksi') {
            $jumlah = (float) $data['jumlah'];
            $hargaSatuan = (float) $data['harga_satuan'];
            $existing->update([
                'id_siklus' => $siklus->id_siklus,
                'tanggal_biaya' => $data['tanggal_biaya'],
                'kategori_biaya' => $data['kategori_biaya'],
                'nama_item' => $data['nama_item'],
                'jumlah' => $jumlah,
                'satuan' => $data['satuan'],
                'harga_satuan' => $hargaSatuan,
                'total_biaya' => round($jumlah * $hargaSatuan, 2),
                'keterangan' => $data['keterangan'] ?? null,
                'versi' => $versiBaru,
            ]);
        } else {
            $existing->update([
                'id_siklus' => $siklus->id_siklus,
                'tanggal_pemberian' => $data['tanggal_pemberian'],
                'waktu_pemberian' => $data['waktu_pemberian'],
                'jenis_pakan' => $data['jenis_pakan'],
                'jumlah_pakan_kg' => (float) $data['jumlah_pakan_kg'],
                'biaya_pakan' => (float) ($data['biaya_pakan'] ?? 0),
                'keterangan' => $data['keterangan'] ?? null,
                'versi' => $versiBaru,
            ]);
        }

        return [
            'uuid_perangkat' => $uuid,
            'jenis_entitas' => $entitas,
            'status' => 'tersinkron',
            'id_server' => $existing->getKey(),
            'versi' => $versiBaru,
        ];
    }

    private function prosesHapus(int $idPengguna, string $entitas, string $uuid, ?int $idServer): array
    {
        $existing = $this->cariMilikPenggunaDenganKunci($entitas, $idPengguna, $idServer, $uuid);
        $resolvedId = $existing?->getKey() ?? $idServer;

        if ($existing) {
            $existing->delete();
        }

        return [
            'uuid_perangkat' => $uuid,
            'jenis_entitas' => $entitas,
            'status' => 'tersinkron',
            'id_server' => $resolvedId,
        ];
    }

    private function cariByUuid(string $entitas, string $uuid): BiayaProduksi|PemberianPakan|Catatan|null
    {
        if ($entitas === 'biaya_produksi') {
            return BiayaProduksi::where('uuid_perangkat', $uuid)->lockForUpdate()->first();
        }
        if ($entitas === 'catatan') {
            return Catatan::where('uuid_perangkat', $uuid)->lockForUpdate()->first();
        }

        return PemberianPakan::where('uuid_perangkat', $uuid)->lockForUpdate()->first();
    }

    private function milikPengguna(string $entitas, BiayaProduksi|PemberianPakan|Catatan $model, int $idPengguna): bool
    {
        if ($entitas === 'catatan' && $model instanceof Catatan) {
            return (int) $model->id_pengguna === $idPengguna;
        }
        $siklus = $this->kepemilikanService->siklusMilikPengguna((int) $model->id_siklus, $idPengguna);

        return $siklus !== null;
    }

    private function cariMilikPenggunaDenganKunci(
        string $entitas,
        int $idPengguna,
        ?int $idServer,
        string $uuid
    ): BiayaProduksi|PemberianPakan|Catatan|null {
        if ($entitas === 'catatan') {
            if ($idServer !== null) {
                $row = Catatan::where('id_catatan', $idServer)
                    ->where('id_pengguna', $idPengguna)
                    ->lockForUpdate()
                    ->first();
                if ($row) {
                    return $row;
                }
            }

            return Catatan::where('uuid_perangkat', $uuid)
                ->where('id_pengguna', $idPengguna)
                ->lockForUpdate()
                ->first();
        }

        $modelClass = $entitas === 'biaya_produksi' ? BiayaProduksi::class : PemberianPakan::class;
        $pk = $entitas === 'biaya_produksi' ? 'id_biaya' : 'id_pemberian_pakan';

        if ($idServer !== null) {
            $row = $modelClass::where($pk, $idServer)
                ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna))
                ->lockForUpdate()
                ->first();
            if ($row) {
                return $row;
            }
        }

        return $modelClass::where('uuid_perangkat', $uuid)
            ->whereHas('siklusBudidaya.kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna))
            ->lockForUpdate()
            ->first();
    }

    private function validasiMuatan(string $entitas, array $muatan): array
    {
        if ($entitas === 'catatan') {
            $input = [
                'id_kolam' => isset($muatan['id_kolam']) && $muatan['id_kolam'] !== '' ? (int) $muatan['id_kolam'] : null,
                'judul' => isset($muatan['judul']) ? trim((string) $muatan['judul']) : null,
                'isi' => isset($muatan['isi']) ? trim((string) $muatan['isi']) : null,
                'kategori' => isset($muatan['kategori']) && trim((string) $muatan['kategori']) !== ''
                    ? strtolower(trim((string) $muatan['kategori']))
                    : 'umum',
            ];

            $validator = Validator::make($input, [
                'id_kolam' => ['nullable', 'integer', 'min:1'],
                'judul' => ['required', 'string', 'min:2', 'max:150'],
                'isi' => ['required', 'string', 'min:2', 'max:5000'],
                'kategori' => ['nullable', Rule::in(['umum', 'kualitas_air', 'pakan', 'kesehatan', 'panen', 'keuangan', 'lainnya'])],
            ]);

            if ($validator->fails()) {
                return ['gagal' => true, 'pesan' => $validator->errors()->first()];
            }

            return ['gagal' => false, 'data' => $validator->validated()];
        }
        if ($entitas === 'biaya_produksi') {
            $input = [
                'tanggal_biaya' => $muatan['tanggal_biaya'] ?? null,
                'kategori_biaya' => isset($muatan['kategori_biaya']) ? strtolower(trim((string) $muatan['kategori_biaya'])) : null,
                'nama_item' => isset($muatan['nama_item']) ? trim((string) $muatan['nama_item']) : null,
                'jumlah' => $muatan['jumlah'] ?? 1,
                'satuan' => isset($muatan['satuan']) && trim((string) $muatan['satuan']) !== '' ? trim((string) $muatan['satuan']) : 'unit',
                'harga_satuan' => $muatan['harga_satuan'] ?? null,
                'keterangan' => isset($muatan['keterangan']) && trim((string) $muatan['keterangan']) !== '' ? trim((string) $muatan['keterangan']) : null,
            ];

            $validator = Validator::make($input, [
                'tanggal_biaya' => ['required', 'date_format:Y-m-d'],
                'kategori_biaya' => ['required', Rule::in(['benih', 'pakan', 'obat', 'pendukung', 'lainnya'])],
                'nama_item' => ['required', 'string', 'min:2', 'max:150'],
                'jumlah' => ['required', 'numeric', 'gt:0'],
                'satuan' => ['required', 'string', 'max:20'],
                'harga_satuan' => ['required', 'numeric', 'gt:0'],
                'keterangan' => ['nullable', 'string', 'max:255'],
            ]);

            if ($validator->fails()) {
                return ['gagal' => true, 'pesan' => $validator->errors()->first()];
            }

            return ['gagal' => false, 'data' => $validator->validated()];
        }

        $waktu = isset($muatan['waktu_pemberian']) ? trim((string) $muatan['waktu_pemberian']) : '';
        if (preg_match('/^([01]?\d|2[0-3]):([0-5]\d)$/', $waktu, $m)) {
            $waktu = str_pad($m[1], 2, '0', STR_PAD_LEFT) . ':' . $m[2] . ':00';
        }

        $input = [
            'tanggal_pemberian' => $muatan['tanggal_pemberian'] ?? null,
            'waktu_pemberian' => $waktu,
            'jenis_pakan' => isset($muatan['jenis_pakan']) ? trim((string) $muatan['jenis_pakan']) : null,
            'jumlah_pakan_kg' => $muatan['jumlah_pakan_kg'] ?? null,
            'biaya_pakan' => $muatan['biaya_pakan'] ?? 0,
            'keterangan' => isset($muatan['keterangan']) && trim((string) $muatan['keterangan']) !== '' ? trim((string) $muatan['keterangan']) : null,
        ];

        $validator = Validator::make($input, [
            'tanggal_pemberian' => ['required', 'date_format:Y-m-d'],
            'waktu_pemberian' => ['required', 'date_format:H:i:s'],
            'jenis_pakan' => ['required', 'string', 'min:2', 'max:100'],
            'jumlah_pakan_kg' => ['required', 'numeric', 'gt:0'],
            'biaya_pakan' => ['nullable', 'numeric', 'min:0'],
            'keterangan' => ['nullable', 'string', 'max:255'],
        ]);

        if ($validator->fails()) {
            return ['gagal' => true, 'pesan' => $validator->errors()->first()];
        }

        return ['gagal' => false, 'data' => $validator->validated()];
    }
}
