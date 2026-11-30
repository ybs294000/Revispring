param([switch]$SkipBuild,[switch]$AllowOptionalAi,[switch]$PublicFree)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
Push-Location $projectRoot
try {
    if (-not $SkipBuild) {
        $buildTasks=@(':engine:test',':app:testDebugUnitTest',':app:lintDebug',':app:assembleDebug',':app:assembleRelease',':app:bundleRelease','--console=plain')
        if($PublicFree){$buildTasks += '-PprivateBeta=false'}
        & .\gradlew.bat @buildTasks
        if ($LASTEXITCODE -ne 0) { throw 'Build failed; existing APKs retained.' }
    }
    $sdkRoot = $env:ANDROID_HOME
    if (-not $sdkRoot) { $sdkRoot = $env:ANDROID_SDK_ROOT }
    if (-not $sdkRoot -and $env:LOCALAPPDATA) { $sdkRoot = Join-Path $env:LOCALAPPDATA 'Android/Sdk' }
    if (-not $sdkRoot) { throw 'Set ANDROID_HOME to the Android SDK.' }
    $tools = Get-ChildItem -LiteralPath (Join-Path $sdkRoot 'build-tools') -Directory |
        Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' } | Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
    if (-not $tools) { throw 'Stable SDK build tools are required.' }
    if($PublicFree){
        $releaseConfig=Get-Content 'app/build/generated/source/buildConfig/release/com/studyapp/android/BuildConfig.java' -Raw
        if($releaseConfig -notmatch 'PRIVATE_BETA = false' -or $releaseConfig -notmatch 'BILLING_ENABLED = false'){throw 'Public-free packaging requires a fresh privateBeta=false, enableBilling=false release build.'}
    }
    $metadata = Get-Content app/build/outputs/apk/release/output-metadata.json -Raw | ConvertFrom-Json
    $version = $metadata.elements[0].versionName
    if ($version -notmatch '^\d+\.\d+\.\d+$' -or $version -in @('1.2.0','1.3.0')) { throw 'Candidate version must be new; public 1.2 and 1.3 files stay frozen.' }
    $folder = Join-Path 'artifacts/candidates' $version
    New-Item -ItemType Directory -Path $folder -Force | Out-Null
    $aligned = Join-Path $folder 'aligned.apk'
    $apk = Join-Path $folder $(if($PublicFree){"Revispring-$version.apk"}else{"Revispring-$version-beta.apk"})
    $bundle = Join-Path $folder "Revispring-$version-unsigned.aab"
    & (Join-Path $tools.FullName 'zipalign.exe') -P 16 -f 4 app/build/outputs/apk/release/app-release-unsigned.apk $aligned
    if ($LASTEXITCODE -ne 0) { throw 'Alignment failed.' }
    $key = Join-Path $env:USERPROFILE '.android/debug.keystore'
    # Android's public development-key password; never a production signing key.
    & (Join-Path $tools.FullName 'apksigner.bat') sign --ks $key --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --v4-signing-enabled false --out $apk $aligned
    if ($LASTEXITCODE -ne 0) { throw 'Development signing failed.' }
    $signature = & (Join-Path $tools.FullName 'apksigner.bat') verify --verbose --print-certs $apk
    if ($LASTEXITCODE -ne 0) { throw 'Signature verification failed.' }
    $signature | Set-Content (Join-Path $folder 'signature.txt') -Encoding utf8
    & (Join-Path $tools.FullName 'zipalign.exe') -c -P 16 4 $apk
    if ($LASTEXITCODE -ne 0) { throw 'Final 16-KiB alignment verification failed.' }
    $permissions = & (Join-Path $tools.FullName 'aapt.exe') dump permissions $apk
    if ($LASTEXITCODE -ne 0) { throw 'Could not inspect APK permissions.' }
    if ($permissions -match 'com.android.vending.BILLING') { throw 'This packaging path only ships a purchase-disabled beta.' }
    if ($permissions -match 'android.permission.INTERNET' -and -not $AllowOptionalAi) { throw 'This build includes optional BYOK AI networking. Use -AllowOptionalAi after verifying the off-by-default consent/privacy and request boundaries.' }
    $permissions | Set-Content (Join-Path $folder 'permissions.txt') -Encoding utf8
    Copy-Item -LiteralPath app/build/outputs/bundle/release/app-release.aab -Destination $bundle
    $source = (& git rev-parse HEAD).Trim()
    $files = @($apk,$bundle) | ForEach-Object {
        $file = Get-Item -LiteralPath $_
        $sha = (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
        "$sha  $($file.Name)" | Set-Content ($file.FullName + '.sha256') -Encoding ascii
        [ordered]@{ file=$file.Name; bytes=$file.Length; sha256=$sha }
    }
    [ordered]@{ source=$source; version=$version; versionCode=$metadata.elements[0].versionCode; developmentSignature=$true; privateBeta=(-not $PublicFree.IsPresent); billingEnabled=$false; optionalAiNetwork=$AllowOptionalAi.IsPresent; files=$files } |
        ConvertTo-Json -Depth 5 | Set-Content (Join-Path $folder 'receipt.json') -Encoding utf8
    Write-Output "Candidate: $apk. Existing public APKs were preserved."
} finally { Pop-Location }
