<?php

namespace App\Http\Controllers\Api;

use App\Http\Controllers\Controller;
use App\Http\Requests\Autentikasi\DaftarRequest;
use App\Http\Requests\Autentikasi\MasukRequest;
use App\Http\Requests\Autentikasi\PerbaruiProfilRequest;
use App\Http\Requests\Autentikasi\UbahKataSandiRequest;
use App\Http\Resources\PenggunaResource;
use App\Models\Catatan;
use App\Models\Kolam;
use App\Models\Langganan;
use App\Models\LokasiBudidaya;
use App\Models\Pengguna;
use App\Services\LanggananService;
use App\Support\ApiResponse;
use Illuminate\Database\QueryException;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\Log;
use Illuminate\Support\Facades\Storage;
use Illuminate\Support\Str;
use Symfony\Component\HttpFoundation\BinaryFileResponse;
use Tymon\JWTAuth\Facades\JWTAuth;

class AutentikasiController extends Controller
{
    public function __construct(
        private readonly LanggananService $langgananService
    ) {
    }

    public function daftar(DaftarRequest $request): JsonResponse
    {
        $data = $request->validated();

        try {
            $pengguna = DB::transaction(function () use ($data) {
                $baru = Pengguna::create([
                    'nama' => $data['nama'],
                    'email' => $data['email'],
                    'kata_sandi_hash' => Hash::make($data['kata_sandi']),
                    'nomor_telepon' => $data['nomor_telepon'] ?? null,
                    'peran' => 'pembudidaya',
                ]);

                $this->langgananService->buatLanggananAwal($baru);

                LokasiBudidaya::create([
                    'id_pengguna' => $baru->id_pengguna,
                    'nama_lokasi' => 'Lokasi Utama',
                    'alamat' => 'Alamat tambak belum diatur',
                ]);

                return $baru;
            });
        } catch (QueryException $e) {
            $sqlState = $e->errorInfo[0] ?? $e->getCode();
            $driverCode = (int) ($e->errorInfo[1] ?? 0);
            if ($sqlState === '23000' || $driverCode === 1062 || $driverCode === 19) {
                return ApiResponse::validasiGagal([
                    'email' => ['Email sudah digunakan'],
                ]);
            }
            throw $e;
        }

        $token = JWTAuth::fromUser($pengguna);
        $langganan = $this->langgananService->ringkasan($pengguna);

        return ApiResponse::berhasil('Registrasi berhasil', [
            'pengguna' => (new PenggunaResource($pengguna))->resolve(),
            'langganan' => $langganan,
            'token' => $token,
            'tipe_token' => 'Bearer',
            'kedaluwarsa_detik' => (int) config('jwt.ttl', 10080) * 60,
        ], 201);
    }

    public function masuk(MasukRequest $request): JsonResponse
    {
        $data = $request->validated();

        $pengguna = Pengguna::where('email', $data['email'])->first();

        if (!$pengguna || !Hash::check($data['kata_sandi'], $pengguna->kata_sandi_hash)) {
            return ApiResponse::gagal('Email atau kata sandi salah', 401);
        }

        $token = JWTAuth::fromUser($pengguna);
        $langganan = $this->langgananService->ringkasan($pengguna);

        return ApiResponse::berhasil('Login berhasil', [
            'pengguna' => (new PenggunaResource($pengguna))->resolve(),
            'langganan' => $langganan,
            'token' => $token,
            'tipe_token' => 'Bearer',
            'kedaluwarsa_detik' => (int) config('jwt.ttl', 10080) * 60,
        ]);
    }

    public function profil(Request $request): JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $langganan = $this->langgananService->ringkasan($pengguna);

        $data = array_merge(
            (new PenggunaResource($pengguna))->resolve(),
            ['langganan' => $langganan]
        );

        return ApiResponse::berhasil('Profil pengguna dimuat', $data);
    }

    public function perbaruiProfil(PerbaruiProfilRequest $request): JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $data = $request->validated();

        $pembaruan = [
            'nama' => $data['nama'],
            'nomor_telepon' => $data['nomor_telepon'] ?? null,
        ];
        if (array_key_exists('alamat', $data)) {
            $pembaruan['alamat'] = $data['alamat'];
        }

        $pengguna->update($pembaruan);
        $pengguna->refresh();

        $langganan = $this->langgananService->ringkasan($pengguna);
        $profil = array_merge(
            (new PenggunaResource($pengguna))->resolve(),
            ['langganan' => $langganan]
        );

        return ApiResponse::berhasil('Profil berhasil diperbarui', $profil);
    }

    public function unggahFotoProfil(Request $request): JsonResponse
    {
        $request->validate([
            'foto' => ['required', 'image', 'mimes:jpeg,jpg,png,webp', 'max:2048'],
        ], [
            'foto.required' => 'File foto profil wajib dipilih',
            'foto.image' => 'File harus berupa gambar yang valid',
            'foto.mimes' => 'Format foto harus JPG, PNG, atau WEBP',
            'foto.max' => 'Ukuran foto maksimal 2 MB',
        ]);

        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $file = $request->file('foto');
        $ekstensi = strtolower($file->getClientOriginalExtension() ?: 'jpg');
        if (!in_array($ekstensi, ['jpg', 'jpeg', 'png', 'webp'], true)) {
            $ekstensi = 'jpg';
        }

        $namaFile = 'profil_' . $pengguna->id_pengguna . '_' . Str::random(16) . '.' . $ekstensi;
        $pathBaru = Storage::disk('public')->putFileAs('profil', $file, $namaFile);

        $pathLama = $pengguna->foto_profil;
        $pengguna->update([
            'foto_profil' => $pathBaru,
        ]);
        $pengguna->refresh();

        if (!empty($pathLama) && $pathLama !== $pathBaru && Storage::disk('public')->exists($pathLama)) {
            Storage::disk('public')->delete($pathLama);
        }

        $langganan = $this->langgananService->ringkasan($pengguna);
        $profil = array_merge(
            (new PenggunaResource($pengguna))->resolve(),
            ['langganan' => $langganan]
        );

        return ApiResponse::berhasil('Foto profil berhasil diperbarui', $profil);
    }

    public function lihatFotoProfil(): BinaryFileResponse|JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $pathRelatif = $pengguna->foto_profil;

        if (empty($pathRelatif) || !Storage::disk('public')->exists($pathRelatif)) {
            return ApiResponse::gagal('Foto profil belum tersedia', 404);
        }

        $pathAbsolut = Storage::disk('public')->path($pathRelatif);
        return response()->file($pathAbsolut, [
            'Cache-Control' => 'private, max-age=3600',
        ]);
    }

    public function hapusFotoProfil(): JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $pathLama = $pengguna->foto_profil;

        $pengguna->update(['foto_profil' => null]);
        $pengguna->refresh();

        if (!empty($pathLama) && Storage::disk('public')->exists($pathLama)) {
            Storage::disk('public')->delete($pathLama);
        }

        $langganan = $this->langgananService->ringkasan($pengguna);
        $profil = array_merge(
            (new PenggunaResource($pengguna))->resolve(),
            ['langganan' => $langganan]
        );

        return ApiResponse::berhasil('Foto profil dihapus', $profil);
    }

    public function ubahKataSandi(UbahKataSandiRequest $request): JsonResponse
    {
        $mulaiMs = microtime(true);
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $data = $request->validated();

        if (!Hash::check($data['kata_sandi_lama'], $pengguna->kata_sandi_hash)) {
            Log::info('autentikasi.ubah_kata_sandi', [
                'id_pengguna' => $pengguna->id_pengguna,
                'hasil' => 'kata_sandi_lama_salah',
                'durasi_ms' => round((microtime(true) - $mulaiMs) * 1000, 2),
            ]);
            return ApiResponse::validasiGagal([
                'kata_sandi_lama' => ['Kata sandi lama tidak sesuai'],
            ]);
        }

        $samaDenganLama = hash_equals($data['kata_sandi_lama'], $data['kata_sandi_baru'])
            || (strlen($data['kata_sandi_baru']) > 72 && Hash::check($data['kata_sandi_baru'], $pengguna->kata_sandi_hash));

        if ($samaDenganLama) {
            Log::info('autentikasi.ubah_kata_sandi', [
                'id_pengguna' => $pengguna->id_pengguna,
                'hasil' => 'kata_sandi_baru_sama',
                'durasi_ms' => round((microtime(true) - $mulaiMs) * 1000, 2),
            ]);
            return ApiResponse::validasiGagal([
                'kata_sandi_baru' => ['Kata sandi baru harus berbeda dari kata sandi lama'],
            ]);
        }

        $pengguna->update([
            'kata_sandi_hash' => Hash::make($data['kata_sandi_baru']),
        ]);

        Log::info('autentikasi.ubah_kata_sandi', [
            'id_pengguna' => $pengguna->id_pengguna,
            'hasil' => 'berhasil',
            'durasi_ms' => round((microtime(true) - $mulaiMs) * 1000, 2),
        ]);

        return ApiResponse::berhasil('Kata sandi berhasil diperbarui', null);
    }

    public function keluar(): JsonResponse
    {
        $token = JWTAuth::getToken();
        if ($token) {
            JWTAuth::invalidate($token);
        }

        return ApiResponse::berhasil('Logout berhasil', null);
    }

    public function hapusProfil(): JsonResponse
    {
        /** @var Pengguna $pengguna */
        $pengguna = auth('api')->user();
        $idPengguna = (int) $pengguna->id_pengguna;

        $punyaKolam = Kolam::whereHas('lokasiBudidaya', function ($q) use ($idPengguna) {
            $q->where('id_pengguna', $idPengguna);
        })->exists();

        if (
            $punyaKolam
            || $pengguna->transaksiLangganan()->exists()
            || $pengguna->drafChatbot()->exists()
            || $pengguna->pesanChatbot()->exists()
        ) {
            return ApiResponse::gagal(
                'Akun tidak dapat dihapus karena masih memiliki data kolam, transaksi langganan, atau riwayat chatbot. Hapus data terkait terlebih dahulu.',
                409
            );
        }

        $fotoLama = $pengguna->foto_profil;
        DB::transaction(function () use ($pengguna, $idPengguna) {
            Catatan::where('id_pengguna', $idPengguna)->delete();
            LokasiBudidaya::where('id_pengguna', $idPengguna)->delete();
            Langganan::where('id_pengguna', $idPengguna)->delete();
            $pengguna->delete();
        });

        if (!empty($fotoLama) && Storage::disk('public')->exists($fotoLama)) {
            Storage::disk('public')->delete($fotoLama);
        }

        $token = JWTAuth::getToken();
        if ($token) {
            JWTAuth::invalidate($token);
        }

        return ApiResponse::berhasil('Akun pengguna berhasil dihapus dan token dicabut', null);
    }
}
