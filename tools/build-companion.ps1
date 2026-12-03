$ErrorActionPreference = "Stop"
Push-Location (Join-Path $PSScriptRoot "..")
try {
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
    $bt = "$env:TEMP\bundletool-1.18.2.jar"
    if (!(Test-Path $bt)) { Invoke-WebRequest "https://github.com/google/bundletool/releases/download/1.18.2/bundletool-all-1.18.2.jar" -OutFile $bt }
    & .\gradlew.bat -PAPP_ID_SFX=.companion :fermata:bundleAutoDebug
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed" }
    $aab = Get-ChildItem ".\fermata\build\outputs\bundle\autoDebug" -Filter "*.aab" | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (!$aab) { throw "AAB not found" }
    $key = Join-Path $PWD "res\fermata.jks"
    if (!(Test-Path $key)) { throw "Test signing key missing" }
    $dist = Join-Path $PWD "dist"
    New-Item -ItemType Directory -Force $dist | Out-Null
    $apks = Join-Path $dist "Companion-alpha1.apks"
    & java -jar $bt validate "--bundle=$($aab.FullName)"
    if ($LASTEXITCODE -ne 0) { throw "Bundle validation failed" }
    & java -jar $bt build-apks "--bundle=$($aab.FullName)" "--output=$apks" --mode=universal "--ks=$key" --ks-key-alias=fermata --ks-pass=pass:fermata --key-pass=pass:fermata --overwrite
    if ($LASTEXITCODE -ne 0) { throw "Bundletool failed" }
    Copy-Item $apks (Join-Path $dist "Companion-alpha1.zip") -Force
    Expand-Archive (Join-Path $dist "Companion-alpha1.zip") (Join-Path $dist "companion-universal") -Force
    $apk = Join-Path $dist "HomeCar-2.0.0-alpha.1-test.apk"
    Copy-Item (Join-Path $dist "companion-universal\universal.apk") $apk -Force
    $tools = Get-ChildItem (Join-Path $sdk "build-tools") -Directory | Where-Object { Test-Path (Join-Path $_.FullName "aapt2.exe") } | Sort-Object Name -Descending | Select-Object -First 1
    if (!$tools) { throw "SDK build tools missing" }
    & (Join-Path $tools.FullName "apksigner.bat") verify --print-certs $apk
    if ($LASTEXITCODE -ne 0) { throw "Signature check failed" }
    $badging = & (Join-Path $tools.FullName "aapt2.exe") dump badging $apk
    if ($LASTEXITCODE -ne 0 -or !($badging -match "name='com.renanespinar.homecar.auto.companion.debug' versionCode='274'")) { throw "Wrong package or version" }
    Get-FileHash $apk -Algorithm SHA256
    Write-Host "Experimental APK: $apk" -ForegroundColor Green
} finally { Pop-Location }
