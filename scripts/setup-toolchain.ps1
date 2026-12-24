#requires -Version 5.1
# Installs a portable JDK 17, Android command-line tools/SDK and Gradle outside OneDrive.
param(
    [string]$Root = "$env:USERPROFILE\android-toolchain"
)
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

New-Item -ItemType Directory -Force -Path $Root | Out-Null
$dl = Join-Path $Root 'downloads'
New-Item -ItemType Directory -Force -Path $dl | Out-Null

function Get-File($url, $out) {
    if (-not (Test-Path $out)) {
        Write-Host "Baixando $url"
        Invoke-WebRequest -Uri $url -OutFile $out -UseBasicParsing
    }
}

# --- JDK 17 (Temurin) ---
$jdkDir = Join-Path $Root 'jdk17'
if (-not (Test-Path "$jdkDir\bin\java.exe")) {
    $zip = Join-Path $dl 'jdk17.zip'
    Get-File 'https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse?project=jdk' $zip
    $tmp = Join-Path $Root 'jdk-tmp'
    Expand-Archive $zip -DestinationPath $tmp -Force
    $inner = Get-ChildItem $tmp -Directory | Select-Object -First 1
    Move-Item $inner.FullName $jdkDir
    Remove-Item $tmp -Recurse -Force
}

# --- Android command-line tools ---
$sdk = Join-Path $Root 'sdk'
$cmdline = Join-Path $sdk 'cmdline-tools\latest'
if (-not (Test-Path "$cmdline\bin\sdkmanager.bat")) {
    $zip = Join-Path $dl 'cmdline-tools.zip'
    Get-File 'https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip' $zip
    $tmp = Join-Path $Root 'clt-tmp'
    Expand-Archive $zip -DestinationPath $tmp -Force
    New-Item -ItemType Directory -Force -Path (Split-Path $cmdline) | Out-Null
    Move-Item (Join-Path $tmp 'cmdline-tools') $cmdline
    Remove-Item $tmp -Recurse -Force
}

# --- Gradle (only used to generate the wrapper) ---
$gradleVer = '8.10.2'
$gradleDir = Join-Path $Root "gradle-$gradleVer"
if (-not (Test-Path "$gradleDir\bin\gradle.bat")) {
    $zip = Join-Path $dl "gradle-$gradleVer.zip"
    Get-File "https://services.gradle.org/distributions/gradle-$gradleVer-bin.zip" $zip
    Expand-Archive $zip -DestinationPath $Root -Force
}

$env:JAVA_HOME = $jdkDir
$env:ANDROID_HOME = $sdk
$env:Path = "$jdkDir\bin;$cmdline\bin;$sdk\platform-tools;$env:Path"

# --- SDK packages + licenses ---
$yes = ('y' + [Environment]::NewLine) * 30
$yes | & "$cmdline\bin\sdkmanager.bat" --sdk_root=$sdk --licenses | Out-Null
& "$cmdline\bin\sdkmanager.bat" --sdk_root=$sdk 'platform-tools' 'platforms;android-35' 'build-tools;35.0.0'

Write-Host "Toolchain pronto em $Root"
