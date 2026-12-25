# Compila los servicios y adaptadores de C++. Con -Test corre también sus pruebas, varias a la vez.
# Con -Lint revisa el formato y las reglas del código.
param([switch]$Test, [switch]$Lint, [string]$BuildDir = "native-build", [string]$Target = "all")
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$build = Join-Path $root $BuildDir

function Find-Tool([string]$name) {
    $command = Get-Command $name -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    $packages = Join-Path $env:LOCALAPPDATA "Microsoft\WinGet\Packages"
    $found = Get-ChildItem $packages -Recurse -Filter "$name.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($found) { return $found.FullName }
    throw "No se encontró '$name'. Instálalo con winget (CMake, Ninja, LLVM-MinGW)."
}

function Invoke-Checked([string]$program, [string[]]$arguments) {
    & $program @arguments
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

if (-not (Test-Path (Join-Path $root "third_party\_deps\ffmpeg"))) { & (Join-Path $PSScriptRoot "fetch-native-deps.ps1") }

$cmake = Find-Tool "cmake"
if (-not (Test-Path (Join-Path $build "build.ninja"))) {
    $clang = Find-Tool "clang++"
    Invoke-Checked $cmake @("-S", $root, "-B", $build, "-G", "Ninja", "-DCMAKE_BUILD_TYPE=Release",
        "-DCMAKE_CXX_COMPILER=$clang", "-DCMAKE_C_COMPILER=$(Join-Path (Split-Path $clang) 'clang.exe')",
        "-DCMAKE_MAKE_PROGRAM=$(Find-Tool 'ninja')")
}
Invoke-Checked $cmake @("--build", $build, "--target", $Target)
if ($Test) {
    Invoke-Checked (Join-Path (Split-Path $cmake) "ctest.exe") @("--test-dir", $build, "--output-on-failure", "-j", "4", "--timeout", "60")
}
if ($Lint) {
    $sources = Get-ChildItem (Join-Path $root "services"), (Join-Path $root "adapters"), (Join-Path $root "libs\native") -Recurse -Include *.cpp, *.h |
        ForEach-Object FullName
    Invoke-Checked (Find-Tool "clang-format") (@("--dry-run", "--Werror") + $sources)
    # Las pruebas pueden tener funciones largas y repetidas: se revisa lo demás, cuatro archivos a la vez.
    $tidy = Find-Tool "clang-tidy"
    $jobs = $sources | Where-Object { $_ -like "*.cpp" -and $_ -notlike "*Test.cpp" -and $_ -notlike "*\tests\*" } | ForEach-Object {
        while (@(Get-Job -State Running).Count -ge 4) { Start-Sleep -Milliseconds 50 }
        Start-Job -ArgumentList $tidy, $build, $_ {
            param($program, $folder, $file)
            $report = & $program -p $folder --quiet $file 2>$null
            [pscustomobject]@{ Failed = $LASTEXITCODE -ne 0; Report = $report -join "`n" }
        }
    }
    $failed = @($jobs | Receive-Job -Wait -AutoRemoveJob | Where-Object Failed)
    $failed | ForEach-Object { Write-Host $_.Report }
    if ($failed) { exit 1 }
}
