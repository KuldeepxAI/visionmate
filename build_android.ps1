$ErrorActionPreference = "Stop"

$workspace = $PSScriptRoot
$androidEnvDir = Join-Path $workspace ".android_env"
$gradleDir = Join-Path $androidEnvDir "gradle-8.10.2"

$env:JAVA_HOME = Join-Path $androidEnvDir "jdk-17"
$env:ANDROID_HOME = Join-Path $androidEnvDir "sdk"
$env:PATH = "$($env:JAVA_HOME)\bin;$env:PATH"
$gradleBin = Join-Path $gradleDir "bin\gradle.bat"

Write-Host "Running unit tests and building Android Debug APK..."
Push-Location (Join-Path $workspace "android")
try {
    & $gradleBin "--no-daemon" "--console=plain" "testDebugUnitTest" "assembleDebug"
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle build failed with exit code $LASTEXITCODE"
    }
    Write-Host "Build Successful!"
    Write-Host "APK location: android\app\build\outputs\apk\debug\app-debug.apk"
} finally {
    Pop-Location
}
