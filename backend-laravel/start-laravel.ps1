$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

if (-not (Get-Command php -ErrorAction SilentlyContinue)) {
    $candidates = @(
        "D:\Framework\laragon\bin\php\php-8.2.29-Win32-vs16-x64",
        "C:\laragon\bin\php\php-8.1.10-Win32-vs16-x64"
    )
    foreach ($dir in $candidates) {
        if (Test-Path "$dir\php.exe") {
            $env:PATH = "$dir;$env:PATH"
            break
        }
    }
}

Write-Host "=== Fishy.id Laravel Backend Startup ===" -ForegroundColor Cyan
php -v | Select-Object -First 1

$mysqlUp = Test-NetConnection -ComputerName 127.0.0.1 -Port 3306 -WarningAction SilentlyContinue
if (-not $mysqlUp.TcpTestSucceeded) {
    Write-Warning "MySQL pada 127.0.0.1:3306 belum aktif. Jalankan Laragon -> Start All terlebih dahulu."
}

$adb = Get-Command adb -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Source -ErrorAction SilentlyContinue
if (-not $adb) {
    $defaultAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $defaultAdb) { $adb = $defaultAdb }
}

if ($adb) {
    $devices = & $adb devices | Select-String "\tdevice$"
    if ($devices) {
        & $adb reverse tcp:8000 tcp:8000 | Out-Null
        Write-Host "[OK] ADB reverse aktif (tcp:8000 -> tcp:8000) untuk perangkat fisik USB: http://127.0.0.1:8000/api/" -ForegroundColor Green
    }
}

$lanIps = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
    Where-Object { $_.IPAddress -notlike "127.*" -and $_.IPAddress -notlike "169.254.*" -and $_.InterfaceAlias -notmatch "Loopback|VirtualBox|vEthernet" } |
    Select-Object -ExpandProperty IPAddress

foreach ($ip in $lanIps) {
    Write-Host "[INFO] URL LAN/Wi-Fi: http://$($ip):8000/api/" -ForegroundColor Yellow
}
Write-Host "[INFO] URL Emulator Android: http://10.0.2.2:8000/api/" -ForegroundColor Yellow

$fwRule = netsh advfirewall firewall show rule name=all | findstr /I "8000"
if (-not $fwRule) {
    Write-Warning "Port 8000 belum memiliki aturan inbound Windows Firewall. Jika mengakses lewat Wi-Fi dari HP fisik tanpa USB adb reverse, jalankan PowerShell (Administrator): New-NetFirewallRule -DisplayName 'FishyID Laravel 8000' -Direction Inbound -Protocol TCP -LocalPort 8000 -Action Allow"
}

Write-Host "`nMenjalankan Laravel API di 0.0.0.0:8000 ..." -ForegroundColor Cyan
php artisan serve --host=0.0.0.0 --port=8000
