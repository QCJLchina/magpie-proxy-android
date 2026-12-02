Param()
$manifestPath = 'D:\task\android-proxy\app\src\main\AndroidManifest.xml'
$xml = [System.IO.File]::ReadAllText($manifestPath, [System.Text.Encoding]::UTF8)
$xml = $xml.Replace('android:icon="@mipmap/ic_launcher"', 'android:icon="@android:drawable/ic_dialog_info"')
$xml = $xml.Replace('android:roundIcon="@mipmap/ic_launcher_round"', '')
[System.IO.File]::WriteAllText($manifestPath, $xml, [System.Text.Encoding]::UTF8)
Write-Output "Manifest icon updated to standard Android drawable"
