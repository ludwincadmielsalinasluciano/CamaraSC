# Baja las librerías nativas con versión fija y comprueba su huella antes de usarlas.
$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
$deps = Join-Path (Split-Path -Parent $PSScriptRoot) "third_party\_deps"
New-Item -ItemType Directory -Force -Path $deps | Out-Null

$ffmpegVersion = "9.0.2"
$obsVersion = "33.0.3"
$jsonVersion = "3.12.0"

function Assert-Hash([string]$file, [string]$expected) {
    $actual = (Get-FileHash -Algorithm SHA256 $file).Hash
    if ($actual -ne $expected) {
        Remove-Item -Force $file
        throw "La huella de $(Split-Path -Leaf $file) no coincide: se esperaba $expected y llegó $actual."
    }
}

function Get-Ffmpeg {
    $target = Join-Path $deps "ffmpeg"
    if (Test-Path (Join-Path $target "include\libavcodec\avcodec.h")) { return }
    $name = "ffmpeg-$ffmpegVersion-full_build-shared"
    $zip = Join-Path $deps "$name.zip"
    Invoke-WebRequest -UseBasicParsing -Uri "https://github.com/GyanD/codexffmpeg/releases/download/$ffmpegVersion/$name.zip" -OutFile $zip
    Assert-Hash $zip "8D31E162F1616E37AAB3FA2DB991B97E1B8DBEB1C8465FD81A81BE16FF91B328"
    & "$env:SystemRoot\System32\tar.exe" -xf $zip -C $deps
    Rename-Item (Join-Path $deps $name) "ffmpeg"
    Remove-Item -Force $zip
}

function Get-Json {
    $target = Join-Path $deps "json\nlohmann\json.hpp"
    if (Test-Path $target) { return }
    New-Item -ItemType Directory -Force -Path (Split-Path $target) | Out-Null
    Invoke-WebRequest -UseBasicParsing -Uri "https://github.com/nlohmann/json/releases/download/v$jsonVersion/json.hpp" -OutFile $target
    Assert-Hash $target "AAF127C04CB31C406E5B04A63F1AE89369FCCDE6D8FA7CDDA1ED4F32DFC5DE63"
}

# Solo los encabezados: el plugin se enlaza contra el obs.dll que ya trae OBS.
function Get-ObsHeaders {
    $target = Join-Path $deps "obs-studio"
    if (Test-Path (Join-Path $target "libobs\obs-module.h")) { return }
    git clone --quiet --depth 1 --branch $obsVersion --filter=blob:none --sparse https://github.com/obsproject/obs-studio.git $target
    if ($LASTEXITCODE -ne 0) { throw "No se pudieron bajar los encabezados de OBS." }
    git -C $target sparse-checkout set libobs
}

Get-Json
Get-ObsHeaders
Get-Ffmpeg
Write-Output "Librerías nativas listas en $deps"
