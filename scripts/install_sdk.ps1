$ErrorActionPreference = 'Stop'
$sdkDir = 'D:\Android\sdk'
$cmdlineToolsDir = "$sdkDir\cmdline-tools"
$zipPath = "$sdkDir\cmdline-tools.zip"

if (-not (Test-Path $sdkDir)) {
    New-Item -ItemType Directory -Force -Path $sdkDir | Out-Null
}

$url = 'https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip'
Write-Host "开始下载 Android 官方命令行构建工具: $url"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$webclient = New-Object System.Net.WebClient
$webclient.DownloadFile($url, $zipPath)

Write-Host "下载完成，正在解压至: $cmdlineToolsDir"
Expand-Archive -Path $zipPath -DestinationPath "$cmdlineToolsDir\_temp" -Force
Remove-Item $zipPath -Force

# 官方规范目录结构必须为 cmdline-tools/latest/...
$latestDir = "$cmdlineToolsDir\latest"
if (Test-Path $latestDir) {
    Remove-Item -Recurse -Force $latestDir
}
New-Item -ItemType Directory -Force -Path $latestDir | Out-Null
Move-Item -Path "$cmdlineToolsDir\_temp\cmdline-tools\*" -Destination $latestDir -Force
Remove-Item -Recurse -Force "$cmdlineToolsDir\_temp"

Write-Host "cmdline-tools 安装就绪: $latestDir"
