$ErrorActionPreference = "Stop"

$workspace = (Get-Location).Path
$androidEnvDir = Join-Path $workspace ".android_env"

if (-not (Test-Path $androidEnvDir)) {
    New-Item -ItemType Directory -Path $androidEnvDir | Out-Null
}

$jdkDir = Join-Path $androidEnvDir "jdk-17"
$sdkDir = Join-Path $androidEnvDir "sdk"

# 1. Download and extract JDK 17
if (-not (Test-Path $jdkDir)) {
    Write-Host "Downloading JDK 17..."
    $jdkUrl = "https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.10%2B7/OpenJDK17U-jdk_x64_windows_hotspot_17.0.10_7.zip"
    $jdkZip = Join-Path $androidEnvDir "jdk.zip"
    Invoke-WebRequest -Uri $jdkUrl -OutFile $jdkZip
    Write-Host "Extracting JDK 17..."
    Expand-Archive -Path $jdkZip -DestinationPath $androidEnvDir -Force
    Rename-Item -Path (Join-Path $androidEnvDir "jdk-17.0.10+7") -NewName "jdk-17"
    Remove-Item $jdkZip
} else {
    Write-Host "JDK 17 already exists."
}

# 2. Download and extract Android Command Line Tools
if (-not (Test-Path $sdkDir)) {
    Write-Host "Downloading Android SDK Command Line Tools..."
    $sdkUrl = "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip"
    $sdkZip = Join-Path $androidEnvDir "sdk.zip"
    Invoke-WebRequest -Uri $sdkUrl -OutFile $sdkZip
    
    $cmdlineToolsDest = Join-Path $sdkDir "cmdline-tools"
    New-Item -ItemType Directory -Path $cmdlineToolsDest -Force | Out-Null
    Write-Host "Extracting SDK tools..."
    Expand-Archive -Path $sdkZip -DestinationPath $cmdlineToolsDest -Force
    Rename-Item -Path (Join-Path $cmdlineToolsDest "cmdline-tools") -NewName "latest"
    Remove-Item $sdkZip
} else {
    Write-Host "Android SDK already exists."
}

# 3. Accept SDK licenses and install required packages
$sdkmanager = Join-Path $sdkDir "cmdline-tools\latest\bin\sdkmanager.bat"
$env:JAVA_HOME = $jdkDir
$env:ANDROID_HOME = $sdkDir

Write-Host "Accepting Android SDK licenses..."
# 'yes' command equivalent for Windows to accept licenses
$yesStr = "y`n" * 100
$yesStr | & $sdkmanager --licenses

Write-Host "Installing Android platforms and build tools..."
& $sdkmanager "platforms;android-34" "build-tools;34.0.0" "platform-tools"

Write-Host "Environment setup complete!"
Write-Host "JAVA_HOME is set to: $env:JAVA_HOME"
Write-Host "ANDROID_HOME is set to: $env:ANDROID_HOME"
