# Install APK to the tablet and auto-handle vivo's risk-check + identity-verification dialogs.
# Keep this file ASCII-only: Windows PowerShell 5.1 reads BOM-less files as ANSI.
param(
    [string]$Apk = 'E:\AndroidApps\OpenBilibili\app\build\outputs\apk\debug\app-debug.apk',
    [string]$Pin = '0828',
    [int]$TimeoutSec = 120
)

$ErrorActionPreference = 'Continue'
$adb = 'D:\ADB\platform-tools\adb.exe'
$logFile = Join-Path $env:TEMP 'bili_install.log'
$errFile = Join-Path $env:TEMP 'bili_install.err'
foreach ($f in @($logFile, $errFile)) { if (Test-Path $f) { Remove-Item $f -Force } }

function Get-UiNodes {
    & $adb shell uiautomator dump /sdcard/ui.xml 2>&1 | Out-Null
    $tmp = Join-Path $env:TEMP 'bili_ui.xml'
    if (Test-Path $tmp) { Remove-Item $tmp -Force }
    & $adb pull /sdcard/ui.xml $tmp 2>&1 | Out-Null
    if (-not (Test-Path $tmp)) { return @() }
    $xml = [System.Text.Encoding]::UTF8.GetString([System.IO.File]::ReadAllBytes($tmp))
    $result = @()
    foreach ($m in [regex]::Matches($xml, '<node[^>]*/?>')) {
        $s = $m.Value
        $cls = if ($s -match 'class="([^"]*)"') { $Matches[1] } else { '' }
        $txt = if ($s -match 'text="([^"]*)"') { $Matches[1] } else { '' }
        $clk = if ($s -match 'clickable="([^"]*)"') { $Matches[1] } else { 'false' }
        $bnd = if ($s -match 'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"') {
            @([int]$Matches[1], [int]$Matches[2], [int]$Matches[3], [int]$Matches[4])
        } else { $null }
        $chk = if ($s -match 'checked="([^"]*)"') { $Matches[1] } else { 'false' }
        $result += [pscustomobject]@{ Class = $cls; Text = $txt; Bounds = $bnd; Checked = $chk; Clickable = $clk }
    }
    return $result
}

function Tap-Bounds($b) {
    if ($null -eq $b) { return }
    $x = [int](($b[0] + $b[2]) / 2)
    $y = [int](($b[1] + $b[3]) / 2)
    & $adb shell input tap $x $y | Out-Null
    Start-Sleep -Milliseconds 700
}

$proc = Start-Process -FilePath $adb -ArgumentList @('install', '-r', $Apk) `
    -RedirectStandardOutput $logFile -RedirectStandardError $errFile -PassThru -NoNewWindow

$deadline = (Get-Date).AddSeconds($TimeoutSec)
while ((Get-Date) -lt $deadline -and -not $proc.HasExited) {
    Start-Sleep -Seconds 2
    $nodes = Get-UiNodes
    if (-not $nodes -or $nodes.Count -eq 0) { continue }

    # 1) consent checkbox (unchecked)
    $cb = $nodes | Where-Object { $_.Class -eq 'android.widget.CheckBox' -and $_.Checked -eq 'false' } | Select-Object -First 1
    if ($cb) { Tap-Bounds $cb.Bounds; continue }

    # 2) big bottom button (continue install)
    $big = $nodes | Where-Object {
        $_.Class -eq 'android.widget.Button' -and $null -ne $_.Bounds -and
        ($_.Bounds[2] - $_.Bounds[0]) -gt 500 -and $_.Bounds[1] -gt 1200
    } | Select-Object -First 1
    if ($big) { Tap-Bounds $big.Bounds; continue }

    # 3) numeric keypad for identity verification
    $keys = @($nodes | Where-Object { $_.Class -match 'Button' -and $_.Text -match '^\d$' })
    if ($keys.Count -ge 10) {
        foreach ($ch in $Pin.ToCharArray()) {
            $k = $keys | Where-Object { $_.Text -eq [string]$ch } | Select-Object -First 1
            if ($k) { Tap-Bounds $k.Bounds }
        }
        Start-Sleep -Seconds 1
        continue
    }

    # 4) text field for identity verification
    $edit = $nodes | Where-Object { $_.Class -match 'EditText' } | Select-Object -First 1
    if ($edit) {
        Tap-Bounds $edit.Bounds
        & $adb shell input text $Pin | Out-Null
        Start-Sleep -Milliseconds 800
        & $adb shell input keyevent 66 | Out-Null
        continue
    }
}

if (-not $proc.HasExited) { Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue }
Start-Sleep -Milliseconds 500

"--- adb install ---"
if (Test-Path $logFile) { Get-Content $logFile -Raw }
if (Test-Path $errFile) { Get-Content $errFile -Raw }
"--- installed ---"
$pkg = & $adb shell pm list packages com.openbili.pad
if ($pkg -match 'com\.openbili\.pad') { "OK: com.openbili.pad present" } else { "MISSING" }
