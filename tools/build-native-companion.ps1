param(
    [string]$Destination,
    [string]$FirebaseConfig,
    [string]$PushUrl,
    [string]$RateLimitUrl
)
$ErrorActionPreference = "Stop"
$root = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
if (!$Destination) { $Destination = Join-Path $root "build\native-companion-alpha10" }
$Destination = [System.IO.Path]::GetFullPath($Destination)
Push-Location $root
try {
    git submodule update --init vendor/home-assistant-android
    if ($LASTEXITCODE -ne 0) { throw "Upstream checkout failed" }
    $prep = @("$root\integrations\companion-native\prepare.py","--destination",$Destination)
    if ($FirebaseConfig -or $PushUrl -or $RateLimitUrl) {
        if (!$FirebaseConfig -or !$PushUrl -or !$RateLimitUrl) { throw "Provide all Firebase and relay parameters" }
        $prep += @("--firebase-config",(Resolve-Path $FirebaseConfig).Path,"--push-url",$PushUrl,"--rate-limit-url",$RateLimitUrl)
    }
    & py -3 @prep
    if ($LASTEXITCODE -ne 0) { throw "Companion preparation failed; inspect the new checkout" }
    Push-Location $Destination
    try {
        & .\gradlew.bat :app:assembleFullDebug
        if ($LASTEXITCODE -ne 0) { throw "Native Companion build failed; check upstream SDK/JDK and Gradle requirements" }
        $apk = Get-ChildItem ".\app\build\outputs\apk\full\debug" -Filter "*.apk" -Recurse | Select-Object -First 1
        if (!$apk) { throw "APK not found" }
        $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
        $tools = Get-ChildItem (Join-Path $sdk "build-tools") -Directory | Where-Object { Test-Path (Join-Path $_.FullName "aapt2.exe") } | Sort-Object Name -Descending | Select-Object -First 1
        if (!$tools) { throw "SDK build tools missing" }
        & (Join-Path $tools.FullName "apksigner.bat") verify --print-certs $apk.FullName
        if ($LASTEXITCODE -ne 0) { throw "Signature verification failed" }
        $badging = & (Join-Path $tools.FullName "aapt2.exe") dump badging $apk.FullName
        if ($LASTEXITCODE -ne 0 -or !($badging -match "name='com.renanespinar.homecar.companion.debug' versionCode='283'")) { throw "Unexpected identity/version" }
        $dist = Join-Path $root "dist"
        New-Item -ItemType Directory -Force $dist | Out-Null
        $out = Join-Path $dist "HomeCar-2.0.0-alpha.10-native-test.apk"
        Copy-Item $apk.FullName $out -Force
        Get-FileHash $out -Algorithm SHA256
        Write-Host "Experimental APK: $out" -ForegroundColor Green
    } finally { Pop-Location }
} finally { Pop-Location }
