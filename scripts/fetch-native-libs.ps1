param(
    [string]$Tag = "v1.5.0"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$target = Join-Path $root "app/src/main/jniLibs/arm64-v8a"
New-Item -ItemType Directory -Path $target -Force | Out-Null

Write-Host "Downloading native libraries from release $Tag ..."
gh release download $Tag `
    --repo QCJLchina/magpie-proxy-android `
    --pattern libmagpie.so `
    --pattern libmagpie_bun.so `
    --pattern SHA256SUMS.txt `
    --dir $target `
    --clobber

Push-Location $target
try {
    Get-Content SHA256SUMS.txt | ForEach-Object {
        if ($_ -match '^([0-9a-f]{64})\s+(.+)$') {
            $expected = $Matches[1]
            $file = $Matches[2]
            $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath $file).Hash.ToLower()
            if ($actual -ne $expected) {
                throw "SHA-256 mismatch for $file"
            }
            Write-Host "OK $file"
        }
    }
} finally {
    Pop-Location
}

Write-Host "Native libraries are ready in $target"
