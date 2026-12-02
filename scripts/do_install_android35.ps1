Param()
$sdkDir = 'D:\Android\sdk'
$sdkManager = "$sdkDir\cmdline-tools\latest\bin\sdkmanager.bat"
$env:JAVA_HOME = 'D:\Android\jdk'
& cmd.exe /c "`"$sdkManager`" --sdk_root=`"$sdkDir`" `"platforms;android-35`" `"build-tools;35.0.0`""
Write-Output "android-35 install finished"
