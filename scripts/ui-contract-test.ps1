$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$checks = @(
  [pscustomobject]@{ Path = 'app/src/main/res/values/themes.xml'; Token = 'Theme.Material3.DayNight.NoActionBar'; Label = 'Material 3 DayNight Theme'; MustExist = $true }
  [pscustomobject]@{ Path = 'app/src/main/res/values-night/colors.xml'; Token = 'glass_card_start'; Label = 'Dark Liquid Glass Palette'; MustExist = $true }
  [pscustomobject]@{ Path = 'app/src/main/res/layout/fragment_settings.xml'; Token = 'themeModeToggleGroup'; Label = 'System/Light/Dark Theme Switch'; MustExist = $true }
  [pscustomobject]@{ Path = 'app/src/main/res/values/themes.xml'; Token = 'shortEdges'; Label = 'Display Cutout shortEdges'; MustExist = $true }
  [pscustomobject]@{ Path = 'app/src/main/res/layout/activity_main.xml'; Token = 'BottomNavigationView'; Label = 'Native BottomNavigationView'; MustExist = $true }
  [pscustomobject]@{ Path = 'app/src/main/res/layout/activity_main.xml'; Token = 'WebView'; Label = 'No WebView in Main Layout'; MustExist = $false }
  [pscustomobject]@{ Path = 'app/src/main/java/com/magpie/proxy/ui/MainActivity.java'; Token = 'WebView'; Label = 'No WebView in MainActivity'; MustExist = $false }
  [pscustomobject]@{ Path = 'app/src/main/java/com/magpie/proxy/ui/MainActivity.java'; Token = 'displayCutout'; Label = 'Cutout Insets Handling'; MustExist = $true }
  [pscustomobject]@{ Path = 'app/src/main/res/layout/fragment_dashboard.xml'; Token = 'btnTogglePause'; Label = 'Native Pause/Resume Control'; MustExist = $true }
  [pscustomobject]@{ Path = 'app/src/main/res/layout/fragment_models.xml'; Token = 'rvProviders'; Label = 'Native Providers List'; MustExist = $true }
  [pscustomobject]@{ Path = 'app/src/main/res/layout/fragment_keys.xml'; Token = 'rvCallerKeys'; Label = 'Native Caller Keys List'; MustExist = $true }
  [pscustomobject]@{ Path = 'app/src/main/res/layout/fragment_monitor.xml'; Token = 'periodToggleGroup'; Label = 'Native Usage & Logs Monitor'; MustExist = $true }
  [pscustomobject]@{ Path = 'app/src/main/res/layout/fragment_settings.xml'; Token = 'btnImportConfig'; Label = 'Native Config Migration UI'; MustExist = $true }
  [pscustomobject]@{ Path = 'app/src/main/res/layout/fragment_plugins.xml'; Token = 'switchPluginMirror'; Label = 'Native Plugin Manager & Mirror'; MustExist = $true }
  [pscustomobject]@{ Path = 'app/src/main/java/com/magpie/proxy/service/ConfigCommand.java'; Token = 'MAGPIE_BUN'; Label = 'Android 17 Bundled Bun Env'; MustExist = $true }
)

$failed = @()
foreach ($check in $checks) {
    $path = Join-Path $root $check.Path
    $text = Get-Content -LiteralPath $path -Raw -Encoding UTF8
    $found = $text.Contains($check.Token)
    if ($found -eq $check.MustExist) {
        Write-Output ("PASS: " + $check.Label)
    } else {
        Write-Output ("FAIL: " + $check.Label)
        $failed += $check.Label
    }
}

if ($failed.Count -gt 0) {
    Write-Error ("UI contract failed: " + ($failed -join ', '))
}
Write-Output ("UI contract passed: " + $checks.Count + " checks")
