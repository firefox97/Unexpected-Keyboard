# Builds the debug APK and/or installs it on the phone over adb.
#   -Mode build    gradlew assembleDebug
#   -Mode install  adb install of the last-built debug APK (keeps app data)
#   -Mode both     build, then install
#   -Mode devices  list the phones adb can see
param([ValidateSet("build", "install", "both", "devices")][string]$Mode = "both")

# Not "Stop": in Windows PowerShell 5.1 that turns any stderr from adb,
# python or gradle into a fatal error. Failures are checked by exit code.
$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$apk = Join-Path $root "build\outputs\apk\debug\Unexpected-Keyboard-debug.apk"

function Find-Java
{
  if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME "bin\java.exe"))) { return $env:JAVA_HOME }
  $jdk = Get-ChildItem "$env:ProgramFiles\Microsoft\jdk-17*" -Directory -ErrorAction SilentlyContinue |
    Sort-Object Name | Select-Object -Last 1
  if ($jdk) { return $jdk.FullName }
  $jbr = Get-ChildItem "$env:ProgramFiles\Android\Android Studio*\jbr" -Directory -ErrorAction SilentlyContinue |
    Sort-Object LastWriteTime | Select-Object -Last 1
  if ($jbr) { return $jbr.FullName }
  throw "No JDK found: install JDK 17 or set JAVA_HOME."
}

function Find-Adb
{
  $sdk = $env:ANDROID_HOME
  if (-not $sdk -and (Test-Path "local.properties"))
  {
    $line = Select-String -Path "local.properties" -Pattern '^sdk\.dir=(.*)$' | Select-Object -First 1
    if ($line) { $sdk = $line.Matches[0].Groups[1].Value -replace '\\:', ':' -replace '\\\\', '\' }
  }
  if (-not $sdk) { $sdk = "$env:LOCALAPPDATA\Android\Sdk" }
  $adb = Join-Path $sdk "platform-tools\adb.exe"
  if (Test-Path $adb) { return $adb }
  $cmd = Get-Command adb -ErrorAction SilentlyContinue
  if ($cmd) { return $cmd.Source }
  throw "adb not found (looked in $sdk\platform-tools)."
}

if ($Mode -in "build", "both")
{
  # JAVA_HOME in the user env can point at a removed JDK; the build scripts
  # print non-ASCII text that crashes Python under cp1252.
  $env:JAVA_HOME = Find-Java
  $env:PYTHONUTF8 = "1"
  Write-Host "JAVA_HOME=$env:JAVA_HOME"
  & .\gradlew.bat assembleDebug
  if ($LASTEXITCODE -ne 0) { throw "Build failed." }
  Write-Host "Built $apk"
}

if ($Mode -in "install", "both")
{
  if (-not (Test-Path $apk)) { throw "No APK at $apk. Build first." }
  $adb = Find-Adb
  $devices = & $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\tdevice$' }
  if (-not $devices) { throw "No phone connected (adb devices lists none). Plug it in or pair WiFi debugging." }
  & $adb install -r $apk
  if ($LASTEXITCODE -ne 0) { throw "Install failed." }
  Write-Host "Installed. Pick 'Unexpected Keyboard (Debug)' in the keyboard switcher if it isn't already."
}

if ($Mode -eq "devices")
{
  & (Find-Adb) devices -l
}
