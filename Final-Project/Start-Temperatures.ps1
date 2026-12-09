param(
    [string]$Python = 'python.exe',
    [ValidateSet('top-right', 'top-left', 'bottom-right', 'bottom-left')]
    [string]$Corner = 'top-right'
)

$ErrorActionPreference = 'Stop'
$pythonPath = (Get-Command $Python -CommandType Application |
    Where-Object Source -NotLike "$env:LOCALAPPDATA\Microsoft\WindowsApps\*" |
    Select-Object -First 1).Source
if (-not $pythonPath) { throw 'Select an installed Python executable with -Python.' }

$overlay = Join-Path $PSScriptRoot 'collector\overlay.py'
$pythonw = Join-Path (Split-Path $pythonPath) 'pythonw.exe'
if (-not (Test-Path -LiteralPath $pythonw)) { throw 'pythonw.exe was not found beside the selected Python.' }

# Refresh the collector once so it loads the installed ADLX binding.
& (Join-Path $PSScriptRoot 'Start-Monitor.ps1') -Python $pythonPath -NoWindow

$running = Get-Process python,pythonw -ErrorAction SilentlyContinue |
    Where-Object MainWindowTitle -EQ 'PC Monitor Overlay' | Select-Object -First 1
if (-not $running) {
    try {
        Start-Process -FilePath $pythonw -Verb RunAs -ArgumentList ('"' + $overlay + '" --corner ' + $Corner)
    } catch {
        Write-Warning 'The overlay did not start. Ryzen temperature needs the Windows administrator prompt to be accepted.'
    }
}
