param([string]$TestClass = 'com.example.weather_app.SQLiteLocalStoreTest', [string]$Label = 'android-test', [string]$CheckoutRoot)
$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath $(if($CheckoutRoot){$CheckoutRoot}else{Split-Path $PSScriptRoot -Parent})
try {
    if (-not $env:JAVA_HOME) { $env:JAVA_HOME = 'D:\Program Files\Android\Android Studio\jbr' }
    if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    & .\gradlew.bat '-Pandroid.overridePathCheck=true' :app:assembleDebug :app:assembleDebugAndroidTest --offline --no-configuration-cache
    if ($LASTEXITCODE) { exit $LASTEXITCODE }
    $adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
    & $adb install -r app/build/outputs/apk/debug/app-debug.apk
    if ($LASTEXITCODE) { exit $LASTEXITCODE }
    & $adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
    if ($LASTEXITCODE) { exit $LASTEXITCODE }
    $result = & $adb shell am instrument -w -r -e class $TestClass com.example.weather_app.test/androidx.test.runner.AndroidJUnitRunner
    $result | Tee-Object -FilePath "docs/development-trace/$Label.log"
    if (($result -join "`n") -notmatch 'OK \(\d+ tests?\)') { exit 1 }
} finally {
    Pop-Location
}
