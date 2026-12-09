[CmdletBinding()]
param(
    [string]$DatabaseUrl = 'jdbc:postgresql://127.0.0.1:55432/pc_monitor',
    [string]$DatabaseUser = 'monitor',
    [string]$Java = 'java.exe',
    [string]$Python = 'python.exe',
    [switch]$Configure,
    [switch]$ImportPreviousSetup,
    [switch]$NoWindow
)

$ErrorActionPreference = 'Stop'
$port = 8080
$baseUrl = "http://127.0.0.1:$port"
$jar = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot 'backend/target/pc-monitor-0.1.0-SNAPSHOT.jar')).Path
$collector = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot 'collector/collect.py')).Path
$static = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot 'backend/src/main/resources/static')).Path
$staticUri = ([uri]($static + [IO.Path]::DirectorySeparatorChar)).AbsoluteUri
$javaPath = (Get-Command $Java -CommandType Application | Select-Object -First 1).Source
$pythonPath = (Get-Command $Python -CommandType Application |
    Where-Object Source -NotLike "$env:LOCALAPPDATA\Microsoft\WindowsApps\*" |
    Select-Object -First 1).Source
if (-not $pythonPath) { throw 'Select an installed Python executable with -Python.' }
& $pythonPath -c 'import psutil'
if ($LASTEXITCODE) { throw 'Install collector/requirements.txt in the selected Python environment.' }
if ($DatabaseUrl -notmatch '^jdbc:postgresql://(?:127\.0\.0\.1|localhost|\[::1\])(?::[0-9]+)?/[^?&#;,]+$') {
    throw 'Use a PostgreSQL JDBC URL on this PC.'
}

$localDir = Join-Path $env:LOCALAPPDATA 'PCResourceMonitor'
[void](New-Item -ItemType Directory -Path $localDir -Force)
$configPath = Join-Path $localDir 'launcher.clixml'
$statePath = Join-Path $localDir 'collector.pid'
$lock = [IO.File]::Open((Join-Path $localDir 'launcher.lock'), 'OpenOrCreate', 'ReadWrite', 'None')

function Wait-Monitor($Process, $Url) {
    for ($attempt = 0; $attempt -lt 40; $attempt++) {
        if ($Process.HasExited) { throw 'Spring Boot exited during startup. Check the local server log.' }
        try {
            $page = Invoke-WebRequest "$Url/workspace.js" -UseBasicParsing -TimeoutSec 1
            if ($page.Content -match 'openWorkspace') { return }
        } catch {}
        Start-Sleep -Milliseconds 500
    }
    throw 'Spring Boot did not serve the updated interface in time.'
}

function Get-LatestSample($Url) {
    $payload = (Invoke-WebRequest "$Url/api/v1/devices/local-pc/samples?limit=1" -UseBasicParsing -TimeoutSec 3).Content
    @(ConvertFrom-Json -InputObject $payload) | Select-Object -Last 1
}

function Start-LocalBackend($Label) {
    Start-Process -FilePath $javaPath -ArgumentList ('-jar "' + $jar + '"') -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput (Join-Path $localDir "$Label.log") `
        -RedirectStandardError (Join-Path $localDir "$Label-errors.log")
}

function Stop-LocalProcess($Process) {
    if ($Process -and -not $Process.HasExited) {
        Stop-Process -InputObject $Process
        if (-not $Process.WaitForExit(10000)) { throw 'The previous monitor process did not exit.' }
    }
}

function Start-ExistingLocalDatabase($Url) {
    if ($Url -ne 'jdbc:postgresql://127.0.0.1:55432/pc_monitor') { return }
    if (Get-NetTCPConnection -LocalPort 55432 -State Listen -ErrorAction SilentlyContinue) { return }

    $data = Join-Path $env:LOCALAPPDATA 'Ingesoft2Monitor\postgres'
    $versionFile = Join-Path $data 'PG_VERSION'
    if (-not (Test-Path -LiteralPath $versionFile -PathType Leaf)) {
        throw 'Start PostgreSQL before launching the monitor. The existing local cluster was not found.'
    }
    $version = (Get-Content -LiteralPath $versionFile -Raw).Trim()
    if ($version -notmatch '^[0-9]+$') { throw 'The existing PostgreSQL version could not be identified.' }
    $pgCtl = Join-Path $env:ProgramFiles "PostgreSQL\$version\bin\pg_ctl.exe"
    if (-not (Test-Path -LiteralPath $pgCtl -PathType Leaf)) {
        throw "PostgreSQL $version was not found. Start the existing cluster before launching the monitor."
    }
    $dbLog = Join-Path (Split-Path -Parent $data) 'postgres.log'
    & $pgCtl start -D $data -l $dbLog -o '-h 127.0.0.1 -p 55432' -w -t 25
    if ($LASTEXITCODE) { throw 'The existing PostgreSQL cluster did not start. Check the local PostgreSQL log.' }
}

$environment = @{
    MONITOR_DB_URL = $DatabaseUrl
    MONITOR_DB_USER = $DatabaseUser
    MONITOR_DB_PASSWORD = $null
    MONITOR_INGEST_TOKEN = $null
    MONITOR_PORT = [string]$port
    SPRING_WEB_RESOURCES_STATIC_LOCATIONS = "$staticUri,classpath:/static/"
}
$previous = @{}
$probe = $null
$newCollector = $null
try {
    $replaceConfig = $Configure -or $ImportPreviousSetup -or -not (Test-Path -LiteralPath $configPath)
    if ($ImportPreviousSetup) {
        $previousDir = Join-Path $env:LOCALAPPDATA 'Ingesoft2Monitor'
        $password = ConvertTo-SecureString ((Get-Content -LiteralPath (Join-Path $previousDir 'db-password.txt') -Raw).Trim()) -AsPlainText -Force
        $token = ConvertTo-SecureString ((Get-Content -LiteralPath (Join-Path $previousDir 'ingest-token.txt') -Raw).Trim()) -AsPlainText -Force
        $config = @{ Password = $password; Token = $token; Url = $DatabaseUrl; User = $DatabaseUser }
    } elseif ($replaceConfig) {
        $password = Read-Host 'Local PostgreSQL password' -AsSecureString
        $token = ConvertTo-SecureString ([guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')) -AsPlainText -Force
        $config = @{ Password = $password; Token = $token; Url = $DatabaseUrl; User = $DatabaseUser }
    } else {
        $config = Import-Clixml -LiteralPath $configPath
    }

    $environment.MONITOR_DB_URL = $config.Url
    $environment.MONITOR_DB_USER = $config.User
    if ($config.Url -notmatch '^jdbc:postgresql://(?:127\.0\.0\.1|localhost|\[::1\])(?::[0-9]+)?/[^?&#;,]+$') {
        throw 'The saved database URL must point to this PC.'
    }
    Start-ExistingLocalDatabase $config.Url
    $environment.MONITOR_DB_PASSWORD = [pscredential]::new('local', $config.Password).GetNetworkCredential().Password
    $environment.MONITOR_INGEST_TOKEN = [pscredential]::new('local', $config.Token).GetNetworkCredential().Password
    $oldServer = $null
    $listeners = @(Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue)
    foreach ($listener in $listeners) {
        $process = Get-CimInstance Win32_Process -Filter "ProcessId=$($listener.OwningProcess)"
        if ($process.Name -ne 'java.exe' -or $process.CommandLine -notmatch [regex]::Escape($jar)) {
            throw "Port $port is occupied by another process."
        }
        $oldServer = Get-Process -Id $process.ProcessId
    }

    $oldCollector = $null
    if (Test-Path -LiteralPath $statePath) {
        $collectorPid = Get-Content -LiteralPath $statePath | Select-Object -First 1
        if ($collectorPid -match '^[0-9]+$') {
            $process = Get-CimInstance Win32_Process -Filter "ProcessId=$collectorPid"
            if ($process -and $process.ExecutablePath -eq $pythonPath -and $process.CommandLine -match [regex]::Escape($collector)) {
                $oldCollector = Get-Process -Id $process.ProcessId
            }
        }
    }

    foreach ($name in $environment.Keys) {
        $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
        [Environment]::SetEnvironmentVariable($name, $environment[$name], 'Process')
    }

    if ($oldServer) {
        # Check the credentials and new interface before stopping the existing monitor.
        $probeSocket = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0)
        try {
            $probeSocket.Start()
            $probePort = $probeSocket.LocalEndpoint.Port
        } finally {
            $probeSocket.Stop()
        }
        $env:MONITOR_PORT = [string]$probePort
        $probe = Start-LocalBackend 'preflight'
        Wait-Monitor $probe "http://127.0.0.1:$probePort"
        Stop-LocalProcess $probe
        $probe = $null
        $env:MONITOR_PORT = [string]$port
    }

    if ($replaceConfig) { $config | Export-Clixml -LiteralPath $configPath }
    Stop-LocalProcess $oldCollector
    Stop-LocalProcess $oldServer
    $backend = Start-LocalBackend 'backend'
    Wait-Monitor $backend $baseUrl
    $before = Get-LatestSample $baseUrl

    $newCollector = Start-Process -FilePath $pythonPath -ArgumentList ('"' + $collector + '"') `
        -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $localDir 'collector.log') `
        -RedirectStandardError (Join-Path $localDir 'collector-errors.log')
    Set-Content -LiteralPath $statePath -Value $newCollector.Id
    $fresh = $false
    for ($attempt = 0; $attempt -lt 30; $attempt++) {
        if ($newCollector.HasExited) { throw 'The collector exited. Check the local collector error log.' }
        Start-Sleep -Seconds 1
        $sample = Get-LatestSample $baseUrl
        if ($sample -and $null -ne $sample.cpuPct -and $null -ne $sample.ramPct -and
            (-not $before -or [datetimeoffset]$sample.capturedAt -gt [datetimeoffset]$before.capturedAt)) {
            $fresh = $true
            break
        }
    }
    if (-not $fresh) { throw 'No new CPU and RAM sample arrived within 30 seconds. The services are still running.' }
    Write-Host 'New CPU and RAM sample verified. The API and database stay on this PC.'
} finally {
    if ($probe) { Stop-LocalProcess $probe }
    foreach ($name in $previous.Keys) {
        [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process')
    }
    $lock.Dispose()
}

if (-not $NoWindow) { & (Join-Path $PSScriptRoot 'Open-Monitor.ps1') -Port $port }
