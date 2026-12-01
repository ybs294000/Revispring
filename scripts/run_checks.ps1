param(
    [string[]]$Tasks = @(':engine:test'),
    [string]$Label = 'checks'
)
$ErrorActionPreference = 'Stop'
if ($Label -notmatch '^[a-zA-Z0-9_-]{1,80}$') { throw 'Use a short log label.' }
if ($Tasks | Where-Object { $_ -match '(?i)(password|api.?key|secret|token)=' }) { throw 'Pass secrets through private configuration, never build arguments.' }
$projectRoot = Split-Path $PSScriptRoot -Parent
if($Tasks -contains ':app:connectedDebugAndroidTest') {
    $serial=$env:ANDROID_SERIAL
    $expectedAvd=@{'emulator-5554'='studyapp_api26';'emulator-5556'='studyapp_api37'}
    if(-not $expectedAvd.ContainsKey([string]$serial)){throw 'Select a verified disposable emulator with ANDROID_SERIAL.'}
    $sdkRoot=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{Join-Path $env:LOCALAPPDATA 'Android/Sdk'}
    $adb=Join-Path $sdkRoot 'platform-tools/adb.exe'
    if(([string](& $adb -s $serial emu avd name | Select-Object -First 1)).Trim() -ne $expectedAvd[$serial] -or ([string](& $adb -s $serial shell getprop sys.boot_completed)).Trim() -ne '1'){throw 'Test emulator is wrong or not booted.'}
    & $adb -s $serial shell input keyevent KEYCODE_WAKEUP | Out-Null
    & $adb -s $serial shell wm dismiss-keyguard | Out-Null
    $dump=& $adb -s $serial shell uiautomator dump /sdcard/studyapp-test-preflight.xml
    if($LASTEXITCODE -ne 0 -or [string]::Join(' ',$dump) -notmatch 'dumped to:'){throw 'Could not inspect the test window.'}
    $window=& $adb -s $serial shell cat /sdcard/studyapp-test-preflight.xml
    if($LASTEXITCODE -ne 0 -or [string]::Join(' ',$window) -match 'android:id/aerr_(wait|close)'){throw 'An Android system/app error dialog blocks this emulator. Restore device health before testing.'}
    Write-Output "Device preflight passed: $serial"
}
$folder = Join-Path $projectRoot 'logs/phase-six'
New-Item -ItemType Directory -Path $folder -Force | Out-Null
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss-fff'
$log = Join-Path $folder "$stamp-$Label.log"
Push-Location $projectRoot
try {
    & .\gradlew.bat @Tasks --console=plain *> $log
    $code = $LASTEXITCODE
    Write-Output "Log: $log"
    Get-Content -LiteralPath $log -Tail 10
    if ($code -ne 0) { throw "Checks failed (exit $code); inspect the dedicated log." }
} finally { Pop-Location }
