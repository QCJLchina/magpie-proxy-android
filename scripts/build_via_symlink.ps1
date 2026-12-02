Param()
$env:JAVA_HOME = 'D:\Android\jdk'
$env:ANDROID_HOME = 'D:\Android\sdk'
$env:ANDROID_SDK_ROOT = 'D:\Android\sdk'
$gradle = 'D:\Android\gradle\gradle-8.9\bin\gradle.bat'

Set-Location 'D:\Android'
Write-Output "Running Gradle assembleDebug via D:\task\android-proxy..."
& $gradle -p 'D:\task\android-proxy' assembleDebug --no-daemon
Write-Output "Done"
