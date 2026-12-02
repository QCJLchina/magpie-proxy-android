$ErrorActionPreference = 'Stop'
$src = 'C:\Users\千尘眷恋\AppData\Local\Lithe\LanguageServers\jdk'
$dst = 'D:\Android\jdk'
if (-not (Test-Path $dst)) {
    Write-Output "正在复制 JDK 到全英文字符路径 D:\Android\jdk..."
    Copy-Item -Path $src -Destination $dst -Recurse -Force
    Write-Output "复制完成！"
} else {
    Write-Output "D:\Android\jdk 已存在！"
}
& "$dst\bin\java.exe" -version
