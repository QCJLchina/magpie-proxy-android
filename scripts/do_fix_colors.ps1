Param()
$content = @"
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="primary">#2563EB</color>
    <color name="primary_dark">#1D4ED8</color>
    <color name="accent">#38BDF8</color>
    <color name="background">#0F172A</color>
    <color name="surface">#1E293B</color>
    <color name="text_primary">#F8FAFC</color>
    <color name="text_secondary">#94A3B8</color>
    <color name="status_green">#10B981</color>
    <color name="status_red">#EF4444</color>
</resources>
"@
[System.IO.File]::WriteAllText('D:\task\android-proxy\app\src\main\res\values\colors.xml', $content, [System.Text.Encoding]::UTF8)
Write-Output "Fixed via symlink path"
