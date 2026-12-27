param(
    [Parameter(Mandatory)][ValidatePattern('^emulator-[0-9]+$')][string]$Serial,
    [ValidateRange(1,20)][int]$Runs=5
)
$ErrorActionPreference='Stop'
$adb=Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$pkg='com.bykyo.sparknote'
function Invoke-AndroidDevice {
    $result=& $adb -s $Serial @args
    if ($LASTEXITCODE -ne 0) { throw "adb failed: $args" }
    $result
}
$avd=(Invoke-AndroidDevice emu avd name | Select-Object -First 1).Trim()
if ($avd -notlike 'SparkNote_*') { throw 'Use a dedicated SparkNote test AVD.' }
$api=(Invoke-AndroidDevice shell getprop ro.build.version.sdk).Trim()
$memory=Invoke-AndroidDevice shell cat /proc/meminfo | Select-Object -First 1
$activity="$pkg/.MainActivity"
function Measure-Launch {
    $report=Invoke-AndroidDevice shell am start -W -S -n $activity
    if (($report -join ' ') -notmatch 'TotalTime:\s*(\d+)') { throw ($report -join ' ') }
    [int]$Matches[1]
}
# One warm-up after installation. Force-stop before each measured launch.
$first=Measure-Launch
Start-Sleep -Seconds 2
$samples=foreach ($run in 1..$Runs) {
    Measure-Launch
    Start-Sleep -Seconds 2
}
$sorted=@($samples | Sort-Object)
$mid=[int][math]::Floor($Runs/2)
$median=if ($Runs%2) { $sorted[$mid] } else { ($sorted[$mid-1]+$sorted[$mid])/2 }
[pscustomobject]@{
    AVD=$avd
    API=$api
    RAM=$memory
    WarmupMs=$first
    ColdMs=($samples -join ', ')
    MedianMs=$median
    PSS=(Invoke-AndroidDevice shell dumpsys meminfo $pkg | Select-String 'TOTAL PSS:|TOTAL:' | Select-Object -First 1).Line
} | Format-List