Param()
$env:JAVA_HOME = 'D:\Android\jdk'
$env:ANDROID_HOME = 'D:\Android\sdk'
$env:ANDROID_SDK_ROOT = 'D:\Android\sdk'
$gradle = 'D:\Android\gradle\gradle-8.9\bin\gradle.bat'

Set-Location 'D:\task\安卓反代'
Write-Output "Running Gradle assembleDebug..."
& $gradle assembleDebug --no-daemon --stacktrace
Write-Output "Gradle build finished."
