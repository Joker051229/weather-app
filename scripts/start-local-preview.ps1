param(
    [ValidateRange(1,65535)][int]$Port=8080,
    [string]$Serial,
    [string]$CheckoutRoot,
    [string]$DependencyMirror,
    [switch]$Offline
)
$ErrorActionPreference='Stop'
$repo=Split-Path $PSScriptRoot -Parent
if(-not $CheckoutRoot) { $CheckoutRoot=$repo }
$CheckoutRoot=(Resolve-Path -LiteralPath $CheckoutRoot).Path
if(-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to Android Studio JBR before running this script.' }
if(-not $env:ANDROID_HOME) { $env:ANDROID_HOME=Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$adb=Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
$target=@()
if($Serial) { $target=@('-s',$Serial) }
function Invoke-Adb {
    & $adb @target @args
    if($LASTEXITCODE -ne 0) { throw "adb failed (exit $LASTEXITCODE); verify the device and the selected serial." }
}
Invoke-Adb get-state

Push-Location -LiteralPath $CheckoutRoot
try {
    $buildOptions=@('--no-configuration-cache')
    if($Offline) { $buildOptions+='--offline' }
    $serverOptions=@()
    if($DependencyMirror) { $serverOptions+="-PdependencyMirror=$DependencyMirror" }
    & .\gradlew.bat :app:assembleDebug @buildOptions
    if($LASTEXITCODE -ne 0) { throw 'Debug APK build failed.' }
    & .\gradlew.bat -p server installDist @serverOptions @buildOptions
    if($LASTEXITCODE -ne 0) { throw 'Image server build failed.' }
    Invoke-Adb install -r (Join-Path $CheckoutRoot 'app/build/outputs/apk/debug/app-debug.apk')
} finally { Pop-Location }

$start=Join-Path $PSScriptRoot 'start-image-server.ps1'
& $start -Stop
& $start -Port $Port
$connection=Get-Content -LiteralPath (Join-Path $repo '.local/image-connection.json') -Raw | ConvertFrom-Json
$app='com.example.weather_app'
Invoke-Adb reverse "tcp:$Port" "tcp:$Port"
Invoke-Adb shell am force-stop $app
Invoke-Adb shell run-as $app mkdir -p cache
$handoff='cache/image-preview.json'
$pending='cache/image-preview.pending'
$ready='cache/image-preview-ready'
Invoke-Adb shell run-as $app rm -f $handoff $pending $ready
try {
    $config=$connection | ConvertTo-Json -Compress
    # Use stdin so neither the shell command line nor the console contains the token.
    $config | & $adb @target shell -T "run-as $app sh -c 'cat > $pending'"
    if($LASTEXITCODE -ne 0) { throw 'Could not transfer the local preview settings to the debug app.' }
    Invoke-Adb shell run-as $app mv $pending $handoff
    Invoke-Adb shell am start -W -n "$app/.MainActivity"

    $deadline=[DateTime]::UtcNow.AddSeconds(10)
    do {
        & $adb @target shell run-as $app test -f $ready
        if($LASTEXITCODE -eq 0) { break }
        Start-Sleep -Milliseconds 250
    } while([DateTime]::UtcNow -lt $deadline)
    if($LASTEXITCODE -ne 0) { throw 'The debug app did not confirm importing the local image connection.' }
} finally {
    Invoke-Adb shell run-as $app rm -f $handoff $pending $ready
}
"Preview ready on port $Port. Open the image tab and select a city."
