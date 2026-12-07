$ErrorActionPreference = 'Stop'

$libsDir = Join-Path $PSScriptRoot 'app\libs'
$modelDir = Join-Path $PSScriptRoot 'app\src\main\assets\asr-model'
$tmpDir = Join-Path $env:TEMP 'zelife-asr-dl'
New-Item -ItemType Directory -Force -Path $libsDir, $modelDir, $tmpDir | Out-Null

$aarDest = Join-Path $libsDir 'sherpa-onnx-2.0.3.aar'
if (-not (Test-Path $aarDest)) {
    Write-Host 'Downloading sherpa-onnx-2.0.3.aar...'
    curl.exe -fL 'https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-2.0.3.aar' -o $aarDest
    if ($LASTEXITCODE -ne 0) { throw 'Failed to download sherpa-onnx AAR' }
}

$modelOnnx = Join-Path $modelDir 'model.int8.onnx'
$tokensTxt = Join-Path $modelDir 'tokens.txt'
if (-not (Test-Path $modelOnnx) -or -not (Test-Path $tokensTxt)) {
    $tarDest = Join-Path $tmpDir 'paraformer-zh-small.tar.bz2'
    if (-not (Test-Path $tarDest)) {
        Write-Host 'Downloading sherpa-onnx-paraformer-zh-small-2024-03-09.tar.bz2...'
        curl.exe -fL 'https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-paraformer-zh-small-2024-03-09.tar.bz2' -o $tarDest
        if ($LASTEXITCODE -ne 0) { throw 'Failed to download Paraformer Chinese ASR model' }
    }
    tar -xjf $tarDest -C $tmpDir
    $extracted = Get-ChildItem -Path $tmpDir -Directory | Where-Object { $_.Name -like 'sherpa-onnx-paraformer-zh-small*' } | Select-Object -First 1
    Copy-Item -LiteralPath (Join-Path $extracted.FullName 'model.int8.onnx') -Destination $modelOnnx -Force
    Copy-Item -LiteralPath (Join-Path $extracted.FullName 'tokens.txt') -Destination $tokensTxt -Force
}

Write-Host "Offline ASR assets ready: $aarDest + $modelDir"
