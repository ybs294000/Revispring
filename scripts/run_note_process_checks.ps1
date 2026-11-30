param([string]$Label='phase6-editor-process-recovery',[ValidateSet('note','qa','question','card')][string[]]$Kinds=@('note','qa','question','card'))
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
    foreach($kind in $Kinds){
    $nonce=[Guid]::NewGuid().ToString('N')
    foreach($step in @(@{Mode='seed';Stage='seeded'},@{Mode='verify';Stage='verified-ready-ack'},@{Mode='verify-ack';Stage='passed'})){
        Adb $device.Serial @('shell','am','start','-W','-n',"$package/com.studyapp.android.DraftProcessHarnessActivity",'--es','nonce',$nonce,'--es','mode',$step.Mode,'--es','kind',$kind) | Out-Null
        $deadline=[DateTime]::UtcNow.AddSeconds(60);$result=$null
        do{
            $raw=& $adb -s $device.Serial shell "run-as $package cat no_backup/draft-process-$nonce.json 2>/dev/null"
            if($LASTEXITCODE -eq 0){try{$parsed=($raw -join "`n") | ConvertFrom-Json;if($parsed.stage -eq 'failed'){throw "Harness failed: $($parsed.error)"};if($parsed.nonce -eq $nonce -and $parsed.kind -eq $kind -and $parsed.stage -eq $step.Stage){$result=$parsed}}catch{if($_.Exception.Message -like 'Harness failed:*'){throw}}}
            if($null -eq $result){Start-Sleep -Milliseconds 250}
        }while($null -eq $result -and [DateTime]::UtcNow -lt $deadline)
        if($null -eq $result){throw "Harness timed out: API$($device.Api) $($step.Mode)"}
        $result | ConvertTo-Json -Depth 6 | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $folder "api$($device.Api)-$kind-$($step.Mode).json")
        if($step.Mode -ne 'verify-ack'){
            $pidBefore=(Adb $device.Serial @('shell','pidof',$package)).Trim()
            if($pidBefore -notmatch '^\d+$' -or [int]$pidBefore -ne $result.pid){throw 'Harness process identity mismatch'}
            # Deliberately kill only this debug package on the verified disposable emulator.
            Adb $device.Serial @('shell','am','force-stop',$package) | Out-Null
            $remaining=& $adb -s $device.Serial shell "pidof $package || true"
            if(($remaining -join '').Trim()){throw 'Debug process did not stop'}
        }
    }
    if($result.firstProcess -eq $result.secondProcess -or $result.pid -eq $result.secondProcess){throw 'Expected distinct process identities'}
    Write-Output "PASS API$($device.Api) $kind : durable raw forms/undo/redo and canonical acknowledgement across two actual force-stops"
    }
    # AGP 9.5 connected tests install without replacement: remove only this verified disposable debug package after success.
    Adb $device.Serial @('uninstall',$package) | Out-Null
}
@{apkSha256=$hash;devices=$devices;actualForceStops=(2*$Kinds.Count*$devices.Count);editorKinds=$Kinds;publicRelease=$false;notes='Synthetic debug-only process checks; separate from UI recreation and physical-device acceptance.'} | ConvertTo-Json -Depth 6 | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $folder 'verification.json')
}finally{foreach($device in $devices){& $adb -s $device.Serial shell input keyevent 224 | Out-Null}}
