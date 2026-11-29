param(
    [string]$ReleaseJavaHome = $env:JAVA_HOME,
    [string]$ReleaseAndroidHome = $env:ANDROID_HOME,
    [string]$SigningDirectory = (Join-Path $env:USERPROFILE '.android\b-library-release'),
    [string]$OutputDirectory = '',
    [ValidateSet('complete', 'astro', 'pinkFloyd', 'puebla')]
    [string[]]$Editions = @('complete', 'astro', 'pinkFloyd', 'puebla')
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
if (-not $ReleaseJavaHome -or -not $ReleaseAndroidHome) {
    throw 'Set JAVA_HOME (JDK 17) and ANDROID_HOME before building.'
}
$env:JAVA_HOME = (Resolve-Path -LiteralPath $ReleaseJavaHome).Path
$env:ANDROID_HOME = (Resolve-Path -LiteralPath $ReleaseAndroidHome).Path
$signing = (Resolve-Path -LiteralPath $SigningDirectory).Path
if (-not $OutputDirectory) { $OutputDirectory = Join-Path $repo 'work\release' }
$output = [System.IO.Path]::GetFullPath($OutputDirectory)
New-Item -ItemType Directory -Path $output -Force | Out-Null
$buildTools = Join-Path $env:ANDROID_HOME 'build-tools\35.0.0'
$key = Join-Path $signing 'release.p12'
$lineage = Join-Path $signing 'release.lineage'
$password = Join-Path $signing 'store.pass'
$legacy = Join-Path $env:USERPROFILE '.android\debug.keystore'
foreach ($required in @($key, $lineage, $password, $legacy)) {
    if (-not (Test-Path -LiteralPath $required -PathType Leaf)) { throw "Missing signing input: $required" }
}
function Invoke-Checked([string]$File, [string[]]$Arguments) {
    & $File @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Command failed: $File ($LASTEXITCODE)" }
}
Push-Location -LiteralPath $repo
try {
    $tasks = @($Editions | Select-Object -Unique | ForEach-Object { ":app:assemble$($_.Substring(0, 1).ToUpper() + $_.Substring(1))Release" })
    Invoke-Checked '.\gradlew.bat' ($tasks + @('--console=plain'))
    $config = Get-Content -LiteralPath (Join-Path $repo 'app\build.gradle') -Raw
    $version = [regex]::Match($config, "versionName '([^']+)'").Groups[1].Value
    if (-not $version) { throw 'Missing versionName' }
    $env:BLIBRARY_RELEASE_PASSWORD = (Get-Content -LiteralPath $password -Raw).Trim()
    foreach ($edition in @(@('complete', 'B-Library-Completa'), @('astro', 'B-Library-Astro-Skull'), @('pinkFloyd', 'B-Library-Pink-Floyd'), @('puebla', 'B-Library-Puebla-FC'))) {
        $flavor = $edition[0]
        if ($flavor -notin $Editions) { continue }
        $unsigned = Join-Path $repo "app\build\outputs\apk\$flavor\release\app-$flavor-release-unsigned.apk"
        $aligned = Join-Path $repo "work\aligned-$flavor.apk"
        $apk = Join-Path $output "$($edition[1])-$version.apk"
        Invoke-Checked (Join-Path $buildTools 'zipalign.exe') @('-P', '16', '-f', '4', $unsigned, $aligned)
        # Keep the legacy signer only for pre-Android 9 compatibility. Android 9+ rotates
        # to the production certificate, preserving installed data and URI permissions.
        Invoke-Checked (Join-Path $buildTools 'apksigner.bat') @('sign',
            '--ks', $legacy, '--ks-key-alias', 'androiddebugkey', '--ks-pass', 'pass:android',
            '--next-signer', '--ks', $key, '--ks-key-alias', 'blibrary', '--ks-pass', 'env:BLIBRARY_RELEASE_PASSWORD',
            '--lineage', $lineage, '--rotation-min-sdk-version', '28', '--v4-signing-enabled', 'false', '--out', $apk, $aligned)
        Invoke-Checked (Join-Path $buildTools 'apksigner.bat') @('verify', '--verbose', '--print-certs', $apk)
        Invoke-Checked (Join-Path $buildTools 'zipalign.exe') @('-c', '-P', '16', '4', $apk)
        Get-FileHash -LiteralPath $apk -Algorithm SHA256
    }
} finally {
    Remove-Item Env:BLIBRARY_RELEASE_PASSWORD -ErrorAction SilentlyContinue
    Pop-Location
}
