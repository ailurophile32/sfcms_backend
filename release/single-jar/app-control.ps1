param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('Start', 'Stop')]
    [string] $Action
)

$ErrorActionPreference = 'Stop'
$appHome = Split-Path -Parent $MyInvocation.MyCommand.Path
$jarPath = Join-Path $appHome 'sfjzcms.jar'
$statePath = Join-Path $appHome '.sfjzcms-process.json'
$logDir = Join-Path $appHome 'logs'
$serverPort = 3099
$springProfile = 'localhost'

function Read-ProcessState {
    if (-not (Test-Path -LiteralPath $statePath)) {
        return $null
    }
    try {
        return Get-Content -Raw -LiteralPath $statePath | ConvertFrom-Json
    }
    catch {
        return $null
    }
}

function Find-OwnedProcess($state) {
    if ($null -eq $state) {
        return $null
    }
    $process = Get-Process -Id ([int] $state.pid) -ErrorAction SilentlyContinue
    if ($null -eq $process) {
        return $null
    }
    $sameExecutable = $process.ProcessName -ieq 'javaw' -and $process.Path -ieq $state.executablePath
    $sameStartTime = $process.StartTime.ToUniversalTime().Ticks -eq [int64] $state.startTicks
    if (-not $sameExecutable -or -not $sameStartTime) {
        return $null
    }
    return $process
}

if ($Action -eq 'Stop') {
    $state = Read-ProcessState
    if ($null -eq $state) {
        Write-Host '[INFO] Process state file not found. The service is not managed by this directory.'
        exit 0
    }
    $process = Find-OwnedProcess $state
    if ($null -eq $process) {
        Remove-Item -LiteralPath $statePath -Force -ErrorAction SilentlyContinue
        Write-Host '[INFO] Recorded process no longer exists. State file removed.'
        exit 0
    }
    Stop-Process -Id $process.Id -Force
    Remove-Item -LiteralPath $statePath -Force
    Write-Host "[DONE] Service stopped. PID=$($process.Id)"
    exit 0
}

if (-not (Test-Path -LiteralPath $jarPath)) {
    Write-Host "[ERROR] Jar not found: $jarPath"
    exit 1
}

$existingState = Read-ProcessState
$existingProcess = Find-OwnedProcess $existingState
if ($null -ne $existingProcess) {
    Write-Host "[INFO] Service is already running. PID=$($existingProcess.Id)"
    exit 0
}
if (Test-Path -LiteralPath $statePath) {
    Remove-Item -LiteralPath $statePath -Force
}

$listener = Get-NetTCPConnection -LocalPort $serverPort -State Listen -ErrorAction SilentlyContinue |
    Select-Object -First 1
if ($null -ne $listener) {
    Write-Host "[ERROR] Port $serverPort is already used by PID $($listener.OwningProcess)."
    exit 2
}

$javaw = (Get-Command javaw.exe -ErrorAction Stop).Source
if (-not (Test-Path -LiteralPath $logDir)) {
    New-Item -ItemType Directory -Path $logDir | Out-Null
}
$env:SFJ_LOG_DIR = $logDir

$arguments = @(
    '-Xms256m',
    '-Xmx1024m',
    '-jar',
    ('"' + $jarPath + '"'),
    "--spring.profiles.active=$springProfile",
    "--server.port=$serverPort"
)

$process = Start-Process `
    -FilePath $javaw `
    -ArgumentList $arguments `
    -WorkingDirectory $appHome `
    -WindowStyle Hidden `
    -RedirectStandardOutput (Join-Path $logDir 'launcher-out.log') `
    -RedirectStandardError (Join-Path $logDir 'launcher-error.log') `
    -PassThru

Start-Sleep -Milliseconds 500
$process.Refresh()
if ($process.HasExited) {
    Write-Host '[ERROR] javaw.exe exited during startup. Check logs/launcher-error.log.'
    exit 3
}

[pscustomobject] @{
    pid = $process.Id
    startTicks = $process.StartTime.ToUniversalTime().Ticks
    executablePath = $process.Path
    jarPath = [IO.Path]::GetFullPath($jarPath)
} | ConvertTo-Json | Set-Content -LiteralPath $statePath -Encoding UTF8

Write-Host "[INFO] Started javaw.exe -jar. PID=$($process.Id), port=$serverPort, profile=$springProfile."

$deadline = (Get-Date).AddSeconds(60)
do {
    if ($process.HasExited) {
        Write-Host '[ERROR] Application exited before the port became ready. Check the logs directory.'
        exit 4
    }
    try {
        $client = New-Object Net.Sockets.TcpClient
        $client.Connect('127.0.0.1', $serverPort)
        $client.Dispose()
        Write-Host "[DONE] Service is listening at http://127.0.0.1:$serverPort"
        exit 0
    }
    catch {
        Start-Sleep -Seconds 1
    }
} while ((Get-Date) -lt $deadline)

Write-Host "[WARN] Port $serverPort did not become ready in 60 seconds. Check the logs directory."
exit 5
