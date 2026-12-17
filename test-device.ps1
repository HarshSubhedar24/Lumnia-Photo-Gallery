param([switch]$IncludeUi, [string]$TestClass, [switch]$CleanupOnly, [string]$AdbPath)

$ErrorActionPreference = 'Stop'
$adb = $AdbPath
if (!$adb) {
    $adb = Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe'
    if (-not (Test-Path $adb)) { $adb = 'adb' }
}

function Test-PackageOnDevice($Package, $Users) {
    foreach ($userId in $Users) {
        $listed = & $adb shell pm list packages --user $userId $Package
        if ($LASTEXITCODE -ne 0) { throw "Could not check $Package in Android profile $userId." }
        if ($listed -contains "package:$Package") { return $true }
    }
    return $false
}

function Remove-QaPackages {
    $profiles = & $adb shell pm list users
    if ($LASTEXITCODE -ne 0) { throw 'Could not list Android profiles for QA cleanup.' }
    $users = @([regex]::Matches(($profiles -join "`n"), 'UserInfo\{(\d+):') | ForEach-Object { $_.Groups[1].Value })
    if (!$users.Count) { throw 'Android returned no profiles to verify.' }
    foreach ($package in @('com.lumina.gallery.qa.test', 'com.lumina.gallery.qa')) {
        if (Test-PackageOnDevice $package $users) {
            & $adb uninstall $package
            if ($LASTEXITCODE -ne 0) { throw "Could not uninstall $package." }
        }
        if (Test-PackageOnDevice $package $users) { throw "$package is still installed on the device." }
    }
    Write-Output "Lumina QA and its test runner are absent from Android profiles $($users -join ', ')."
}

if ($CleanupOnly) {
    Remove-QaPackages
    return
}

if (!$TestClass) {
    $TestClass = 'com.lumina.gallery.DeviceMediaTest'
    if ($IncludeUi) { $TestClass += ',com.lumina.gallery.LuminaUiTest' }
}

Remove-QaPackages
try {
    & $adb install -r "$PSScriptRoot/app/build/outputs/apk/qa/app-qa.apk"
    if ($LASTEXITCODE -ne 0) { throw 'Lumina QA installation failed.' }
    & $adb install -r "$PSScriptRoot/app/build/outputs/apk/androidTest/qa/app-qa-androidTest.apk"
    if ($LASTEXITCODE -ne 0) { throw 'Lumina QA test runner installation failed.' }

    $result = & $adb shell am instrument -w -e class $TestClass com.lumina.gallery.qa.test/androidx.test.runner.AndroidJUnitRunner
    $failed = $LASTEXITCODE -ne 0 -or (($result -join "`n") -notmatch 'OK \(\d+ tests?\)')
    $result | Write-Output
    if ($failed) { throw 'Lumina QA device tests failed.' }
} finally {
    Remove-QaPackages
}
