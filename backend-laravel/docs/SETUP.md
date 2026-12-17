# Panduan Setup & Menjalankan Sistem — Fishy.id

Panduan ini menjelaskan langkah menjalankan lingkungan **Laragon (MySQL + PHP)**, backend **Laravel 10**, serta menghubungkan **Postman** dan **Android Emulator**.

---

## 1. Spesifikasi Lingkungan (Terverifikasi)
- **PHP**: `8.1.10` (`C:\laragon\bin\php\php-8.1.10-Win32-vs16-x64\php.exe`)
- **Laravel**: `10.50.5`
- **Database**: MySQL `8.0.30` (Laragon) di `127.0.0.1:3306`
- **Nama Database**: `fishyid_db` (Engine `InnoDB`, Charset `utf8mb4`)
- **Composer**: `2.11.1`
- **phpMyAdmin**: `http://127.0.0.1/phpmyadmin/`
- **JWT Package**: `tymon/jwt-auth` `v2.3.1`

---

## 2. Konfigurasi Database MySQL di Laragon
1. Jalankan **Laragon** dan klik **Start All** sehingga MySQL (`127.0.0.1:3306`) dan Apache/phpMyAdmin aktif.
2. Pastikan database `fishyid_db` tersedia (`CREATE DATABASE IF NOT EXISTS fishyid_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;`).
3. Periksa file `backend-laravel/.env`:
```env
APP_NAME=FishyID
APP_ENV=local
APP_DEBUG=true
APP_URL=http://127.0.0.1:8000

DB_CONNECTION=mysql
DB_HOST=127.0.0.1
DB_PORT=3306
DB_DATABASE=fishyid_db
DB_USERNAME=root
DB_PASSWORD=

JWT_TTL=10080
JWT_BLACKLIST_ENABLED=true
```
> Nilai `JWT_SECRET` dan `APP_KEY` disimpan di `.env` dan tidak ditulis ke source code.

---

## 3. Menjalankan Migration & Seeder Pengembangan Laravel
Buka **PowerShell** / **Terminal Antigravity** dan jalankan:

```powershell
$env:PATH = "C:\laragon\bin\php\php-8.1.10-Win32-vs16-x64;" + $env:PATH
Set-Location backend-laravel

# Cek status migrasi & jalankan migrasi tabel utama
php artisan migrate:status
php artisan migrate

# (Opsional) Isi data contoh pengembangan (tanpa menyentuh nilaku.db lama)
php artisan db:seed
```
Akun contoh dari seeder (`DatabaseSeeder.php`):
- Email: `demo@fishyid.test`
- Password: `Fishy12345!`

---

## 4. Menjalankan Server API Laravel untuk Postman, Emulator, dan Perangkat Android Asli
Agar **Android Emulator** (`10.0.2.2`), **Perangkat Android Asli**, dan **Postman** (`127.0.0.1`) dapat terhubung ke Laravel secara bersamaan, jalankan server dengan host `0.0.0.0` pada port `8000`:

```powershell
Set-Location backend-laravel
php artisan serve --host=0.0.0.0 --port=8000
```

Atau gunakan skrip bantu `backend-laravel/start-laravel.ps1` yang otomatis memeriksa MySQL, mengaktifkan `adb reverse` untuk perangkat USB, serta menampilkan IP LAN laptop.

### Pilihan Koneksi Android:
1. **Android Emulator (AVD)**:
   - Gunakan Base URL: `http://10.0.2.2:8000/api/`
2. **Perangkat Android Asli via Kabel USB (`adb reverse`)** *(direkomendasikan saat pengembangan lokal)*:
   - Jalankan di laptop:
     ```powershell
     & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" reverse tcp:8000 tcp:8000
     ```
   - Gunakan Base URL pada HP: `http://127.0.0.1:8000/api/`
3. **Perangkat Android Asli via Wi-Fi (Satu Jaringan LAN tanpa USB)**:
   - Pastikan Windows Firewall mengizinkan TCP port `8000` (jalankan di PowerShell Administrator):
     ```powershell
     New-NetFirewallRule -DisplayName "FishyID Laravel 8000" -Direction Inbound -Protocol TCP -LocalPort 8000 -Action Allow
     ```
   - Cek IPv4 laptop (`ipconfig`), lalu atur URL di tombol **Atur Server** pada aplikasi Android menjadi `http://<IP-Laptop>:8000/api/` (misal `http://192.168.1.24:8000/api/`), dan klik **Tes Koneksi**.
   - **Jangan** menggunakan `10.0.2.2` pada perangkat Android fisik dan jangan gunakan `127.0.0.1` pada perangkat fisik jika `adb reverse` tidak aktif.
4. **Server Online (Produksi)**:
   - Gunakan domain HTTPS yang valid, misalnya `https://api.domain-anda.com/api/`.

Verifikasi cepat di browser / Postman:
- Buka `http://127.0.0.1:8000/api/kesehatan` -> harus menghasilkan JSON `berhasil: true` dan `database_terhubung: true`.
- Buka `http://127.0.0.1/phpmyadmin/` -> pilih `fishyid_db` untuk melihat 11 tabel utama.
