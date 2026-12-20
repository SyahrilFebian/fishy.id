<?php

namespace Tests\Feature;

use App\Models\Pengguna;
use Illuminate\Foundation\Testing\DatabaseTransactions;
use Illuminate\Http\UploadedFile;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\Storage;
use Tests\TestCase;
use Tymon\JWTAuth\Facades\JWTAuth;

class AutentikasiJwtTest extends TestCase
{
    use DatabaseTransactions;

    public function test_endpoint_kesehatan_berhasil_dan_terhubung_database(): void
    {
        $response = $this->getJson('/api/kesehatan');

        $response->assertStatus(200)
            ->assertJson([
                'berhasil' => true,
                'pesan' => 'Fishy.id REST API Laravel aktif',
                'data' => [
                    'layanan' => 'fishyid-laravel-api',
                    'database_terhubung' => true,
                ],
            ]);
    }

    public function test_daftar_berhasil_tanpa_nomor_telepon_dan_validasi_input_gagal_422(): void
    {
        $gagalPendek = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'A',
            'email' => 'bukan-email',
            'kata_sandi' => '123',
        ]);

        $gagalPendek->assertStatus(422)
            ->assertJson([
                'berhasil' => false,
                'pesan' => 'Validasi data gagal',
            ])
            ->assertJsonStructure(['kesalahan' => ['nama', 'email', 'kata_sandi']]);

        $berhasilTanpaHp = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Budi Tanpa HP',
            'email' => 'Budi.TanpaHP@fishyid.test',
            'kata_sandi' => 'Rahasia123',
            'nomor_telepon' => '',
        ]);

        $berhasilTanpaHp->assertStatus(201)
            ->assertJsonPath('data.pengguna.email', 'budi.tanpahp@fishyid.test')
            ->assertJsonPath('data.pengguna.nomor_telepon', null);

        // Email sama dengan huruf besar berbeda tetap ditolak 422
        $duplikatCaseInsensitive = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Budi Kedua',
            'email' => 'BUDI.TANPAHP@FISHYID.TEST',
            'kata_sandi' => 'Rahasia123',
        ]);

        $duplikatCaseInsensitive->assertStatus(422)
            ->assertJsonStructure(['kesalahan' => ['email']]);
    }

    public function test_daftar_berhasil_dan_membuat_langganan_uji_coba_serta_lokasi_utama(): void
    {
        $response = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Siti Rahma',
            'email' => 'siti@fishyid.test',
            'kata_sandi' => 'Rahasia123',
            'nomor_telepon' => '08123456789',
        ]);

        $response->assertStatus(201)
            ->assertJson([
                'berhasil' => true,
                'pesan' => 'Registrasi berhasil',
            ])
            ->assertJsonStructure([
                'berhasil',
                'pesan',
                'data' => [
                    'pengguna' => ['id_pengguna', 'nama', 'email', 'nomor_telepon', 'peran'],
                    'langganan' => ['paket', 'tingkat_efektif', 'dalam_uji_coba', 'sisa_hari_uji_coba', 'batas_maksimal_kolam'],
                    'token',
                    'tipe_token',
                    'kedaluwarsa_detik',
                ],
            ]);

        $this->assertArrayNotHasKey('kata_sandi_hash', $response->json('data.pengguna'));
        $this->assertEquals(604800, $response->json('data.kedaluwarsa_detik'));
        $this->assertEquals('gratis', $response->json('data.langganan.paket'));
        $this->assertTrue($response->json('data.langganan.dalam_uji_coba'));

        $payload = JWTAuth::setToken($response->json('data.token'))->getPayload();
        $this->assertEquals(604800, $payload->get('exp') - $payload->get('iat'));
    }

    public function test_daftar_email_duplikat_gagal_422(): void
    {
        Pengguna::create([
            'nama' => 'Pengguna Awal',
            'email' => 'duplikat@fishyid.test',
            'kata_sandi_hash' => Hash::make('Password123'),
            'peran' => 'pembudidaya',
        ]);

        $response = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Pengguna Kedua',
            'email' => 'duplikat@fishyid.test',
            'kata_sandi' => 'Password123',
        ]);

        $response->assertStatus(422)
            ->assertJson([
                'berhasil' => false,
                'pesan' => 'Validasi data gagal',
            ])
            ->assertJsonStructure(['kesalahan' => ['email']]);
    }

    public function test_masuk_berhasil_dan_kata_sandi_salah_ditolak_401(): void
    {
        $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Andi Pembudidaya',
            'email' => 'andi@fishyid.test',
            'kata_sandi' => 'Sandiku123',
        ])->assertStatus(201);

        $gagal = $this->postJson('/api/autentikasi/masuk', [
            'email' => 'andi@fishyid.test',
            'kata_sandi' => 'SalahTotal',
        ]);

        $gagal->assertStatus(401)
            ->assertJson([
                'berhasil' => false,
                'pesan' => 'Email atau kata sandi salah',
            ]);

        $berhasil = $this->postJson('/api/autentikasi/masuk', [
            'email' => 'andi@fishyid.test',
            'kata_sandi' => 'Sandiku123',
        ]);

        $berhasil->assertStatus(200)
            ->assertJson([
                'berhasil' => true,
                'pesan' => 'Login berhasil',
            ]);
        $this->assertArrayNotHasKey('kata_sandi_hash', $berhasil->json('data.pengguna'));
    }

    public function test_endpoint_privat_tanpa_token_ditolak_401(): void
    {
        $this->getJson('/api/autentikasi/profil')
            ->assertStatus(401)
            ->assertJson([
                'berhasil' => false,
            ]);
    }

    public function test_profil_perbarui_profil_dan_keluar_mencabut_token(): void
    {
        $daftar = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Budi Nila',
            'email' => 'budi.jwt@fishyid.test',
            'kata_sandi' => 'Password123!',
            'nomor_telepon' => '0811111111',
        ])->assertStatus(201);

        $token = $daftar->json('data.token');

        $profil = $this->withHeader('Authorization', 'Bearer ' . $token)
            ->getJson('/api/autentikasi/profil');
        $profil->assertStatus(200)
            ->assertJsonPath('data.email', 'budi.jwt@fishyid.test')
            ->assertJsonPath('data.nama', 'Budi Nila');
        $this->assertArrayNotHasKey('kata_sandi_hash', $profil->json('data'));

        $perbarui = $this->withHeader('Authorization', 'Bearer ' . $token)
            ->putJson('/api/autentikasi/profil', [
                'nama' => 'Budi Nila Updated',
                'nomor_telepon' => '0899999999',
                'alamat' => 'Sleman, Daerah Istimewa Yogyakarta',
            ]);
        $perbarui->assertStatus(200)
            ->assertJsonPath('data.nama', 'Budi Nila Updated')
            ->assertJsonPath('data.nomor_telepon', '0899999999')
            ->assertJsonPath('data.alamat', 'Sleman, Daerah Istimewa Yogyakarta');

        $this->assertDatabaseHas('pengguna', [
            'email' => 'budi.jwt@fishyid.test',
            'nama' => 'Budi Nila Updated',
            'alamat' => 'Sleman, Daerah Istimewa Yogyakarta',
        ]);

        $keluar = $this->withHeader('Authorization', 'Bearer ' . $token)
            ->postJson('/api/autentikasi/keluar');
        $keluar->assertStatus(200)
            ->assertJson([
                'berhasil' => true,
                'pesan' => 'Logout berhasil',
            ]);

        $setelahKeluar = $this->withHeader('Authorization', 'Bearer ' . $token)
            ->getJson('/api/autentikasi/profil');
        $setelahKeluar->assertStatus(401)
            ->assertJson([
                'berhasil' => false,
            ]);
    }

    public function test_hapus_profil_akun_bersih_berhasil_dan_cabut_token(): void
    {
        $daftar = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Hapus Akun',
            'email' => 'hapus.jwt@fishyid.test',
            'kata_sandi' => 'Password123!',
        ])->assertStatus(201);

        $token = $daftar->json('data.token');

        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->deleteJson('/api/autentikasi/profil')
            ->assertStatus(200)
            ->assertJson(['berhasil' => true]);

        $this->assertDatabaseMissing('pengguna', [
            'email' => 'hapus.jwt@fishyid.test',
        ]);

        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->getJson('/api/autentikasi/profil')
            ->assertStatus(401);
    }

    public function test_unggah_lihat_dan_hapus_foto_profil_berhasil(): void
    {
        Storage::fake('public');

        $daftar = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Foto Profil Test',
            'email' => 'foto.profil@fishyid.test',
            'kata_sandi' => 'Password123!',
        ])->assertStatus(201);

        $token = $daftar->json('data.token');
        $pngBytes = base64_decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+ip1sAAAAASUVORK5CYII=');
        $file = UploadedFile::fake()->createWithContent('avatar.png', $pngBytes);

        $upload = $this->withHeader('Authorization', 'Bearer ' . $token)
            ->post('/api/autentikasi/profil/foto', ['foto' => $file], ['Accept' => 'application/json']);

        $upload->assertStatus(200)
            ->assertJson(['berhasil' => true]);
        $this->assertNotEmpty($upload->json('data.foto_profil_url'));

        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->get('/api/autentikasi/profil/foto')
            ->assertStatus(200);

        $hapus = $this->withHeader('Authorization', 'Bearer ' . $token)
            ->deleteJson('/api/autentikasi/profil/foto');
        $hapus->assertStatus(200)
            ->assertJsonPath('data.foto_profil_url', null);

        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->getJson('/api/autentikasi/profil/foto')
            ->assertStatus(404);
    }

    public function test_ubah_kata_sandi_validasi_dan_sesi_tetap_aktif(): void
    {
        $daftar = $this->postJson('/api/autentikasi/daftar', [
            'nama' => 'Ubah Sandi',
            'email' => 'sandi@fishyid.test',
            'kata_sandi' => 'SandiLama123',
        ])->assertStatus(201);

        $token = $daftar->json('data.token');

        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->putJson('/api/autentikasi/kata-sandi', [
                'kata_sandi_lama' => 'Salah123',
                'kata_sandi_baru' => 'SandiBaru123',
                'kata_sandi_baru_confirmation' => 'SandiBaru123',
            ])
            ->assertStatus(422)
            ->assertJsonStructure(['kesalahan' => ['kata_sandi_lama']]);

        // Kata sandi baru pendek / konfirmasi tidak cocok / sama dengan lama -> 422
        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->putJson('/api/autentikasi/kata-sandi', [
                'kata_sandi_lama' => 'SandiLama123',
                'kata_sandi_baru' => '123',
                'kata_sandi_baru_confirmation' => '456',
            ])
            ->assertStatus(422)
            ->assertJsonStructure(['kesalahan' => ['kata_sandi_baru']]);

        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->putJson('/api/autentikasi/kata-sandi', [
                'kata_sandi_lama' => 'SandiLama123',
                'kata_sandi_baru' => 'SandiLama123',
                'kata_sandi_baru_confirmation' => 'SandiLama123',
            ])
            ->assertStatus(422)
            ->assertJsonStructure(['kesalahan' => ['kata_sandi_baru']]);

        // Token tidak valid -> 401
        $this->withHeader('Authorization', 'Bearer token.tidak.valid')
            ->putJson('/api/autentikasi/kata-sandi', [
                'kata_sandi_lama' => 'SandiLama123',
                'kata_sandi_baru' => 'SandiBaru123',
                'kata_sandi_baru_confirmation' => 'SandiBaru123',
            ])
            ->assertStatus(401);

        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->putJson('/api/autentikasi/kata-sandi', [
                'kata_sandi_lama' => 'SandiLama123',
                'kata_sandi_baru' => 'SandiBaru123',
                'kata_sandi_baru_confirmation' => 'SandiBaru123',
            ])
            ->assertStatus(200)
            ->assertJson(['berhasil' => true]);

        // Pastikan tersimpan sebagai hash, bukan plaintext
        $tersimpan = Pengguna::where('email', 'sandi@fishyid.test')->firstOrFail();
        $this->assertNotEquals('SandiBaru123', $tersimpan->kata_sandi_hash);
        $this->assertTrue(Hash::check('SandiBaru123', $tersimpan->kata_sandi_hash));

        // Sesi login tetap aktif
        $this->withHeader('Authorization', 'Bearer ' . $token)
            ->getJson('/api/autentikasi/profil')
            ->assertStatus(200);

        // Login dengan sandi baru berhasil, sandi lama ditolak
        $this->postJson('/api/autentikasi/masuk', [
            'email' => 'sandi@fishyid.test',
            'kata_sandi' => 'SandiLama123',
        ])->assertStatus(401);

        $this->postJson('/api/autentikasi/masuk', [
            'email' => 'sandi@fishyid.test',
            'kata_sandi' => 'SandiBaru123',
        ])->assertStatus(200);
    }
}
