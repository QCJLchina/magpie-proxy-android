Param()
Set-Location 'D:\task\android-proxy'
$source = 'app/src/main/java/com/magpie/proxy/ui/MainActivity.java'
$text = [System.IO.File]::ReadAllText($source, [System.Text.Encoding]::UTF8)
$text = $text.Replace('Bridge', 'Bridge')
$text = $text -replace '(?m)^.*Bridge\s*$', '        // Native bridge for clipboard, service lifecycle and the official console.'
$text = $text -replace '(?m)^.*webView\.loadUrl\("file:///android_asset/web/index\.html"\);', '        webView.loadUrl("file:///android_asset/web/index.html");'
$text = $text -replace '(?m)^.*json\.put\("modelsCount", 5\);.*json\.put\("requestsCount", 0\);', '            json.put("modelsCount", 5);`r`n            json.put("requestsCount", 0);'
[System.IO.File]::WriteAllText($source, $text, (New-Object System.Text.UTF8Encoding($false)))
Write-Output 'MainActivity text cleanup complete.'
