Param()
$env:JAVA_HOME = 'D:\Android\jdk'
$env:ANDROID_HOME = 'D:\Android\sdk'
$env:ANDROID_SDK_ROOT = 'D:\Android\sdk'

Set-Location 'D:\task\安卓反代'
Write-Output "Starting Gradle assembleDebug..."
& cmd.exe /c "gradlew.bat assembleDebug --stacktrace"
