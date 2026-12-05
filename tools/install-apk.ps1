# Install the debug APK on the vivo tablet, fully unattended.
#
# Design: the vendor installer has two known screens.
#   A) "已安装相同版本" dialog  -> 直接打开 / 重新安装 / 取消
#   B) full page: risk checkbox + 继续安装
# The script reads the on-device UI dump to know which screen is up, then taps
# the known button positions (coordinates verified on this device). Nothing is
# printed until it finishes, so the agent only spends one tool call.
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File tools\install-apk.ps1 [-Apk <path>] [-TimeoutSec 180] [-DryRun]
#
# Output:
#   RESULT=SUCCESS|FAILED|TIMEOUT CODE=<adb exit code> taps=<n> ELAPSED=<sec>s
#   UPDATED_BEFORE=... / UPDATED_AFTER=...
#   DETAIL=...  (on failure)
#
# The file is saved as UTF-8 with BOM because Windows PowerShell 5.1 reads
# BOM-less files as ANSI and would garble the Chinese markers below.

param(
    [string]$Apk = 'E:\AndroidApps\OpenBilibili\app\build\outputs\apk\debug\app-debug.apk',
    [int]$TimeoutSec = 180,
    [switch]$DryRun
)

$ErrorActionPreference = 'Continue'
$adb = 'D:\ADB\platform-tools\adb.exe'
$pkg = 'com.openbili.pad'

# Verified tap targets on iPA2451 (2800x1840)
$TAP_REINSTALL = @(1400, 1108)
$TAP_CHECKBOX = @(1400, 1571)
$TAP_CONTINUE = @(1409, 1698)

function Get-UiText {
    & $adb shell uiautomator dump /sdcard/_dsh_ui.xml 2>$null | Out-Null
    $xml = (& $adb shell cat /sdcard/_dsh_ui.xml 2>$null) -join ''
    return $xml
}

function Test-Text([string]$xml, [string]$needle) {
    if ([string]::IsNullOrEmpty($xml)) { return $false }
    return $xml.Contains($needle)
}

function Tap([int]$x, [int]$y) {
    & $adb shell input tap $x $y 2>$null | Out-Null
}

if (-not (Test-Path $Apk)) {
    "RESULT=FAILED CODE=-1 REASON=apk-not-found PATH=$Apk"
    exit 2
}

$before = (& $adb shell dumpsys package $pkg 2>$null | Select-String 'lastUpdateTime') -join ''
$before = $before.Trim()

if ($DryRun) {
    $xml = Get-UiText
    "HAS_REINSTALL_DIALOG=" + (Test-Text $xml '已安装相同版本')
    "HAS_CHECKBOX=" + (Test-Text $xml '风险检测')
    "HAS_CONTINUE=" + (Test-Text $xml '继续安装')
    exit 0
}

$stdout = Join-Path $env:TEMP 'dsh-install-out.txt'
$stderr = Join-Path $env:TEMP 'dsh-install-err.txt'
Remove-Item $stdout, $stderr -ErrorAction SilentlyContinue

& $adb shell input keyevent 224 2>$null | Out-Null   # wake screen
Start-Sleep -Milliseconds 300

$startedAt = Get-Date
$proc = Start-Process -FilePath $adb -ArgumentList @('install', '-r', $Apk) `
    -NoNewWindow -PassThru -RedirectStandardOutput $stdout -RedirectStandardError $stderr

$deadline = (Get-Date).AddSeconds($TimeoutSec)
$taps = 0
$last = ''
$idle = 0
$pkgUpdated = $false

while (-not $proc.HasExited -and (Get-Date) -lt $deadline) {
    # Success is decided by the package record, not by adb exiting:
    # on this device `adb install` sometimes stays blocked after a successful install.
    $cur = (& $adb shell dumpsys package $pkg 2>$null | Select-String 'lastUpdateTime') -join ''
    $cur = $cur.Trim()
    if ($cur -and $cur -ne $before -and $cur -ne '') {
        $pkgUpdated = $true
        try { $proc.Kill() } catch { }
        break
    }

    $xml = Get-UiText

    if (Test-Text $xml '已安装相同版本') {
        Tap $TAP_REINSTALL[0] $TAP_REINSTALL[1]
        $taps++; $last = 'reinstall'; $idle = 0
        Start-Sleep -Milliseconds 1300
        continue
    }

    if (Test-Text $xml '风险检测') {
        Tap $TAP_CHECKBOX[0] $TAP_CHECKBOX[1]
        $taps++; $last = 'checkbox'; $idle = 0
        Start-Sleep -Milliseconds 600
        Tap $TAP_CONTINUE[0] $TAP_CONTINUE[1]
        $taps++; $last = 'continue'; $idle = 0
        Start-Sleep -Milliseconds 1500
        continue
    }

    if (Test-Text $xml '继续安装') {
        Tap $TAP_CONTINUE[0] $TAP_CONTINUE[1]
        $taps++; $last = 'continue-only'; $idle = 0
        Start-Sleep -Milliseconds 1500
        continue
    }

    $idle++
    Start-Sleep -Milliseconds 500
}

if (-not $proc.HasExited) {
    try { $proc.Kill() } catch { }
    $elapsed = [int]((Get-Date) - $startedAt).TotalSeconds
    "RESULT=TIMEOUT CODE=-1 taps=$taps ELAPSED=${elapsed}s last=$last idle=$idle"
    exit 3
}

$proc.Refresh()
$code = if ($proc.HasExited) { $proc.ExitCode } else { -1 }
if ($null -eq $code) { $code = -1 }

$outText = ''
if (Test-Path $stdout) { $outText = (Get-Content $stdout -Raw) }
$errText = ''
if (Test-Path $stderr) { $errText = (Get-Content $stderr -Raw) }

Start-Sleep -Milliseconds 800
$after = (& $adb shell dumpsys package $pkg 2>$null | Select-String 'lastUpdateTime') -join ''
$after = $after.Trim()
$elapsed = [int]((Get-Date) - $startedAt).TotalSeconds

$ok = $pkgUpdated -or ($outText -match 'Success') -or
      (($after -ne '') -and ($before -ne '') -and ($after -ne $before))
$result = if ($ok) { 'SUCCESS' } else { 'FAILED' }

"RESULT=$result CODE=$code taps=$taps ELAPSED=${elapsed}s last=$last"
"UPDATED_BEFORE=$before"
"UPDATED_AFTER=$after"

if (-not $ok) {
    $detail = (($outText + ' ' + $errText) -replace '\s+', ' ').Trim()
    if ($detail.Length -gt 200) { $detail = $detail.Substring(0, 200) }
    "DETAIL=$detail"
    exit 1
}

exit 0
