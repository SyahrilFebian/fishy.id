<?php

namespace App\Services;

use App\Models\BiayaProduksi;
use App\Models\DrafChatbot;
use App\Models\Kolam;
use App\Models\PemberianPakan;
use App\Models\PesanChatbot;
use App\Models\SiklusBudidaya;
use Carbon\Carbon;
use Illuminate\Support\Facades\DB;

/**
 * Layanan Chatbot dalam aplikasi Fishy.id (tanpa WhatsApp).
 * Hanya mendukung 3 jenis pencatatan: biaya_produksi, pemberian_pakan, dan panen.
 */
class ChatbotService
{
    public function __construct(
        private readonly PanenService $panenService
    ) {
    }

    public function daftarPesanTerbaru(int $idPengguna): array
    {
        return PesanChatbot::where('id_pengguna', $idPengguna)
            ->orderBy('id_pesan', 'asc')
            ->limit(100)
            ->get()
            ->map(fn (PesanChatbot $p) => $this->formatPesan($p))
            ->values()
            ->all();
    }

    public function drafAktif(int $idPengguna): ?array
    {
        $draf = DrafChatbot::where('id_pengguna', $idPengguna)
            ->whereIn('status', ['perlu_klarifikasi', 'menunggu_konfirmasi'])
            ->orderByDesc('id_draf')
            ->first();

        return $draf ? $this->formatDraf($draf) : null;
    }

    public function formatDraf(?DrafChatbot $draf): ?array
    {
        if (!$draf) {
            return null;
        }

        return [
            'id_draf' => $draf->id_draf,
            'pesan_asli' => $draf->pesan_asli,
            'jenis_data' => $draf->jenis_data,
            'status' => $draf->status,
            'muatan' => $draf->muatan_json ?? [],
            'kolom_kurang' => $draf->kolom_kurang_json ?? [],
            'ringkasan' => $draf->ringkasan ?? '',
            'id_data_tersimpan' => $draf->id_data_tersimpan,
            'dibuat_pada' => $draf->dibuat_pada?->toIso8601String(),
        ];
    }

    public function formatPesan(PesanChatbot $pesan): array
    {
        return [
            'id_pesan' => $pesan->id_pesan,
            'id_draf' => $pesan->id_draf,
            'pengirim' => $pesan->pengirim,
            'isi_pesan' => $pesan->isi_pesan,
            'dibuat_pada' => $pesan->dibuat_pada?->toIso8601String(),
        ];
    }

    /**
     * Memproses pesan masuk pengguna, mendeteksi maksud, klarifikasi, atau konfirmasi/pembatalan teks.
     */
    public function prosesPesan(int $idPengguna, string $pesanTeks, ?int $idDrafEksplisit = null): array
    {
        $teks = trim($pesanTeks);
        $hurufKecil = strtolower($teks);

        $drafAktif = $idDrafEksplisit
            ? DrafChatbot::where('id_draf', $idDrafEksplisit)
                ->where('id_pengguna', $idPengguna)
                ->whereIn('status', ['perlu_klarifikasi', 'menunggu_konfirmasi'])
                ->first()
            : DrafChatbot::where('id_pengguna', $idPengguna)
                ->whereIn('status', ['perlu_klarifikasi', 'menunggu_konfirmasi'])
                ->orderByDesc('id_draf')
                ->first();

        if ($drafAktif && $drafAktif->status === 'menunggu_konfirmasi') {
            if (preg_match('/^(ya|iya|ok|oke|konfirmasi|simpan|setuju|betul|benar)$/i', $hurufKecil)) {
                PesanChatbot::create([
                    'id_pengguna' => $idPengguna,
                    'id_draf' => $drafAktif->id_draf,
                    'pengirim' => 'pengguna',
                    'isi_pesan' => $teks,
                ]);

                return $this->konfirmasiDraf($idPengguna, $drafAktif->id_draf);
            }

            if (preg_match('/^(batal|cancel|tidak|gak jadi|hapus)$/i', $hurufKecil)) {
                PesanChatbot::create([
                    'id_pengguna' => $idPengguna,
                    'id_draf' => $drafAktif->id_draf,
                    'pengirim' => 'pengguna',
                    'isi_pesan' => $teks,
                ]);

                return $this->batalkanDraf($idPengguna, $drafAktif->id_draf);
            }
        }

        // Tolak eksplisit fitur yang sudah dihapus
        if (preg_match('/\b(mati|kematian|mortalitas|sampling|sampel|jual|penjualan|terjual)\b/i', $hurufKecil)) {
            $balasan = 'Maaf, fitur pencatatan kematian, sampling, dan penjualan tidak tersedia di Fishy.id. '
                . "Chatbot hanya mendukung pencatatan:\n"
                . "• Biaya produksi (contoh: \"Beli pakan 10 kg seharga Rp100.000 untuk kolam A1\")\n"
                . "• Pemberian pakan (contoh: \"Beri pakan 5 kg pelet 781 kolam A1 pagi\")\n"
                . '• Panen (contoh: "Panen 450 kg 1600 ekor harga Rp28.000/kg kolam A1")';

            $draf = DrafChatbot::create([
                'id_pengguna' => $idPengguna,
                'pesan_asli' => $teks,
                'jenis_data' => null,
                'status' => 'dibatalkan',
                'muatan_json' => ['teks_gabungan' => $teks],
                'kolom_kurang_json' => [],
                'ringkasan' => '',
            ]);

            PesanChatbot::create([
                'id_pengguna' => $idPengguna,
                'id_draf' => $draf->id_draf,
                'pengirim' => 'pengguna',
                'isi_pesan' => $teks,
            ]);
            PesanChatbot::create([
                'id_pengguna' => $idPengguna,
                'id_draf' => $draf->id_draf,
                'pengirim' => 'bot',
                'isi_pesan' => $balasan,
            ]);

            return [
                'berhasil' => true,
                'status_http' => 200,
                'pesan_bot' => $balasan,
                'draf' => $this->formatDraf($draf),
                'data_tersimpan' => null,
                'daftar_pesan' => $this->daftarPesanTerbaru($idPengguna),
            ];
        }

        $kolamPengguna = Kolam::with('lokasiBudidaya')
            ->whereHas('lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna))
            ->orderBy('id_kolam')
            ->get();

        $siklusPengguna = SiklusBudidaya::whereHas('kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna))
            ->orderByDesc('id_siklus')
            ->get();

        $muatanLama = ($drafAktif && $drafAktif->status === 'perlu_klarifikasi')
            ? ($drafAktif->muatan_json ?? [])
            : null;

        $hasilParse = $this->parsePesan($teks, $kolamPengguna, $siklusPengguna, $muatanLama);

        if ($drafAktif && $drafAktif->status === 'perlu_klarifikasi') {
            $drafAktif->update([
                'pesan_asli' => $hasilParse['muatan']['teks_gabungan'] ?? $teks,
                'jenis_data' => $hasilParse['muatan']['jenis_data'] ?? null,
                'status' => $hasilParse['status'],
                'muatan_json' => $hasilParse['muatan'],
                'kolom_kurang_json' => $hasilParse['kolom_kurang'],
                'ringkasan' => $hasilParse['ringkasan'],
            ]);
            $draf = $drafAktif->fresh();
        } else {
            if ($drafAktif) {
                $drafAktif->update(['status' => 'dibatalkan']);
            }

            $draf = DrafChatbot::create([
                'id_pengguna' => $idPengguna,
                'pesan_asli' => $teks,
                'jenis_data' => $hasilParse['muatan']['jenis_data'] ?? null,
                'status' => $hasilParse['status'],
                'muatan_json' => $hasilParse['muatan'],
                'kolom_kurang_json' => $hasilParse['kolom_kurang'],
                'ringkasan' => $hasilParse['ringkasan'],
            ]);
        }

        PesanChatbot::create([
            'id_pengguna' => $idPengguna,
            'id_draf' => $draf->id_draf,
            'pengirim' => 'pengguna',
            'isi_pesan' => $teks,
        ]);

        PesanChatbot::create([
            'id_pengguna' => $idPengguna,
            'id_draf' => $draf->id_draf,
            'pengirim' => 'bot',
            'isi_pesan' => $hasilParse['balasan'],
        ]);

        return [
            'berhasil' => true,
            'status_http' => 200,
            'pesan_bot' => $hasilParse['balasan'],
            'draf' => $this->formatDraf($draf),
            'data_tersimpan' => null,
            'daftar_pesan' => $this->daftarPesanTerbaru($idPengguna),
        ];
    }

    /**
     * Mengonfirmasi draf chatbot yang berstatus menunggu_konfirmasi dan menyimpannya ke tabel target.
     */
    public function konfirmasiDraf(int $idPengguna, int $idDraf): array
    {
        $draf = DrafChatbot::where('id_draf', $idDraf)
            ->where('id_pengguna', $idPengguna)
            ->first();

        if (!$draf) {
            return [
                'berhasil' => false,
                'status_http' => 404,
                'pesan' => 'Draf pencatatan tidak ditemukan',
            ];
        }

        if ($draf->status === 'dikonfirmasi') {
            return [
                'berhasil' => false,
                'status_http' => 400,
                'pesan' => 'Draf pencatatan ini sudah dikonfirmasi sebelumnya',
            ];
        }

        if ($draf->status !== 'menunggu_konfirmasi') {
            return [
                'berhasil' => false,
                'status_http' => 400,
                'pesan' => 'Informasi pencatatan belum lengkap untuk dikonfirmasi',
            ];
        }

        $muatan = $draf->muatan_json ?? [];
        $idSiklus = (int) ($muatan['id_siklus'] ?? 0);

        $siklus = SiklusBudidaya::with('kolam')
            ->where('id_siklus', $idSiklus)
            ->whereHas('kolam.lokasiBudidaya', fn ($q) => $q->where('id_pengguna', $idPengguna))
            ->first();

        if (!$siklus) {
            return [
                'berhasil' => false,
                'status_http' => 404,
                'pesan' => 'Siklus tujuan tidak ditemukan atau bukan milik Anda',
            ];
        }

        if ($muatan['jenis_data'] === 'panen') {
            $hasilPanen = $this->panenService->catatPanen($idPengguna, [
                'id_siklus' => $siklus->id_siklus,
                'tanggal_panen' => $muatan['tanggal_panen'],
                'jumlah_ikan' => (int) $muatan['jumlah_ikan'],
                'total_berat_kg' => (float) $muatan['total_berat_kg'],
                'harga_per_kg' => (float) $muatan['harga_per_kg'],
                'keterangan' => $muatan['keterangan'] ?? null,
            ]);

            if (!$hasilPanen['berhasil']) {
                $pesanGagal = $hasilPanen['pesan'] ?? 'Gagal menyimpan data panen';
                PesanChatbot::create([
                    'id_pengguna' => $idPengguna,
                    'id_draf' => $draf->id_draf,
                    'pengirim' => 'bot',
                    'isi_pesan' => $pesanGagal,
                ]);

                return [
                    'berhasil' => false,
                    'status_http' => $hasilPanen['status_http'],
                    'pesan' => $pesanGagal,
                    'kesalahan' => $hasilPanen['kesalahan'] ?? null,
                ];
            }

            $idTersimpan = $hasilPanen['panen']->id_panen;
            $pesanSukses = "Berhasil! Hasil panen telah disimpan ke {$siklus->kolam->nama_kolam} ({$siklus->kode_siklus}). Status siklus menjadi dipanen dan kolam kembali kosong.";

            $draf->update([
                'status' => 'dikonfirmasi',
                'id_data_tersimpan' => $idTersimpan,
            ]);

            PesanChatbot::create([
                'id_pengguna' => $idPengguna,
                'id_draf' => $draf->id_draf,
                'pengirim' => 'bot',
                'isi_pesan' => $pesanSukses,
            ]);

            return [
                'berhasil' => true,
                'status_http' => 200,
                'pesan_bot' => $pesanSukses,
                'draf' => $this->formatDraf($draf->fresh()),
                'data_tersimpan' => [
                    'id_data' => $idTersimpan,
                    'jenis_data' => 'panen',
                    'id_siklus' => $siklus->id_siklus,
                ],
                'daftar_pesan' => $this->daftarPesanTerbaru($idPengguna),
            ];
        }

        $simpan = DB::transaction(function () use ($idPengguna, $draf, $siklus, $muatan) {
            if ($muatan['jenis_data'] === 'biaya_produksi') {
                $jumlah = (float) ($muatan['jumlah'] ?? 1);
                $hargaSatuan = (float) ($muatan['harga_satuan'] ?? 0);
                $totalBiaya = round($jumlah * $hargaSatuan, 2);

                $biaya = BiayaProduksi::create([
                    'id_siklus' => $siklus->id_siklus,
                    'tanggal_biaya' => $muatan['tanggal_biaya'],
                    'kategori_biaya' => $muatan['kategori_biaya'],
                    'nama_item' => $muatan['nama_item'],
                    'jumlah' => $jumlah,
                    'satuan' => $muatan['satuan'] ?? 'unit',
                    'harga_satuan' => $hargaSatuan,
                    'total_biaya' => $totalBiaya,
                    'keterangan' => $muatan['keterangan'] ?? null,
                    'versi' => 1,
                ]);

                $idTersimpan = $biaya->id_biaya;
                $label = 'Biaya Produksi';
            } elseif ($muatan['jenis_data'] === 'pemberian_pakan') {
                $pakan = PemberianPakan::create([
                    'id_siklus' => $siklus->id_siklus,
                    'tanggal_pemberian' => $muatan['tanggal_pemberian'],
                    'waktu_pemberian' => $muatan['waktu_pemberian'],
                    'jenis_pakan' => $muatan['jenis_pakan'],
                    'jumlah_pakan_kg' => (float) $muatan['jumlah_pakan_kg'],
                    'biaya_pakan' => (float) ($muatan['biaya_pakan'] ?? 0),
                    'keterangan' => $muatan['keterangan'] ?? null,
                    'versi' => 1,
                ]);

                $idTersimpan = $pakan->id_pemberian_pakan;
                $label = 'Pemberian Pakan';
            } else {
                throw new \RuntimeException('Jenis data chatbot tidak didukung');
            }

            $draf->update([
                'status' => 'dikonfirmasi',
                'id_data_tersimpan' => $idTersimpan,
            ]);

            $pesanSukses = "Berhasil! {$label} telah disimpan ke {$siklus->kolam->nama_kolam} ({$siklus->kode_siklus}).";
            PesanChatbot::create([
                'id_pengguna' => $idPengguna,
                'id_draf' => $draf->id_draf,
                'pengirim' => 'bot',
                'isi_pesan' => $pesanSukses,
            ]);

            return [
                'id_data' => $idTersimpan,
                'jenis_data' => $muatan['jenis_data'],
                'id_siklus' => $siklus->id_siklus,
                'pesan_bot' => $pesanSukses,
            ];
        });

        return [
            'berhasil' => true,
            'status_http' => 200,
            'pesan_bot' => $simpan['pesan_bot'],
            'draf' => $this->formatDraf($draf->fresh()),
            'data_tersimpan' => [
                'id_data' => $simpan['id_data'],
                'jenis_data' => $simpan['jenis_data'],
                'id_siklus' => $simpan['id_siklus'],
            ],
            'daftar_pesan' => $this->daftarPesanTerbaru($idPengguna),
        ];
    }

    public function batalkanDraf(int $idPengguna, int $idDraf): array
    {
        $draf = DrafChatbot::where('id_draf', $idDraf)
            ->where('id_pengguna', $idPengguna)
            ->first();

        if (!$draf) {
            return [
                'berhasil' => false,
                'status_http' => 404,
                'pesan' => 'Draf pencatatan tidak ditemukan',
            ];
        }

        if ($draf->status === 'dikonfirmasi') {
            return [
                'berhasil' => false,
                'status_http' => 400,
                'pesan' => 'Draf yang sudah dikonfirmasi tidak dapat dibatalkan',
            ];
        }

        $draf->update(['status' => 'dibatalkan']);

        $pesanBatal = 'Pencatatan dibatalkan. Silakan kirim pesan baru kapan saja.';
        PesanChatbot::create([
            'id_pengguna' => $idPengguna,
            'id_draf' => $draf->id_draf,
            'pengirim' => 'bot',
            'isi_pesan' => $pesanBatal,
        ]);

        return [
            'berhasil' => true,
            'status_http' => 200,
            'pesan_bot' => $pesanBatal,
            'draf' => $this->formatDraf($draf->fresh()),
            'data_tersimpan' => null,
            'daftar_pesan' => $this->daftarPesanTerbaru($idPengguna),
        ];
    }

    public function hapusPesan(int $idPengguna, int $idPesan): array
    {
        $pesan = PesanChatbot::where('id_pesan', $idPesan)
            ->where('id_pengguna', $idPengguna)
            ->first();

        if (!$pesan) {
            return [
                'berhasil' => false,
                'status_http' => 404,
                'pesan' => 'Pesan chatbot tidak ditemukan',
            ];
        }

        $pesan->delete();

        return [
            'berhasil' => true,
            'status_http' => 200,
            'daftar_pesan' => $this->daftarPesanTerbaru($idPengguna),
        ];
    }

    private function parsePesan(string $teks, $kolamList, $siklusList, ?array $muatanLama): array
    {
        $teksGabungan = !empty($muatanLama['teks_gabungan'])
            ? trim($muatanLama['teks_gabungan'] . ' ' . $teks)
            : $teks;

        $nominal = $this->ekstrakNominal($teksGabungan);
        $kuantitas = $this->ekstrakKuantitas($teksGabungan);
        $tanggal = $this->ekstrakTanggal($teksGabungan);
        $waktu = $this->ekstrakWaktu($teksGabungan);
        $cocokKolam = $this->cocokkanKolam($teksGabungan, $kolamList);
        $maksud = $muatanLama['maksud'] ?? $this->deteksiMaksud($teksGabungan, $nominal);

        if (!$maksud) {
            return [
                'status' => 'perlu_klarifikasi',
                'kolom_kurang' => ['maksud'],
                'muatan' => ['teks_gabungan' => $teksGabungan],
                'ringkasan' => '',
                'balasan' => "Maaf, saya belum mengenali jenis pencatatannya. Contoh format:\n"
                    . "• \"Beli pakan 10 kg seharga Rp100.000 untuk kolam A1\"\n"
                    . "• \"Beri pakan 5 kg pelet 781 kolam A1 pagi\"\n"
                    . '• "Panen 450 kg 1600 ekor harga Rp28.000/kg kolam A1"',
            ];
        }

        $kolamTerpilih = $cocokKolam['kolam'];
        if (!$kolamTerpilih && !empty($muatanLama['id_kolam'])) {
            $kolamTerpilih = $kolamList->firstWhere('id_kolam', (int) $muatanLama['id_kolam']);
        }

        $kolomKurang = [];
        $peringatan = [];

        if (!$kolamTerpilih) {
            $kolomKurang[] = 'kolam';
            if ($cocokKolam['ambigu'] && count($cocokKolam['kandidat']) > 0) {
                $namaKandidat = collect($cocokKolam['kandidat'])->pluck('nama_kolam')->implode(', ');
                $peringatan[] = "Nama kolam cocok dengan lebih dari satu kolam ({$namaKandidat}). Sebutkan kode kolam lebih spesifik.";
            } elseif ($kolamList->isNotEmpty()) {
                $daftarKolam = $kolamList->map(fn ($k) => "{$k->nama_kolam} ({$k->kode_kolam})")->implode(', ');
                $peringatan[] = "Kolam belum disebutkan. Pilihan Anda: {$daftarKolam}.";
            } else {
                $peringatan[] = 'Anda belum memiliki kolam. Buat kolam terlebih dahulu di menu Kolam.';
            }
        }

        $siklusTarget = $kolamTerpilih
            ? $this->cariSiklusTarget($kolamTerpilih->id_kolam, $siklusList, $maksud === 'panen')
            : null;

        if ($kolamTerpilih && !$siklusTarget) {
            $kolomKurang[] = 'siklus';
            $peringatan[] = $maksud === 'panen'
                ? "Kolam {$kolamTerpilih->nama_kolam} tidak memiliki siklus berstatus aktif untuk dipanen."
                : "Kolam {$kolamTerpilih->nama_kolam} belum memiliki siklus budidaya yang aktif atau persiapan.";
        }

        $muatan = [
            'teks_gabungan' => $teksGabungan,
            'maksud' => $maksud,
            'id_kolam' => $kolamTerpilih?->id_kolam,
            'nama_kolam' => $kolamTerpilih?->nama_kolam,
            'kode_kolam' => $kolamTerpilih?->kode_kolam,
            'id_siklus' => $siklusTarget?->id_siklus,
            'kode_siklus' => $siklusTarget?->kode_siklus,
        ];

        if (str_starts_with($maksud, 'biaya_')) {
            $kategori = substr($maksud, strlen('biaya_'));
            $utama = $kuantitas[0] ?? [
                'nilai' => 1,
                'satuan' => $kategori === 'benih' ? 'ekor' : ($kategori === 'pakan' ? 'kg' : 'unit'),
            ];

            $uang = count($nominal) > 0 ? $nominal[count($nominal) - 1] : null;
            if (!$uang) {
                $kolomKurang[] = 'nominal';
            }

            $totalBiaya = $uang ? (float) $uang['nilai'] : 0.0;
            $jumlah = (float) $utama['nilai'];
            $hargaSatuan = $jumlah > 0 ? round($totalBiaya / $jumlah, 2) : $totalBiaya;

            $namaItem = match ($kategori) {
                'pakan' => 'Pembelian Pakan',
                'benih' => 'Pembelian Benih Nila',
                'obat' => 'Pembelian Obat & Vitamin',
                'pendukung' => 'Pembelian Bahan Pendukung',
                default => 'Pengeluaran Operasional',
            };

            $muatan = array_merge($muatan, [
                'jenis_data' => 'biaya_produksi',
                'kategori_biaya' => $kategori,
                'label_kategori' => $this->labelKategori($kategori),
                'nama_item' => $namaItem,
                'tanggal_biaya' => $tanggal,
                'jumlah' => $jumlah,
                'satuan' => $utama['satuan'],
                'harga_satuan' => $hargaSatuan,
                'total_biaya' => $totalBiaya,
                'keterangan' => "Dicatat via Chatbot: \"{$teksGabungan}\"",
            ]);
        } elseif ($maksud === 'pemberian_pakan') {
            $kgItem = collect($kuantitas)->firstWhere('satuan', 'kg') ?? ($kuantitas[0] ?? null);
            if (!$kgItem) {
                $kolomKurang[] = 'jumlah_pakan_kg';
            }

            $biayaPakan = count($nominal) > 0 ? (float) $nominal[0]['nilai'] : 0.0;
            preg_match('/\b(pelet[\w\s\-]*?)(?=\s+\d|\s+kolam|\s+pagi|\s+siang|\s+sore|\s+malam|$)/i', $teksGabungan, $mPelet);

            $muatan = array_merge($muatan, [
                'jenis_data' => 'pemberian_pakan',
                'tanggal_pemberian' => $tanggal,
                'waktu_pemberian' => $waktu,
                'jenis_pakan' => isset($mPelet[1]) ? trim($mPelet[1]) : 'Pelet Nila',
                'jumlah_pakan_kg' => $kgItem ? (float) $kgItem['nilai'] : 0.0,
                'biaya_pakan' => $biayaPakan,
                'keterangan' => "Dicatat via Chatbot: \"{$teksGabungan}\"",
            ]);
        } elseif ($maksud === 'panen') {
            $kgItem = collect($kuantitas)->firstWhere('satuan', 'kg');
            $ikanItem = collect($kuantitas)->firstWhere('satuan', 'ekor');
            $hargaEntry = collect($nominal)->firstWhere('per_kg', true) ?? ($nominal[0] ?? null);

            if (!$kgItem) {
                $kolomKurang[] = 'total_berat_kg';
            }
            if (!$ikanItem || (int) round($ikanItem['nilai']) <= 0) {
                $kolomKurang[] = 'jumlah_ikan';
            }
            if (!$hargaEntry) {
                $kolomKurang[] = 'harga_per_kg';
            }

            $beratKg = $kgItem ? (float) $kgItem['nilai'] : 0.0;
            $jumlahIkan = $ikanItem ? (int) round($ikanItem['nilai']) : 0;
            $hargaPerKg = $hargaEntry ? (float) $hargaEntry['nilai'] : 0.0;

            $muatan = array_merge($muatan, [
                'jenis_data' => 'panen',
                'tanggal_panen' => $tanggal,
                'jumlah_ikan' => $jumlahIkan,
                'total_berat_kg' => $beratKg,
                'harga_per_kg' => $hargaPerKg,
                'total_pendapatan' => round($beratKg * $hargaPerKg, 2),
                'keterangan' => "Dicatat via Chatbot: \"{$teksGabungan}\"",
            ]);
        }

        if (count($kolomKurang) > 0) {
            $pertanyaan = [];
            if (in_array('kolam', $kolomKurang, true)) {
                $pertanyaan[] = $peringatan[0] ?? 'Sebutkan nama atau kode kolam (contoh: "kolam A1").';
            }
            if (in_array('siklus', $kolomKurang, true)) {
                $pertanyaan[] = end($peringatan);
            }
            if (in_array('nominal', $kolomKurang, true)) {
                $pertanyaan[] = 'Berapa nominal biayanya? (contoh: "Rp100.000")';
            }
            if (in_array('jumlah_pakan_kg', $kolomKurang, true)) {
                $pertanyaan[] = 'Berapa jumlah pakan dalam kg? (contoh: "5 kg")';
            }
            if (in_array('total_berat_kg', $kolomKurang, true)) {
                $pertanyaan[] = 'Berapa berat total panen (kg)? (contoh: "450 kg")';
            }
            if (in_array('jumlah_ikan', $kolomKurang, true)) {
                $pertanyaan[] = 'Berapa jumlah ikan yang dipanen (ekor)? (contoh: "1600 ekor")';
            }
            if (in_array('harga_per_kg', $kolomKurang, true)) {
                $pertanyaan[] = 'Berapa harga per kg? (contoh: "Rp28.000/kg")';
            }

            return [
                'status' => 'perlu_klarifikasi',
                'kolom_kurang' => $kolomKurang,
                'muatan' => $muatan,
                'ringkasan' => '',
                'balasan' => "Informasi belum lengkap:\n"
                    . implode("\n", array_map(fn ($p) => "• {$p}", $pertanyaan))
                    . "\n\nSilakan balas pesan untuk melengkapi.",
            ];
        }

        $ringkasan = $this->buatRingkasan($muatan);

        return [
            'status' => 'menunggu_konfirmasi',
            'kolom_kurang' => [],
            'muatan' => $muatan,
            'ringkasan' => $ringkasan,
            'balasan' => "Ringkasan pencatatan siap disimpan:\n\n{$ringkasan}\n\nKetuk \"Konfirmasi & Simpan\" atau balas \"ya\" untuk menyimpan ke database.",
        ];
    }

    private function ekstrakTanggal(string $teks): string
    {
        $lower = strtolower($teks);
        if (str_contains($lower, 'kemarin')) {
            return Carbon::yesterday()->format('Y-m-d');
        }
        if (str_contains($lower, 'hari ini') || str_contains($lower, 'tadi')) {
            return Carbon::today()->format('Y-m-d');
        }
        if (preg_match('/\b(20\d{2})-(\d{2})-(\d{2})\b/', $teks, $m)) {
            return $m[0];
        }
        if (preg_match('/\b(\d{1,2})[\/\-](\d{1,2})[\/\-](20\d{2})\b/', $teks, $m)) {
            return sprintf('%s-%02d-%02d', $m[3], (int) $m[2], (int) $m[1]);
        }

        return Carbon::today()->format('Y-m-d');
    }

    private function ekstrakWaktu(string $teks): string
    {
        $lower = strtolower($teks);
        if (preg_match('/\b([01]?\d|2[0-3])[:.]([0-5]\d)\b/', $teks, $m)) {
            return sprintf('%02d:%s:00', (int) $m[1], $m[2]);
        }
        if (str_contains($lower, 'pagi')) {
            return '07:30:00';
        }
        if (str_contains($lower, 'siang')) {
            return '12:00:00';
        }
        if (str_contains($lower, 'sore')) {
            return '16:30:00';
        }
        if (str_contains($lower, 'malam')) {
            return '19:00:00';
        }

        return Carbon::now()->format('H:i:s');
    }

    private function ekstrakNominal(string $teks): array
    {
        $normal = preg_replace('/(\d)([.,])\s+(\d{3})\b/', '$1$2$3', $teks);
        $hasil = [];
        $regex = '/(?:rp\.?\s*)?(\d+(?:[.,]\d{3})+|\d+(?:[.,]\d+)?)(?:\s*(jt|juta|rb|ribu|k)\b)?(\s*\/\s*kg)?/i';

        if (preg_match_all($regex, $normal, $matches, PREG_OFFSET_CAPTURE)) {
            foreach ($matches[0] as $idx => $fullMatch) {
                $full = $fullMatch[0];
                $offset = $fullMatch[1];
                $hasRp = (bool) preg_match('/^rp/i', trim($full));
                $suffix = strtolower($matches[2][$idx][0] ?? '');
                $perKg = !empty($matches[3][$idx][0]);

                $setelah = substr($normal, $offset + strlen($full));
                if (
                    !$hasRp
                    && $suffix === ''
                    && !$perKg
                    && preg_match('/^\s*(kg|kilogram|gram|gr|g|cm|ekor|liter|ltr|l|sak|karung|paket|botol)\b/i', $setelah)
                ) {
                    continue;
                }

                $numStr = $matches[1][$idx][0];
                if (preg_match('/^\d{1,3}(\.\d{3})+$/', $numStr)) {
                    $numStr = str_replace('.', '', $numStr);
                } elseif (preg_match('/^\d{1,3}(,\d{3})+$/', $numStr)) {
                    $numStr = str_replace(',', '', $numStr);
                } else {
                    $numStr = str_replace(',', '.', $numStr);
                }

                $nilai = (float) $numStr;
                if ($nilai <= 0) {
                    continue;
                }

                if ($suffix === 'jt' || $suffix === 'juta') {
                    $nilai *= 1000000;
                } elseif ($suffix === 'rb' || $suffix === 'ribu' || $suffix === 'k') {
                    $nilai *= 1000;
                }

                if ($hasRp || $suffix !== '' || $perKg || $nilai >= 1000) {
                    $hasil[] = [
                        'nilai' => round($nilai),
                        'per_kg' => $perKg,
                    ];
                }
            }
        }

        return $hasil;
    }

    private function ekstrakKuantitas(string $teks): array
    {
        $hasil = [];
        $regex = '/(\d+(?:[.,]\d+)?)\s*(kg|kilogram|gram|gr|g|ekor|liter|ltr|l|sak|karung|paket|botol|pcs|unit)\b/i';

        if (preg_match_all($regex, $teks, $matches, PREG_SET_ORDER)) {
            foreach ($matches as $m) {
                $nilai = (float) str_replace(',', '.', $m[1]);
                $satuan = strtolower($m[2]);
                if ($satuan === 'kilogram') {
                    $satuan = 'kg';
                } elseif ($satuan === 'gr' || $satuan === 'g') {
                    $satuan = 'gram';
                } elseif ($satuan === 'ltr' || $satuan === 'l') {
                    $satuan = 'liter';
                }

                if ($nilai > 0) {
                    $hasil[] = [
                        'nilai' => $nilai,
                        'satuan' => $satuan,
                    ];
                }
            }
        }

        return $hasil;
    }

    private function cocokkanKolam(string $teks, $kolamList): array
    {
        if ($kolamList->isEmpty()) {
            return ['kolam' => null, 'ambigu' => false, 'kandidat' => []];
        }

        $lower = strtolower($teks);
        $cocokLangsung = $kolamList->filter(function ($k) use ($lower) {
            $kode = strtolower((string) $k->kode_kolam);
            $nama = strtolower((string) $k->nama_kolam);

            return ($kode !== '' && str_contains($lower, $kode))
                || ($nama !== '' && str_contains($lower, $nama));
        })->values();

        if ($cocokLangsung->count() === 1) {
            return ['kolam' => $cocokLangsung->first(), 'ambigu' => false, 'kandidat' => $cocokLangsung->all()];
        }
        if ($cocokLangsung->count() > 1) {
            return ['kolam' => null, 'ambigu' => true, 'kandidat' => $cocokLangsung->all()];
        }

        if (preg_match('/\bkolam\s+([a-z0-9\-\s]+?)(?=,|\.|$)/i', $lower, $m)) {
            $frasa = trim($m[1]);
            $tokens = array_values(array_filter(preg_split('/\s+/', $frasa), fn ($t) => $t !== '' && $t !== 'kolam'));
            $tokenAkhir = $tokens[count($tokens) - 1] ?? $frasa;

            $cocokToken = $kolamList->filter(function ($k) use ($frasa, $tokenAkhir) {
                $kataNama = array_filter(preg_split('/[\s\-_]+/', strtolower((string) $k->nama_kolam)), fn ($w) => $w !== '' && $w !== 'kolam');
                $kataKode = array_filter(preg_split('/[\s\-_]+/', strtolower((string) $k->kode_kolam)));
                $semua = array_merge($kataNama, $kataKode);

                foreach ($semua as $w) {
                    if ($w === $tokenAkhir || str_starts_with($w, $tokenAkhir)) {
                        return true;
                    }
                }

                return strlen($tokenAkhir) >= 3 && (
                    str_contains(strtolower((string) $k->nama_kolam), $frasa)
                    || str_contains(strtolower((string) $k->kode_kolam), $tokenAkhir)
                );
            })->values();

            if ($cocokToken->count() === 1) {
                return ['kolam' => $cocokToken->first(), 'ambigu' => false, 'kandidat' => $cocokToken->all()];
            }
            if ($cocokToken->count() > 1) {
                return ['kolam' => null, 'ambigu' => true, 'kandidat' => $cocokToken->all()];
            }
        }

        return ['kolam' => null, 'ambigu' => false, 'kandidat' => $kolamList->all()];
    }

    private function cariSiklusTarget(int $idKolam, $siklusList, bool $wajibAktif): ?SiklusBudidaya
    {
        $siklusKolam = $siklusList->where('id_kolam', $idKolam);

        $aktif = $siklusKolam->firstWhere('status', 'aktif');
        if ($aktif) {
            return $aktif;
        }

        if ($wajibAktif) {
            return null;
        }

        return $siklusKolam->firstWhere('status', 'persiapan');
    }

    private function deteksiMaksud(string $teks, array $nominal): ?string
    {
        $lower = strtolower($teks);
        $adaUang = count($nominal) > 0;

        if (preg_match('/\b(panen|dipanen)\b/', $lower)) {
            return 'panen';
        }
        if (preg_match('/\b(benih|bibit)\b/', $lower)) {
            return 'biaya_benih';
        }
        if (preg_match('/\b(obat|vitamin|probiotik|em4|garam)\b/', $lower)) {
            return 'biaya_obat';
        }
        if (preg_match('/\b(pendukung|aerator|jaring|listrik|operasional|beli|bayar|biaya|pengeluaran|seharga)\b/', $lower)) {
            if (preg_match('/\b(pakan|pelet)\b/', $lower)) {
                return 'biaya_pakan';
            }
            if (preg_match('/\b(aerator|jaring|pendukung|terpal)\b/', $lower)) {
                return 'biaya_pendukung';
            }

            return 'biaya_lainnya';
        }
        if (preg_match('/\b(beri pakan|kasih pakan|pemberian pakan|tebar pakan|pakan pagi|pakan sore|pelet)\b/', $lower)) {
            return ($adaUang && preg_match('/\bbeli\b/', $lower)) ? 'biaya_pakan' : 'pemberian_pakan';
        }
        if (preg_match('/\bpakan\b/', $lower)) {
            return $adaUang ? 'biaya_pakan' : 'pemberian_pakan';
        }

        return null;
    }

    private function labelKategori(string $kategori): string
    {
        return match ($kategori) {
            'benih' => 'Benih Nila',
            'pakan' => 'Pakan',
            'obat' => 'Obat & Vitamin',
            'pendukung' => 'Bahan Pendukung',
            default => 'Operasional Lainnya',
        };
    }

    private function formatRupiah(float|int $nilai): string
    {
        return 'Rp ' . number_format((float) $nilai, 0, ',', '.');
    }

    private function buatRingkasan(array $muatan): string
    {
        $labelKolam = ($muatan['nama_kolam'] ?? '-') . ' (' . ($muatan['kode_siklus'] ?? 'Siklus Aktif') . ')';

        if ($muatan['jenis_data'] === 'biaya_produksi') {
            return implode("\n", [
                "Jenis: Biaya Produksi ({$muatan['label_kategori']})",
                "Item: {$muatan['nama_item']}",
                "Jumlah: {$muatan['jumlah']} {$muatan['satuan']} × {$this->formatRupiah($muatan['harga_satuan'])}",
                "Total Biaya: {$this->formatRupiah($muatan['total_biaya'])}",
                "Tanggal: {$muatan['tanggal_biaya']}",
                "Kolam/Siklus: {$labelKolam}",
            ]);
        }

        if ($muatan['jenis_data'] === 'pemberian_pakan') {
            $baris = [
                'Jenis: Pemberian Pakan',
                "Jenis Pakan: {$muatan['jenis_pakan']}",
                "Jumlah Pakan: {$muatan['jumlah_pakan_kg']} kg",
            ];
            if (($muatan['biaya_pakan'] ?? 0) > 0) {
                $baris[] = "Estimasi Biaya: {$this->formatRupiah($muatan['biaya_pakan'])}";
            }
            $baris[] = "Waktu: {$muatan['tanggal_pemberian']} {$muatan['waktu_pemberian']}";
            $baris[] = "Kolam/Siklus: {$labelKolam}";

            return implode("\n", $baris);
        }

        if ($muatan['jenis_data'] === 'panen') {
            return implode("\n", [
                'Jenis: Panen Total',
                "Total Berat: {$muatan['total_berat_kg']} kg ({$muatan['jumlah_ikan']} ekor)",
                "Harga per Kg: {$this->formatRupiah($muatan['harga_per_kg'])}/kg",
                "Total Pendapatan: {$this->formatRupiah($muatan['total_pendapatan'])}",
                "Tanggal: {$muatan['tanggal_panen']}",
                "Kolam/Siklus: {$labelKolam}",
            ]);
        }

        return '';
    }
}
