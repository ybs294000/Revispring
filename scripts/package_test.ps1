param([switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
Push-Location $projectRoot
try {
    if (-not $SkipBuild) {
        & .\gradlew.bat :engine:test :app:lintDebug :app:assembleDebug :app:assembleRelease :app:bundleRelease --no-parallel --max-workers 2 --console=plain
        if ($LASTEXITCODE -ne 0) { throw 'Build/checks failed; existing artifacts retained.' }
    }
    $sdkRoot = $env:ANDROID_HOME
    if (-not $sdkRoot) { $sdkRoot = $env:ANDROID_SDK_ROOT }
    if (-not $sdkRoot -and $env:LOCALAPPDATA) { $sdkRoot = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    if (-not $sdkRoot) { throw 'Set ANDROID_HOME to your Android SDK.' }
    $buildTools = Get-ChildItem -LiteralPath (Join-Path $sdkRoot 'build-tools') -Directory |
        Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' } |
        Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
    if (-not $buildTools) { throw 'Install stable Android SDK build-tools.' }
    $testKey = Join-Path $env:USERPROFILE '.android\debug.keystore'
    if (-not (Test-Path -LiteralPath $testKey)) { throw 'Local Android debug key missing; build the debug variant first.' }
    $metadata = Get-Content -LiteralPath 'app/build/outputs/apk/release/output-metadata.json' -Raw | ConvertFrom-Json
    $versionName = $metadata.elements[0].versionName
    if ($versionName -notmatch '^\d+\.\d+\.\d+$') { throw 'Unexpected version name.' }
    New-Item -ItemType Directory -Path artifacts -Force | Out-Null
    $apkName = "Revispring-$versionName-test.apk"
    $bundleName = "Revispring-$versionName-unsigned.aab"
    $aligned = 'artifacts/StudyApp-aligned.apk'
    & (Join-Path $buildTools.FullName 'zipalign.exe') -f -p 4 'app/build/outputs/apk/release/app-release-unsigned.apk' $aligned
    if ($LASTEXITCODE -ne 0) { throw 'APK alignment failed.' }
    # Android's public development-key password; no production signing key is used.
    & (Join-Path $buildTools.FullName 'apksigner.bat') sign --ks $testKey --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "artifacts/$apkName" $aligned
    if ($LASTEXITCODE -ne 0) { throw 'Test signing failed.' }
    & (Join-Path $buildTools.FullName 'apksigner.bat') verify "artifacts/$apkName"
    if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
    Copy-Item -LiteralPath 'app/build/outputs/bundle/release/app-release.aab' -Destination "artifacts/$bundleName"
    Copy-Item -LiteralPath "artifacts/$apkName" -Destination 'artifacts/Revispring-LATEST-test.apk'
    Copy-Item -LiteralPath "artifacts/$apkName" -Destination 'artifacts/StudyApp-LATEST-test.apk'
    $checksums = @($apkName, $bundleName) | ForEach-Object {
        $file = Get-Item -LiteralPath "artifacts/$_"
        [ordered]@{ file = $_; bytes = $file.Length; sha256 = (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant() }
    }
    $checksums | ConvertTo-Json | Set-Content -LiteralPath "artifacts/checksums-$versionName.json" -Encoding utf8
    Write-Output "Installable checkpoint: artifacts/Revispring-LATEST-test.apk ($versionName). Development signature only."
    $checksums | ConvertTo-Json
} finally { Pop-Location }
