# Starts the Desktop Head Unit with your phone, pick a screen: .\start.ps1 small, wide or portrait
param([ValidateSet("small", "wide", "portrait")][string]$Screen = "small")

$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "E:\Android\Sdk" }
$adb = "$sdk\platform-tools\adb.exe"

Write-Host "Looking for your phone, plug it in and allow USB debugging if it asks"
while ($true) {
    # The emulator only has a placeholder for Android Auto, so it doesn't count
    $phone = & $adb devices | Select-String "^(?!emulator)(\S+)\s+device$" | Select-Object -First 1
    if ($phone) { break }
    Start-Sleep -Seconds 2
}
$serial = $phone.Matches[0].Groups[1].Value

& $adb -s $serial forward tcp:5277 tcp:5277 | Out-Null
Write-Host "Found it. On the phone, Android Auto's menu needs 'Start head unit server' turned on"
Write-Host "Type 'restrict all' here to act like you're driving, 'restrict none' to park, 'quit' to close"
& "$sdk\extras\google\auto\desktop-head-unit.exe" -c "$PSScriptRoot\$Screen.ini"
