Param()
$target = (Get-Item -LiteralPath '.').FullName
$link = 'D:\task\android-proxy'
if (-not (Test-Path $link)) {
    Write-Output "Creating directory symlink from $link to $target"
    cmd.exe /c "mklink /D `"$link`" `"$target`""
}
Write-Output "Symlink check: $(Test-Path $link)"
