param(
    [switch]$Install,
    [switch]$Release,
    [string]$SigningKey,
    [string]$KeyAlias
)
$ErrorActionPreference = "Stop"
Push-Location (Join-Path $PSScriptRoot "..")
try {
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
    $adb = Join-Path $sdk "platform-tools\adb.exe"
    $bt = "$env:TEMP\bundletool-1.18.2.jar"
    if (!(Test-Path $bt)) {
        Invoke-WebRequest "https://github.com/google/bundletool/releases/download/1.18.2/bundletool-all-1.18.2.jar" -OutFile $bt
    }
    $tools = Get-ChildItem (Join-Path $sdk "build-tools") -Directory |
        Where-Object { Test-Path (Join-Path $_.FullName "apksigner.bat") } |
        Sort-Object Name -Descending | Select-Object -First 1
    if (!$tools) { throw "Android SDK build tools missing" }

    if ($Release) {
        if (!$SigningKey -or !$KeyAlias -or !(Test-Path $SigningKey)) {
            throw "Release requires an existing private distribution keystore and alias."
        }
        $key = (Resolve-Path $SigningKey).Path
        if ($key -eq (Join-Path $PWD "res\fermata.jks")) { throw "Do not distribute with the local test key." }
        $variant = "autoRelease"
        $task = ":fermata:bundleAutoRelease"
        $package = "com.renanespinar.homecar.auto"
        $name = "HomeCar-1.0.0-RC4.apk"
        $sign = @("--ks=$key", "--ks-key-alias=$KeyAlias")
    } else {
        $key = Join-Path $PWD "res\fermata.jks"
        if (!(Test-Path $key)) { throw "Local test key missing; retain the existing signer for upgrades." }
        $variant = "autoDebug"
        $task = ":fermata:bundleAutoDebug"
        $package = "com.renanespinar.homecar.auto.debug"
        $name = "HomeCar-1.0.0-RC4-test.apk"
        $sign = @("--ks=$key", "--ks-key-alias=fermata", "--ks-pass=pass:fermata", "--key-pass=pass:fermata")
    }

    & .\gradlew.bat $task
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed" }
    $aab = Get-ChildItem ".\fermata\build\outputs\bundle\$variant" -Filter "*.aab" |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (!$aab) { throw "AAB missing" }
    & java -jar $bt validate "--bundle=$($aab.FullName)"
    if ($LASTEXITCODE -ne 0) { throw "Bundle validation failed" }

    $dist = Join-Path $PWD "dist"
    New-Item -ItemType Directory -Force $dist | Out-Null
    $work = Join-Path $dist "rc4-work"
    New-Item -ItemType Directory -Force $work | Out-Null
    $apks = Join-Path $work "HomeCar.apks"
    & java -jar $bt build-apks "--bundle=$($aab.FullName)" "--output=$apks" --mode=universal --overwrite @sign
    if ($LASTEXITCODE -ne 0) { throw "Bundletool failed" }
    Copy-Item $apks (Join-Path $work "HomeCar.zip") -Force
    Expand-Archive (Join-Path $work "HomeCar.zip") (Join-Path $work "universal") -Force
    $apk = Join-Path $dist $name
    Copy-Item (Join-Path $work "universal\universal.apk") $apk -Force

    & (Join-Path $tools.FullName "apksigner.bat") verify --verbose --print-certs $apk
    if ($LASTEXITCODE -ne 0) { throw "APK signature verification failed" }
    $badging = & (Join-Path $tools.FullName "aapt2.exe") dump badging $apk
    if ($LASTEXITCODE -ne 0 -or !($badging -match "name='$package' versionCode='273'")) {
        throw "Unexpected package or version"
    }
    $badging | Select-Object -First 1 | Write-Host
    Get-FileHash $apk -Algorithm SHA256
    if ($Install) {
        & $adb -d install -r $apk
        if ($LASTEXITCODE -ne 0) { throw "Installation failed; do not uninstall existing data automatically." }
    }
    Write-Host "APK: $apk" -ForegroundColor Green
} finally {
    Pop-Location
}
