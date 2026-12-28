# Compatibility entry point for the original Windows build command.
$ErrorActionPreference = 'Stop'
$localJdk = Join-Path $HOME '.jdks\microsoft-17.0.21'
$previousJavaHome = $env:JAVA_HOME
Push-Location $PSScriptRoot
try {
    if (!$env:JAVA_HOME -and (Test-Path "$localJdk\bin\java.exe")) {
        $env:JAVA_HOME = $localJdk
    }
    & .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
    if ($LASTEXITCODE) { throw 'Gradle build failed' }
    New-Item -Path build -ItemType Directory -Force | Out-Null
    Copy-Item -LiteralPath app\build\outputs\apk\debug\app-debug.apk -Destination build\TitanLedger.apk
} finally {
    $env:JAVA_HOME = $previousJavaHome
    Pop-Location
}
