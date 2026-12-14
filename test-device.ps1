param([switch]$IncludeUi)
$ErrorActionPreference = 'Stop'
$adb = Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe'
if (-not (Test-Path $adb)) { $adb = 'adb' }
& $adb install -r "$PSScriptRoot/app/build/outputs/apk/qa/app-qa.apk"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
& $adb install -r "$PSScriptRoot/app/build/outputs/apk/androidTest/qa/app-qa-androidTest.apk"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$permissionState = (& $adb shell dumpsys package com.lumina.gallery.qa) -join "`n"
if ($IncludeUi -and $permissionState -match 'android.permission.READ_MEDIA_(IMAGES|VIDEO|VISUAL_USER_SELECTED): granted=true') {
    throw 'UI tests require a fresh test install without existing media grants. No permissions have been changed.'
}
$testClasses = 'com.lumina.gallery.DeviceMediaTest'
if ($IncludeUi) { $testClasses += ',com.lumina.gallery.LuminaUiTest' }
try {
    $result = & $adb shell am instrument -w -e class $testClasses com.lumina.gallery.qa.test/androidx.test.runner.AndroidJUnitRunner
    $result | Write-Output
    $failed = (($result -join "`n") -notmatch 'OK \(\d+ tests?\)')
} finally {
    if ($IncludeUi) {
        # This script is for a fresh test install. UI tests grant only this permission.
        & $adb shell pm revoke com.lumina.gallery.qa android.permission.READ_MEDIA_VISUAL_USER_SELECTED
    }
}
if ($failed) { exit 1 }
