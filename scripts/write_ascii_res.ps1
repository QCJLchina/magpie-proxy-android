Param()
$xml = @'
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="app_name">Magpie Proxy</string>
    <string name="notification_channel_name">Magpie Daemon Channel</string>
    <string name="notification_channel_desc">Keeps Magpie Proxy Daemon active in background</string>
    <string name="service_running_title">Magpie Proxy is Running</string>
    <string name="service_running_desc">Endpoint: 127.0.0.1:3425</string>
    <string name="action_stop">Stop</string>
    <string name="action_open">Open</string>
</resources>
'@
[System.IO.File]::WriteAllText('D:\task\android-proxy\app\src\main\res\values\strings.xml', $xml.Trim(), [System.Text.Encoding]::UTF8)
Write-Output "Wrote pure ASCII strings.xml"
