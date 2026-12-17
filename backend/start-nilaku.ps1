$ErrorActionPreference = "SilentlyContinue"
$backendDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"

Write-Host "=========================================" -ForegroundColor Cyan
Write-Host "  Nila-ku Backend & USB Auto-Sync Server " -ForegroundColor Cyan
Write-Host "=========================================" -ForegroundColor Cyan

$wifiIp = (Get-NetIPAddress -AddressFamily IPv4 | Where-Object {
    $_.InterfaceAlias -like "*Wi-Fi*" -and $_.IPAddress -notlike "169.*"
} | Select-Object -First 1 -ExpandProperty IPAddress)

if ($wifiIp) {
    Write-Host "IP Wi-Fi PC : http://${wifiIp}:3000/api/v1/" -ForegroundColor Green
}
Write-Host "URL USB ADB : http://127.0.0.1:3000/api/v1/" -ForegroundColor Green
Write-Host ""

# Start Node.js backend in a separate child process if port 3000 is not yet listening
$listening = netstat -ano | Select-String ":3000\s+.*LISTENING"
$nodeProc = $null
if (-not $listening) {
    Write-Host "Menjalankan backend Node.js..." -ForegroundColor Yellow
    $nodeProc = Start-Process -FilePath "node" -ArgumentList "src/server.js" -WorkingDirectory $backendDir -NoNewWindow -PassThru
    Start-Sleep -Seconds 1
} else {
    Write-Host "Backend port 3000 sudah berjalan." -ForegroundColor Gray
}

Write-Host "Memantau koneksi USB ADB otomatis (tekan Ctrl+C untuk berhenti)..." -ForegroundColor Cyan

try {
    while ($true) {
        if (Test-Path $adb) {
            $devices = & $adb devices 2>$null | Select-String "\tdevice$"
            if ($devices) {
                $rev = & $adb reverse --list 2>$null | Select-String "tcp:3000"
                if (-not $rev) {
                    & $adb reverse tcp:3000 tcp:3000 | Out-Null
                    $timestamp = Get-Date -Format "HH:mm:ss"
                    Write-Host "[$timestamp] adb reverse tcp:3000 diaktifkan otomatis" -ForegroundColor Green
                }
            }
        }
        Start-Sleep -Seconds 3
    }
} finally {
    if ($nodeProc -and -not $nodeProc.HasExited) {
        Stop-Process -Id $nodeProc.Id -Force
    }
}
