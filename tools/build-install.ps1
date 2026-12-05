# Build the debug APK and install it on the device in one shot.
#
# The agent should run this as a background job and read one job_output; the
# whole point is to replace "gradle build" + "device_ui polling" with one call.
#
# Usage:
#   powershell -ExecutionPolicy Bypass -File tools\build-install.ps1 [-TimeoutSec 900] [-SkipInstall] [-Apk <path>]
#
# Output (single tail):
#   BUILD=OK|FAILED GRADLE_SEC=<n> [ERRORS=<first compiler errors>]
#   INSTALL=SUCCESS|FAILED taps=<n> INSTALL_SEC=<n> UPDATED_AFTER=...
#   RESULT=OK|BUILD_FAILED|INSTALL_FAILED
#
# ASCII-only file.

param(
    [int]$TimeoutSec = 900,
    [switch]$SkipInstall,
    [string]$Apk = '',
    [string]$GradleBat = "$env:USERPROFILE\.gradle\wrapper\dists\gradle-9.6.0-bin\3yr5qo1p853jn7m5o1j0u2qkd\gradle-9.6.0\bin\gradle.bat",
    [string]$JavaHome = 'D:\Android Studio\jbr'
)

$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($Apk)) {
    $Apk = Join-Path $root 'app\build\outputs\apk\debug\app-debug.apk'
}

if (-not (Test-Path $GradleBat)) {
    $wrapper = Join-Path $root 'gradlew.bat'
    if (Test-Path $wrapper) { $GradleBat = $wrapper } else {
        "RESULT=BUILD_FAILED REASON=gradle-not-found PATH=$GradleBat"
        exit 2
    }
}

if (Test-Path $JavaHome) { $env:JAVA_HOME = $JavaHome }

$gradleOut = Join-Path $env:TEMP 'dsh-gradle-out.txt'
$gradleErr = Join-Path $env:TEMP 'dsh-gradle-err.txt'
Remove-Item $gradleOut, $gradleErr -ErrorAction SilentlyContinue

$buildStart = Get-Date
$proc = Start-Process -FilePath $GradleBat `
    -ArgumentList @(':app:assembleDebug', '--console=plain') `
    -WorkingDirectory $root -NoNewWindow -PassThru `
    -RedirectStandardOutput $gradleOut -RedirectStandardError $gradleErr

$deadline = (Get-Date).AddSeconds($TimeoutSec)
while (-not $proc.HasExited -and (Get-Date) -lt $deadline) {
    Start-Sleep -Milliseconds 500
}

if (-not $proc.HasExited) {
    try { $proc.Kill() } catch { }
    $sec = [int]((Get-Date) - $buildStart).TotalSeconds
    "RESULT=BUILD_FAILED REASON=timeout GRADLE_SEC=$sec"
    exit 3
}

$proc.Refresh()
$code = $proc.ExitCode
if ($null -eq $code) { $code = -1 }
$sec = [int]((Get-Date) - $buildStart).TotalSeconds

$out = ''
if (Test-Path $gradleOut) { $out = (Get-Content $gradleOut -Raw) }
$err = ''
if (Test-Path $gradleErr) { $err = (Get-Content $gradleErr -Raw) }
$all = "$out`n$err"

$buildOk = ($out -match 'BUILD SUCCESSFUL')
if (-not $buildOk) {
    $errors = @()
    foreach ($line in ($all -split "`r?`n")) {
        if ($line -match '^\s*e: ') { $errors += $line.Trim() }
        if ($errors.Count -ge 6) { break }
    }
    "BUILD=FAILED GRADLE_SEC=$sec CODE=$code"
    if ($errors.Count -gt 0) { "ERRORS=" + (($errors -join ' || ') -replace '\s+', ' ') }
    "RESULT=BUILD_FAILED"
    exit 1
}

"BUILD=OK GRADLE_SEC=$sec"

if ($SkipInstall) {
    "RESULT=OK SKIP_INSTALL=1"
    exit 0
}

if (-not (Test-Path $Apk)) {
    "RESULT=INSTALL_FAILED REASON=apk-not-found PATH=$Apk"
    exit 4
}

$installScript = Join-Path $PSScriptRoot 'install-apk.ps1'
$installOut = & powershell -NoProfile -ExecutionPolicy Bypass -File $installScript -Apk $Apk 2>&1
$installText = ($installOut -join "`n")

$installOk = $installText -match 'RESULT=SUCCESS'
$taps = ''
$m = [regex]::Match($installText, 'taps=(\d+)')
if ($m.Success) { $taps = $m.Groups[1].Value }
$elapsedLine = [regex]::Match($installText, 'ELAPSED=(\d+)s')
$installSec = if ($elapsedLine.Success) { $elapsedLine.Groups[1].Value } else { '?' }
$updated = [regex]::Match($installText, 'UPDATED_AFTER=([^\r\n]+)')
$after = if ($updated.Success) { $updated.Groups[1].Value.Trim() } else { '' }

if ($installOk) {
    "INSTALL=SUCCESS taps=$taps INSTALL_SEC=${installSec} UPDATED_AFTER=$after"
    "RESULT=OK"
    exit 0
}

"INSTALL=FAILED taps=$taps INSTALL_SEC=${installSec}"
$detail = [regex]::Match($installText, 'DETAIL=([^\r\n]+)')
if ($detail.Success) { "DETAIL=" + $detail.Groups[1].Value.Trim() }
"RESULT=INSTALL_FAILED"
exit 5
