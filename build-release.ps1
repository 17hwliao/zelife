param(
    [switch]$SkipTests,
    [switch]$InstallToDevice
)

$ErrorActionPreference = 'Stop'

# Configure local Android toolchain automatically (prefer Android Studio JBR 21 over system JDK 25+)
if (-not $env:ANDROID_HOME) {
    $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
}
$studioJbr = 'C:\Program Files\Android\Android Studio\jbr'
if (Test-Path $studioJbr) {
    $env:JAVA_HOME = $studioJbr
    $env:PATH = "$studioJbr\bin;$env:PATH"
}

$gradleBat = Get-ChildItem "$env:USERPROFILE\.gradle\wrapper\dists\gradle-8.14.3-bin" -Recurse -Filter "gradle.bat" -ErrorAction SilentlyContinue |
    Select-Object -First 1 -ExpandProperty FullName
if (-not $gradleBat) {
    $gradleBat = (Get-Command gradle -ErrorAction SilentlyContinue).Source
}
if (-not $gradleBat) {
    throw "Gradle executable not found. Please install Gradle 8.14.3 or run via Android Studio."
}

$sha = [System.Security.Cryptography.SHA256]::Create()
$hashBytes = $sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($PSScriptRoot))
$sourceHash = ([BitConverter]::ToString($hashBytes) -replace '-', '').Substring(0, 12)
$asciiBuildRoot = Join-Path $env:TEMP "lifebutler-build-$sourceHash"

Push-Location $PSScriptRoot
try {
    $tasks = @()
    if (-not $SkipTests) { $tasks += 'testDebugUnitTest' }
    $tasks += 'assembleRelease'

    Write-Host "Running Gradle tasks: $($tasks -join ', ')"
    Write-Host "ASCII build root: $asciiBuildRoot"
    & $gradleBat "-PlifeBuildRoot=$asciiBuildRoot" @tasks --console=plain
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle build failed with exit code $LASTEXITCODE"
    }

    $apkSource = Join-Path $asciiBuildRoot 'app\outputs\apk\release\app-release.apk'
    if (-not (Test-Path $apkSource)) {
        throw "Signed release APK not found at $apkSource"
    }

    $outDir = Join-Path $PSScriptRoot 'release-output'
    New-Item -ItemType Directory -Force -Path $outDir | Out-Null
    $apkDest = Join-Path $outDir 'LifeButler-release-signed.apk'
    Copy-Item -LiteralPath $apkSource -Destination $apkDest -Force

    $apksigner = Join-Path $env:ANDROID_HOME 'build-tools\36.1.0\apksigner.bat'
    if (Test-Path $apksigner) {
        Write-Host "Verifying APK signature..."
        & $apksigner verify --print-certs $apkDest
        if ($LASTEXITCODE -ne 0) {
            throw "APK signature verification failed!"
        }
    }

    if ($InstallToDevice) {
        $adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
        if (Test-Path $adb) {
            & $adb install -r $apkDest
        }
    }

    Write-Host "DONE: Signed Release APK -> $apkDest"
} finally {
    Pop-Location
}
