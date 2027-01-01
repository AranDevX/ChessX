<#
.SYNOPSIS
    Builds the pixel-identical Chessux Android APK by compiling `web/` with
    `--base=/`, embedding `web/dist` into `app/src/main/assets/web/`, running
    all Kotlin unit tests + lint + assembleDebug, and verifying 16 KB zipalign.
#>
param(
    [string]$GoogleClientId = "268169952535-sbal9087m29r9gdnj9v2tsahosjsencj.apps.googleusercontent.com"
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
$WebDir = Join-Path $Root "web"
$AssetsWebDir = Join-Path $Root "app\src\main\assets\web"

Write-Host "==> 1/3 Building Chessux web production bundle..." -ForegroundColor Cyan
Push-Location $WebDir
try {
    $env:VITE_GOOGLE_CLIENT_ID = $GoogleClientId
    npx vite build --base=/
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    Pop-Location
}

Write-Host "==> 2/3 Syncing web/dist into app/src/main/assets/web/..." -ForegroundColor Cyan
if (Test-Path $AssetsWebDir) { Remove-Item -Recurse -Force $AssetsWebDir }
Copy-Item -Recurse -Force (Join-Path $WebDir "dist") $AssetsWebDir

Write-Host "==> 3/3 Running Android unit tests, assembleDebug, lintDebug, and 16 KB zipalign..." -ForegroundColor Cyan
Push-Location $Root
try {
    $env:JAVA_HOME = "E:\AI\Android Studio\jbr"
    .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $ApkPath = Join-Path $Root "app\build\outputs\apk\debug\app-debug.apk"
    $Zipalign = Get-ChildItem -Path "E:\AI\AS\build-tools" -Recurse -Filter "zipalign.exe" |
        Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName
    if ($Zipalign) {
        & $Zipalign -c -P 16 -v 4 $ApkPath | Select-Object -Last 4
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }
    $sizeMb = [math]::Round((Get-Item $ApkPath).Length / 1MB, 2)
    Write-Host "READY: $ApkPath ($sizeMb MB)" -ForegroundColor Green
} finally {
    Pop-Location
}
