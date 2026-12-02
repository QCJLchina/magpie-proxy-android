$ErrorActionPreference = 'Stop'
$sdkDir = 'D:\Android\sdk'
$sdkManager = "$sdkDir\cmdline-tools\latest\bin\sdkmanager.bat"
$javaHome = 'C:\Users\千尘眷恋\AppData\Local\Lithe\LanguageServers\jdk'

$env:JAVA_HOME = $javaHome
$env:ANDROID_HOME = $sdkDir
$env:ANDROID_SDK_ROOT = $sdkDir

Write-Host "接受 Android SDK 许可协议..."
$processInfo = New-Object System.Diagnostics.ProcessStartInfo
$processInfo.FileName = "cmd.exe"
$processInfo.Arguments = "/c `"$sdkManager`" --sdk_root=`"$sdkDir`" --licenses"
$processInfo.RedirectStandardInput = $true
$processInfo.RedirectStandardOutput = $true
$processInfo.UseShellExecute = $false
$process = [System.Diagnostics.Process]::Start($processInfo)
for ($i = 0; $i -lt 15; $i++) {
    $process.StandardInput.WriteLine("y")
}
$process.StandardInput.Close()
$process.WaitForExit()

Write-Host "安装 platform-tools, platforms;android-34, build-tools;34.0.0..."
& $sdkManager --sdk_root=$sdkDir "platform-tools" "platforms;android-34" "build-tools;34.0.0"

Write-Host "SDK 组件部署完成！"
