param(
    [string]$Label='phase6-ai-process-recovery',
    [ValidateNotNullOrEmpty()][ValidateSet('emulator-5554','emulator-5556')][string[]]$Serial=@('emulator-5554','emulator-5556')
)
$ErrorActionPreference='Stop'
if($Label -notmatch '^[a-zA-Z0-9_-]{1,60}$'){throw 'Invalid label'}
$root=Split-Path $PSScriptRoot -Parent
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{Join-Path $env:LOCALAPPDATA 'Android/Sdk'}
$adb=Join-Path $sdk 'platform-tools/adb.exe'
$apk=Join-Path $root 'app/build/outputs/apk/debug/app-debug.apk'
$folder=Join-Path $root "artifacts/verification/$Label"
New-Item -ItemType Directory -Force -Path $folder | Out-Null
$package='com.studyapp.android.debug'
$devices=@(@{Serial='emulator-5554';Name='studyapp_api26';Api='26'},@{Serial='emulator-5556';Name='studyapp_api37';Api='37'})
$devices=@($devices | Where-Object {$_.Serial -in $Serial})
function Adb([string]$Serial,[string[]]$ArgsList){$output=& $adb -s $Serial @ArgsList;if($LASTEXITCODE -ne 0){throw "ADB failed: $Serial $($ArgsList[0])"};return $output}
foreach($device in $devices){
    if((Adb $device.Serial @('emu','avd','name') | Select-Object -First 1).Trim() -ne $device.Name -or (Adb $device.Serial @('shell','getprop','ro.kernel.qemu')).Trim() -ne '1' -or (Adb $device.Serial @('shell','getprop','ro.build.version.sdk')).Trim() -ne $device.Api){throw 'Disposable emulator preflight failed'}
}
$hash=(Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
try{
foreach($device in $devices){
    foreach($other in $devices | Where-Object {$_.Serial -ne $device.Serial}){Adb $other.Serial @('shell','input','keyevent','223') | Out-Null}
    Adb $device.Serial @('shell','input','keyevent','224') | Out-Null
    Adb $device.Serial @('shell','wm','dismiss-keyguard') | Out-Null
    Adb $device.Serial @('install','-r',$apk) | Out-Null
    $installed=(Adb $device.Serial @('shell','pm','path',$package) | Select-Object -First 1).Trim().Replace('package:','')
    if($installed -notmatch '^/data/app/[^\s]+/base.apk$'){throw 'Unexpected debug package path'}
    $installedCopy=Join-Path $folder "installed-api$($device.Api).apk"
    Adb $device.Serial @('pull',$installed,$installedCopy) | Out-Null
    if((Get-FileHash -LiteralPath $installedCopy -Algorithm SHA256).Hash.ToLowerInvariant() -ne $hash){throw 'Installed APK hash mismatch'}
    Remove-Item -LiteralPath $installedCopy
    foreach($scenario in @('preview','request','result','saved')){
        $nonce=[Guid]::NewGuid().ToString('N')
        foreach($step in @(@{Mode='seed';Stage='seeded'},@{Mode='verify';Stage='passed'})){
            Adb $device.Serial @('shell','am','start','-W','-n',"$package/com.studyapp.android.AiProcessHarnessActivity",'--es','nonce',$nonce,'--es','mode',$step.Mode,'--es','scenario',$scenario) | Out-Null
            $deadline=[DateTime]::UtcNow.AddSeconds(60);$result=$null
            do {
                $raw=& $adb -s $device.Serial shell "run-as $package cat no_backup/ai-process-$nonce.json 2>/dev/null"
                if($LASTEXITCODE -eq 0){
                    try {
                        $parsed=($raw -join "`n") | ConvertFrom-Json
                        if($parsed.stage -eq 'failed'){
                            $parsed | ConvertTo-Json -Depth 6 | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $folder "api$($device.Api)-$scenario-failed.json")
                            throw "Harness failed: $($parsed.error), line $($parsed.line)"
                        }
                        if($parsed.nonce -eq $nonce -and $parsed.scenario -eq $scenario -and $parsed.stage -eq $step.Stage){$result=$parsed}
                    }catch{if($_.Exception.Message -like 'Harness failed:*'){throw}}
                }
                if($null -eq $result){Start-Sleep -Milliseconds 200}
            }while($null -eq $result -and [DateTime]::UtcNow -lt $deadline)
            if($null -eq $result){throw "Harness timed out: API$($device.Api) $scenario $($step.Mode)"}
            $result | ConvertTo-Json -Depth 6 | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $folder "api$($device.Api)-$scenario-$($step.Mode).json")
            if($step.Mode -eq 'seed'){
                $pidBefore=(Adb $device.Serial @('shell','pidof',$package)).Trim()
                if($pidBefore -notmatch '^\d+$' -or [int]$pidBefore -ne $result.pid){throw 'Harness process identity mismatch'}
                Adb $device.Serial @('shell','am','force-stop',$package) | Out-Null
                $remaining=& $adb -s $device.Serial shell "pidof $package || true"
                if(($remaining -join '').Trim()){throw 'Debug process did not stop'}
            }else {
                if($result.firstProcess -eq $result.pid -or -not $result.keyReopened -or -not $result.keyForgotten -or -not $result.imageRetainedAfterPurge -or $result.automaticRequests -ne 0 -or $result.liveNetwork){throw 'Incomplete synthetic process-recovery receipt'}
            }
        }
        Write-Output "PASS API$($device.Api) $scenario : actual force-stop, distinct process, Keystore reopen, image retention, no automatic requests and key removal"
    }
    Adb $device.Serial @('uninstall',$package) | Out-Null
}
@{apkSha256=$hash;devices=$devices;actualForceStops=(4*$devices.Count);scenarios=@('preview','request','result','saved');publicRelease=$false;liveNetwork=$false;notes='Synthetic-key debug-only real process checks. No provider request, no owner-phone mutation.'} | ConvertTo-Json -Depth 6 | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $folder 'verification.json')
}finally{foreach($device in $devices){& $adb -s $device.Serial shell input keyevent 224 | Out-Null}}
