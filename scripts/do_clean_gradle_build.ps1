Param()
$env:JAVA_HOME = 'D:\Android\jdk'
$env:ANDROID_HOME = 'D:\Android\sdk'
$env:ANDROID_SDK_ROOT = 'D:\Android\sdk'
$gradle = 'D:\Android\gradle\gradle-8.9\bin\gradle.bat'

& $gradle -p 'D:\task\安卓反代' assembleDebug --no-daemon
