Param()
$gradleZip = 'D:\Android\gradle-8.9-bin.zip'
$gradleDir = 'D:\Android\gradle'
$url = 'https://services.gradle.org/distributions/gradle-8.9-bin.zip'
if (-not (Test-Path "$gradleDir\gradle-8.9\bin\gradle.bat")) {
    Write-Output "Downloading Gradle 8.9..."
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    (New-Object System.Net.WebClient).DownloadFile($url, $gradleZip)
    Write-Output "Extracting Gradle 8.9..."
    Expand-Archive -Path $gradleZip -DestinationPath $gradleDir -Force
    Remove-Item $gradleZip -Force
}
Write-Output "Gradle ready at $gradleDir\gradle-8.9\bin\gradle.bat"
& "$gradleDir\gradle-8.9\bin\gradle.bat" -v
