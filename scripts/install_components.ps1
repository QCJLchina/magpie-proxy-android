$ErrorActionPreference = 'Stop'
$sdkDir = 'D:\Android\sdk'
$sdkManager = "$sdkDir\cmdline-tools\latest\bin\sdkmanager.bat"
$javaHome = 'C:\Users\千尘眷恋\AppData\Local\Lithe\LanguageServers\jdk'

$env:JAVA_HOME = $javaHome
$env:ANDROID_HOME = $sdkDir
$env:ANDROID_SDK_ROOT = $sdkDir

Write-Output "Accepting Android SDK licenses..."
$licensesDir = "$sdkDir\licenses"
if (-not (Test-Path $licensesDir)) {
    New-Item -ItemType Directory -Force -Path $licensesDir | Out-Null
}
Set-Content -Path "$licensesDir\android-sdk-license" -Value "24333f8a63b6825ea9c5514f83c2829b004d1fee`n84831b9409646a2b8e388d73b5365fa72167ed44`nd56f5187479451eabf01fb78af6dfcb131a6481e"
Set-Content -Path "$licensesDir\android-sdk-preview-license" -Value "84831b9409646a2b8e388d73b5365fa72167ed44"

Write-Output "Installing platform-tools, platforms;android-34, build-tools;34.0.0..."
& cmd.exe /c "`"$sdkManager`" --sdk_root=`"$sdkDir`" `"platform-tools`" `"platforms;android-34`" `"build-tools;34.0.0`""
Write-Output "Done"
