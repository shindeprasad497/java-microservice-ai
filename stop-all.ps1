$ports = @(8761, 8080, 8081, 8082, 8083, 8084, 4200)
$RootDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$pidsFile = Join-Path $RootDir "logs\pids.txt"

if (Test-Path $pidsFile) {
    Get-Content $pidsFile | ForEach-Object {
        if ($_ -match '^\d+$') {
            Stop-Process -Id ([int]$_) -Force -ErrorAction SilentlyContinue
        }
    }
    Remove-Item $pidsFile -Force -ErrorAction SilentlyContinue
}

foreach ($port in $ports) {
    $conns = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
    if ($conns) {
        $conns | ForEach-Object {
            Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue
            Write-Host "Stopped process $($_.OwningProcess) on port $port" -ForegroundColor Yellow
        }
    }
}

Write-Host "All microservices and Angular UI stopped." -ForegroundColor Green
