$ErrorActionPreference = "Stop"
$toolsDir = "C:\Users\31725\AndroidTools"
New-Item -ItemType Directory -Force -Path $toolsDir | Out-Null

$javaHome = "C:\Program Files\Typhoon HIL Control Center 2023.1 sp1\jre_portable"
if (-not (Test-Path "$javaHome\bin\javac.exe")) {
    throw "Existing JDK not found at $javaHome"
}

$reg = Get-ItemProperty "HKCU:\Software\Microsoft\Windows\CurrentVersion\Internet Settings"
$useProxy = ($reg.ProxyEnable -eq 1 -and $reg.ProxyServer)
$proxyHost = ""
$proxyPort = ""
$curlProxy = @()
$sdkProxy = @()
$gradleProxy = @()

if ($useProxy) {
    $parts = $reg.ProxyServer.Split(":")
    $proxyHost = $parts[0]
    $proxyPort = if ($parts.Length -gt 1) { $parts[1] } else { "7897" }
    $curlProxy = @("-x", "http://${proxyHost}:${proxyPort}")
    $sdkProxy = @("--proxy=http", "--proxy_host=$proxyHost", "--proxy_port=$proxyPort")
    $gradleProxy = @(
        "-Dhttp.proxyHost=$proxyHost",
        "-Dhttp.proxyPort=$proxyPort",
        "-Dhttps.proxyHost=$proxyHost",
        "-Dhttps.proxyPort=$proxyPort"
    )
    Write-Output "Using proxy http://${proxyHost}:${proxyPort}"
}

function Download-Resumable($url, $outFile) {
    Write-Output "Downloading $url -> $outFile"
    & curl.exe @curlProxy -C - -fL --retry 8 --retry-delay 5 --connect-timeout 20 $url -o $outFile
    if ($LASTEXITCODE -ne 0) {
        throw "Download failed for $url (exit $LASTEXITCODE)"
    }
}

$cmdlineZip = "$toolsDir\cmdline-tools.zip"
$gradleZip = "$toolsDir\gradle-8.9.zip"

$sdkRoot = "$toolsDir\sdk"
$cmdlineLatest = "$sdkRoot\cmdline-tools\latest"
if (-not (Test-Path "$cmdlineLatest\bin\sdkmanager.bat")) {
    Download-Resumable "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip" $cmdlineZip
    Write-Output "Extracting Android cmdline-tools..."
    New-Item -ItemType Directory -Force -Path "$sdkRoot\cmdline-tools" | Out-Null
    if (Test-Path "$sdkRoot\cmdline-tools\cmdline-tools") {
        Remove-Item -Recurse -Force "$sdkRoot\cmdline-tools\cmdline-tools"
    }
    Expand-Archive -Path $cmdlineZip -DestinationPath "$sdkRoot\cmdline-tools" -Force
    Rename-Item "$sdkRoot\cmdline-tools\cmdline-tools" "latest"
}

$gradleRoot = "$toolsDir\gradle"
$gradleBin = "$gradleRoot\gradle-8.9\bin\gradle.bat"
if (-not (Test-Path $gradleBin)) {
    Download-Resumable "https://services.gradle.org/distributions/gradle-8.9-bin.zip" $gradleZip
    Write-Output "Extracting Gradle 8.9..."
    Expand-Archive -Path $gradleZip -DestinationPath $gradleRoot -Force
}

$env:JAVA_HOME = $javaHome
$env:ANDROID_HOME = $sdkRoot
$env:ANDROID_SDK_ROOT = $sdkRoot
$env:PATH = "$javaHome\bin;$cmdlineLatest\bin;$gradleRoot\gradle-8.9\bin;$env:PATH"

Write-Output "Installing Android SDK 35 & build-tools..."
$yesInput = ("y`n" * 20)
$yesInput | & "$cmdlineLatest\bin\sdkmanager.bat" @sdkProxy --sdk_root=$sdkRoot "platform-tools" "platforms;android-35" "build-tools;35.0.0"
if ($LASTEXITCODE -ne 0) {
    throw "sdkmanager failed (exit $LASTEXITCODE)"
}

Write-Output "Building DokaAI Camera Debug APK..."
Set-Location $PSScriptRoot
& $gradleBin @gradleProxy --no-daemon assembleDebug
if ($LASTEXITCODE -ne 0) {
    throw "Gradle assembleDebug failed (exit $LASTEXITCODE)"
}

$apkPath = Join-Path $PSScriptRoot "app\build\outputs\apk\debug\app-debug.apk"
if (Test-Path $apkPath) {
    $sizeMB = [math]::Round((Get-Item $apkPath).Length / 1MB, 2)
    Write-Output "SUCCESS! APK built at: $apkPath ($sizeMB MB)"
} else {
    throw "APK not found after build."
}
