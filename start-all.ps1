$ErrorActionPreference = "Stop"
$RootDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$LogsDir = Join-Path $RootDir "logs"
New-Item -ItemType Directory -Force -Path $LogsDir | Out-Null

function Get-EnvOrRegistry([string]$Name, [string]$DefaultValue = "") {
    $val = [Environment]::GetEnvironmentVariable($Name)
    if (-not $val) { $val = [Environment]::GetEnvironmentVariable($Name, "User") }
    if (-not $val) { $val = [Environment]::GetEnvironmentVariable($Name, "Machine") }
    if (-not $val) { return $DefaultValue }
    return $val
}

# Ensure JAVA_HOME points to JDK root (without \bin)
$javaHome = Get-EnvOrRegistry "JAVA_HOME" "C:\Users\Prasad Shinde\.jdk\jdk-25.0.2"
if ($javaHome -like "*\bin") {
    $javaHome = Split-Path -Parent $javaHome
}
$env:JAVA_HOME = $javaHome
$env:DB_HOST = Get-EnvOrRegistry "DB_HOST" "localhost"
$env:DB_PORT = Get-EnvOrRegistry "DB_PORT" "5432"
$env:DB_NAME = Get-EnvOrRegistry "DB_NAME" "postgres"
$env:DB_USER = Get-EnvOrRegistry "DB_USER" "postgres"
$env:DB_PASSWORD = Get-EnvOrRegistry "DB_PASSWORD" ""
$env:GEMINI_API_KEY = Get-EnvOrRegistry "GEMINI_API_KEY" ""

if (-not $env:DB_PASSWORD) {
    Write-Warning "DB_PASSWORD is not set in environment variables."
}
if (-not $env:GEMINI_API_KEY) {
    Write-Warning "GEMINI_API_KEY is not set in environment variables."
}

function Wait-ForPort([int]$Port, [int]$TimeoutSeconds = 60) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $listening = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
        if ($listening) { return $true }
        Start-Sleep -Seconds 2
    }
    return $false
}

function Start-ServiceProcess([string]$Name, [string]$WorkDir, [string]$Command) {
    $outLog = Join-Path $LogsDir "$Name.out.log"
    $errLog = Join-Path $LogsDir "$Name.err.log"
    Write-Host "Starting $Name..." -ForegroundColor Cyan
    $proc = Start-Process -FilePath "powershell.exe" `
        -ArgumentList "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", $Command `
        -WorkingDirectory $WorkDir `
        -RedirectStandardOutput $outLog `
        -RedirectStandardError $errLog `
        -WindowStyle Hidden `
        -PassThru
    return $proc.Id
}

$pids = @()

# 1. Start Discovery Server first and wait for port 8761
$pids += Start-ServiceProcess "discovery-server" $RootDir "mvn -pl discovery-server spring-boot:run"
Write-Host "Waiting for discovery-server (8761)..."
if (-not (Wait-ForPort 8761 60)) {
    Write-Warning "discovery-server did not open port 8761 within 60s. Check logs\discovery-server.out.log"
}

# 2. Start remaining microservices
$services = @(
    @{ Name = "api-gateway";        Port = 8080; Cmd = "mvn -pl api-gateway spring-boot:run" },
    @{ Name = "product-service";    Port = 8081; Cmd = "mvn -pl product-service spring-boot:run" },
    @{ Name = "inventory-service";  Port = 8082; Cmd = "mvn -pl inventory-service spring-boot:run" },
    @{ Name = "order-service";      Port = 8083; Cmd = "mvn -pl order-service spring-boot:run" },
    @{ Name = "ai-chatbot-service"; Port = 8084; Cmd = "mvn -pl ai-chatbot-service spring-boot:run" }
)

foreach ($svc in $services) {
    $pids += Start-ServiceProcess $svc.Name $RootDir $svc.Cmd
}

# 3. Start Angular UI
$angularDir = Join-Path $RootDir "angular-ui"
$pids += Start-ServiceProcess "angular-ui" $angularDir "npm start"

$pids | Out-File -FilePath (Join-Path $LogsDir "pids.txt") -Encoding ascii

Write-Host "`nWaiting for all services to listen..." -ForegroundColor Yellow
$allPorts = @(
    @{ Name = "discovery-server";   Port = 8761 },
    @{ Name = "api-gateway";        Port = 8080 },
    @{ Name = "product-service";    Port = 8081 },
    @{ Name = "inventory-service";  Port = 8082 },
    @{ Name = "order-service";      Port = 8083 },
    @{ Name = "ai-chatbot-service"; Port = 8084 },
    @{ Name = "angular-ui";         Port = 4200 }
)

foreach ($item in $allPorts) {
    $up = Wait-ForPort $item.Port 60
    if ($up) {
        Write-Host ("  [UP]   {0,-20} http://localhost:{1}" -f $item.Name, $item.Port) -ForegroundColor Green
    } else {
        Write-Host ("  [DOWN] {0,-20} port {1} (check logs\{0}.out.log)" -f $item.Name, $item.Port) -ForegroundColor Red
    }
}

Write-Host "`nOpen http://localhost:4200 in your browser. Run .\stop-all.ps1 to stop everything." -ForegroundColor Cyan
