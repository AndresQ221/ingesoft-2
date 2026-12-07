$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)

function Read-Hardware($class) {
    try { Get-CimInstance -ClassName $class -OperationTimeoutSec 3 } catch {}
}

function Format-GiB($bytes) {
    if ($bytes -gt 0) { '{0:0.#} GiB' -f ($bytes / 1GB) }
}

function Format-Value($value, $unit) {
    if ($value -gt 0) { "$value $unit" }
}

function Add-Part($category, $name, $summary, $details) {
    [pscustomobject]@{ category = $category; name = $name; summary = $summary; details = $details }
}

$cpus = @(Read-Hardware 'Win32_Processor')
$gpus = @(Read-Hardware 'Win32_VideoController')
$memory = @(Read-Hardware 'Win32_PhysicalMemory')
$disks = @(Read-Hardware 'Win32_DiskDrive')
$boards = @(Read-Hardware 'Win32_BaseBoard')
$bios = Read-Hardware 'Win32_BIOS' | Select-Object -First 1
$os = Read-Hardware 'Win32_OperatingSystem' | Select-Object -First 1

$parts = @(
    foreach ($cpu in $cpus) {
        Add-Part 'Processor' $cpu.Name "$($cpu.NumberOfCores) cores / $($cpu.NumberOfLogicalProcessors) threads" ([ordered]@{
            Manufacturer = $cpu.Manufacturer; Socket = $cpu.SocketDesignation
            'Maximum reported clock' = Format-Value $cpu.MaxClockSpeed 'MHz'
            'L2 cache' = Format-Value $cpu.L2CacheSize 'KiB'
            'L3 cache' = Format-Value $cpu.L3CacheSize 'KiB'
        })
    }
    foreach ($gpu in $gpus) {
        Add-Part 'Graphics' $gpu.Name $gpu.VideoProcessor ([ordered]@{
            Vendor = $gpu.AdapterCompatibility; 'Driver version' = $gpu.DriverVersion
            'Display mode' = $gpu.VideoModeDescription
            'Refresh rate' = Format-Value $gpu.CurrentRefreshRate 'Hz'
        })
    }
    if ($memory.Count -gt 0) {
        $total = ($memory | Measure-Object Capacity -Sum).Sum
        $slots = [ordered]@{}
        for ($i = 0; $i -lt $memory.Count; $i++) {
            $module = $memory[$i]
            $type = switch ($module.SMBIOSMemoryType) {
                24 { 'DDR3' }; 26 { 'DDR4' }; 34 { 'DDR5' }
            }
            $description = @((Format-GiB $module.Capacity), $type, (Format-Value $module.ConfiguredClockSpeed 'MT/s'),
                $module.Manufacturer, $module.PartNumber) | Where-Object { $_ -and "$_".Trim() }
            $label = 'Module ' + ($i + 1)
            if ($module.DeviceLocator) { $label += ' / ' + $module.DeviceLocator }
            $slots[$label] = ($description | ForEach-Object { "$_".Trim() }) -join ' · '
        }
        Add-Part 'Memory' (Format-GiB $total) "$($memory.Count) installed module(s)" $slots
    }
    foreach ($disk in $disks) {
        Add-Part 'Storage' $disk.Model (Format-GiB $disk.Size) ([ordered]@{
            'Interface reported by Windows' = $disk.InterfaceType
            'Media reported by Windows' = $disk.MediaType
            'Firmware revision' = $disk.FirmwareRevision
        })
    }
    foreach ($board in $boards) {
        Add-Part 'Motherboard' $board.Product $board.Manufacturer ([ordered]@{
            'Board revision' = $board.Version
            'BIOS vendor' = $bios.Manufacturer
            'BIOS version' = $bios.SMBIOSBIOSVersion
        })
    }
    if ($os) {
        Add-Part 'Operating system' $os.Caption $os.OSArchitecture ([ordered]@{
            Version = $os.Version; Build = $os.BuildNumber
        })
    }
)
[Console]::Write((ConvertTo-Json -InputObject $parts -Depth 5 -Compress))
