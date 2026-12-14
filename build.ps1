param([string[]]$Tasks = @('assembleDebug', 'testQaUnitTest', 'lintDebug'))
$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin/javac.exe'))) {
    $studioJdk = 'C:/Program Files/Android/Android Studio/jbr'
    if (Test-Path (Join-Path $studioJdk 'bin/javac.exe')) { $env:JAVA_HOME = $studioJdk }
}
# Malformed quoted PATH entries can break Gradle's Windows test-worker command line.
$env:Path = (($env:Path -split ';' | Where-Object { $_ -and $_ -notmatch 'jdk_version' } | ForEach-Object { $_.Trim('"') } | Where-Object { $_ }) -join ';')
$ErrorActionPreference = 'Continue'
& "$PSScriptRoot/gradlew.bat" @Tasks --no-daemon --console=plain
exit $LASTEXITCODE
