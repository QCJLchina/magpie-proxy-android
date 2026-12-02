Param()
$src = Join-Path $env:LOCALAPPDATA 'Lithe\LanguageServers\jdk'
$dst = 'D:\Android\jdk'
if (-not (Test-Path $dst)) {
    Write-Output "Copying JDK..."
    Copy-Item -LiteralPath $src -Destination $dst -Recurse -Force
    Write-Output "Copy completed."
}
& "$dst\bin\java.exe" -version
