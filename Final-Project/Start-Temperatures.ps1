param(
    [string]$Python = 'python.exe',
    [ValidateSet('top-right', 'top-left', 'bottom-right', 'bottom-left')]
    [string]$Corner = 'top-right',
    [switch]$OverlayOnly
)

$ErrorActionPreference = 'Stop'
$pythonPath = (Get-Command $Python -CommandType Application |
    Where-Object Source -NotLike "$env:LOCALAPPDATA\Microsoft\WindowsApps\*" |
    Select-Object -First 1).Source
if (-not $pythonPath) { throw 'Select an installed Python executable with -Python.' }

$overlay = Join-Path $PSScriptRoot 'collector\overlay.py'
$pythonw = Join-Path (Split-Path $pythonPath) 'pythonw.exe'
if (-not (Test-Path -LiteralPath $pythonw)) { throw 'pythonw.exe was not found beside the selected Python.' }

if (-not $OverlayOnly) {
    & (Join-Path $PSScriptRoot 'Start-Monitor.ps1') -Python $pythonPath -NoWindow
}

# FindWindow includes a window hidden by Ctrl+Alt+F9.
& $pythonPath -c 'import ctypes,sys; sys.exit(0 if ctypes.windll.user32.FindWindowW(None,"PC Monitor Overlay") else 1)'
if ($LASTEXITCODE -ne 0) {
    try {
        Start-Process -FilePath $pythonw -Verb RunAs -ArgumentList ('"' + $overlay + '" --corner ' + $Corner)
    } catch {
        Write-Warning 'The overlay did not start. Ryzen temperature needs the Windows administrator prompt to be accepted.'
    }
}
