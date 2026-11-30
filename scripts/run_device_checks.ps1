param(
    [Parameter(Mandatory=$true)][string]$Label,
    [Parameter(Mandatory=$true)][string]$Classes,
    [Parameter(Mandatory=$true)][int]$MinimumDeviceTests,
    [Parameter(Mandatory=$true)][int]$MinimumEngineTests,
    [switch]$CaptureScreenshots
)
$ErrorActionPreference = 'Stop'
if ($Label -notmatch '^[a-zA-Z0-9_-]{1,60}$' -or $Classes -notmatch '^[a-zA-Z0-9_.$,#]+$') { throw 'Invalid check label or test classes.' }
if ($MinimumDeviceTests -lt 1 -or $MinimumEngineTests -lt 1) { throw 'Expected test counts must be positive.' }
$projectRoot = Split-Path $PSScriptRoot -Parent
$sdkRoot = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA 'Android/Sdk' }
$adb = Join-Path $sdkRoot 'platform-tools/adb.exe'
if (-not (Test-Path -LiteralPath $adb)) { throw 'Set ANDROID_HOME to the Android SDK.' }
# Mutate only these two explicitly verified disposable test emulators, never a physical phone.
$devices = @(
    @{ Serial='emulator-5554'; Name='studyapp_api26'; Api=26 },
    @{ Serial='emulator-5556'; Name='studyapp_api37'; Api=37 }
)
function Invoke-TestAdb([string]$Serial,[string[]]$Arguments) {
    & $adb -s $Serial @Arguments
    if ($LASTEXITCODE -ne 0) { throw "ADB failed for $Serial ($($Arguments[0]))." }
}
foreach ($device in $devices) {
    $name = ([string](& $adb -s $device.Serial emu avd name | Select-Object -First 1)).Trim()
    $qemu = ([string](& $adb -s $device.Serial shell getprop ro.kernel.qemu)).Trim()
    $api = ([string](& $adb -s $device.Serial shell getprop ro.build.version.sdk)).Trim()
    $boot = ([string](& $adb -s $device.Serial shell getprop sys.boot_completed)).Trim()
    if ($name -ne $device.Name -or $qemu -ne '1' -or $api -ne [string]$device.Api -or $boot -ne '1') { throw "Test emulator preflight failed for $($device.Serial). Resume/boot it before retrying." }
}
$previousSerial = $env:ANDROID_SERIAL
$folder = Join-Path $projectRoot "artifacts/verification/$Label/native"
New-Item -ItemType Directory -Path $folder -Force | Out-Null
Push-Location $projectRoot
try {
    foreach ($device in $devices) {
        # Sleeping an idle display reduces rendering CPU while keeping ADB property discovery alive.
        foreach ($other in $devices | Where-Object { $_.Serial -ne $device.Serial }) { Invoke-TestAdb $other.Serial @('shell','input','keyevent','KEYCODE_SLEEP') }
        Invoke-TestAdb $device.Serial @('shell','input','keyevent','KEYCODE_WAKEUP')
        Invoke-TestAdb $device.Serial @('shell','wm','dismiss-keyguard')
        # AGP installs without replacement. Remove only fixed debug packages on these verified disposable AVDs.
        foreach ($debugPackage in @('com.studyapp.android.debug.test','com.studyapp.android.debug')) {
            $existingDebug = & $adb -s $device.Serial shell pm path $debugPackage
            if ($existingDebug) { Invoke-TestAdb $device.Serial @('uninstall',$debugPackage) | Out-Null }
        }
        $env:ANDROID_SERIAL = $device.Serial
        $tasks = @(':app:connectedDebugAndroidTest')
        if($Classes -ne 'ALL'){$tasks += "-Pandroid.testInstrumentationRunnerArguments.class=$Classes"}
        if ($CaptureScreenshots -and $device.Api -ge 37) { $tasks += '-Pandroid.testInstrumentationRunnerArguments.capturePhaseSixScreenshots=true' }
        try { & (Join-Path $PSScriptRoot 'run_checks.ps1') -Label "$Label-api$($device.Api)" -Tasks $tasks }
        catch {
            Get-ChildItem -Path 'app/build/outputs/androidTest-results/connected/debug' -Filter 'TEST-*.xml' -ErrorAction SilentlyContinue | ForEach-Object {Copy-Item -LiteralPath $_.FullName -Destination (Join-Path $folder ("FAILED-api$($device.Api)-"+$_.Name))}
            throw
        }
        & python (Join-Path $PSScriptRoot 'verify_test_results.py') --expected-devices 1 --min-device-tests $MinimumDeviceTests --min-engine-tests $MinimumEngineTests
        if ($LASTEXITCODE -ne 0) { throw 'Selected-device XML verification failed.' }
        $reports = @(Get-ChildItem -Path 'app/build/outputs/androidTest-results/connected/debug/TEST-*.xml')
        if ($reports.Count -ne 1) { throw 'Expected exactly one selected-device report.' }
        Copy-Item -LiteralPath $reports[0].FullName -Destination $folder
    }
    # Gradle clears the output directory on each invocation; retain both verified device reports.
    foreach ($device in $devices) {
        $report = Join-Path $folder "TEST-$($device.Name)(AVD) - $(if($device.Api -eq 26){'8.0.0'}else{'17'}).xml"
        if (-not (Test-Path -LiteralPath $report)) { throw "Missing verified report: $report" }
        Copy-Item -LiteralPath $report -Destination 'app/build/outputs/androidTest-results/connected/debug'
    }
    & python (Join-Path $PSScriptRoot 'verify_test_results.py') --expected-devices 2 --min-device-tests $MinimumDeviceTests --min-engine-tests $MinimumEngineTests
    if ($LASTEXITCODE -ne 0) { throw 'Combined XML verification failed.' }
} finally {
    foreach ($device in $devices) {
        & $adb -s $device.Serial shell input keyevent KEYCODE_WAKEUP
        & $adb -s $device.Serial shell wm dismiss-keyguard
    }
    if ($null -eq $previousSerial) { Remove-Item Env:ANDROID_SERIAL -ErrorAction SilentlyContinue } else { $env:ANDROID_SERIAL = $previousSerial }
    Pop-Location
}
