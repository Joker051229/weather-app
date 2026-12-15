param([int]$Port=8080,[string]$DataDirectory,[switch]$ContractTest,[switch]$Stop)
$ErrorActionPreference='Stop'
$repo=Split-Path $PSScriptRoot -Parent
$local=Join-Path $repo '.local'
New-Item -ItemType Directory -Force $local | Out-Null
$stateFile=Join-Path $local 'image-server-state.json'
$library=Join-Path $repo 'server\build\install\weather-image-server\lib\*'
if(Test-Path $stateFile) {
    $state=Get-Content -LiteralPath $stateFile -Raw | ConvertFrom-Json
    $running=Get-CimInstance Win32_Process -Filter "ProcessId = $([int]$state.pid)" -ErrorAction SilentlyContinue
    if($running) {
        if($running.Name -ne 'java.exe' -or $running.CommandLine -notlike '*weather.server.ImageServerKt*' -or $running.CommandLine -notlike "*$repo*") {
            throw 'Recorded process does not match this checkout; refusing to stop it.'
        }
        if($Stop) { Stop-Process -Id ([int]$state.pid); 'Local image server stopped.';exit }
        throw 'Local image server already running. Use -Stop before restarting.'
    }
}
if($Stop) { 'No managed image server is running.';exit }
if(Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue) {throw "Port $Port is already occupied; nothing was stopped."}
if(-not(Test-Path (Join-Path $repo 'server\build\install\weather-image-server\lib'))) {throw 'Build first: .\gradlew.bat -p server installDist'}
if(-not $env:JAVA_HOME) {$env:JAVA_HOME='D:\Program Files\Android\Android Studio\jbr'}
if(-not $DataDirectory) {$DataDirectory=Join-Path $repo $(if($ContractTest){'.local\http-contract-data'}else{'server\data'})}
$secretFile=Join-Path $local 'image-signing-secret'
if(-not(Test-Path $secretFile)) {([guid]::NewGuid().ToString('N')+[guid]::NewGuid().ToString('N')) | Set-Content -LiteralPath $secretFile -NoNewline}
$env:IMAGE_TOKENS=if($ContractTest){'test-token'}else{[guid]::NewGuid().ToString('N')+[guid]::NewGuid().ToString('N')}
$env:IMAGE_SIGNING_SECRET=Get-Content -LiteralPath $secretFile -Raw
$env:IMAGE_DATA_DIR=[IO.Path]::GetFullPath($DataDirectory)
$env:IMAGE_BIND_HOST='127.0.0.1'
$env:IMAGE_PUBLIC_BASE_URL="http://127.0.0.1:$Port"
$env:IMAGE_TOKEN_EXPIRES_AT=[DateTimeOffset]::UtcNow.AddHours(24).ToUnixTimeMilliseconds().ToString()
$env:PORT=$Port.ToString()
$classpath='"'+$library+'"'
$process=Start-Process -FilePath (Join-Path $env:JAVA_HOME 'bin\java.exe') -ArgumentList '-Djava.awt.headless=true','--enable-native-access=ALL-UNNAMED','-cp',$classpath,'weather.server.ImageServerKt' -WorkingDirectory $repo -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $local 'image-server.stdout.log') -RedirectStandardError (Join-Path $local 'image-server.stderr.log')
@{pid=$process.Id;port=$Port;dataDirectory=$env:IMAGE_DATA_DIR} | ConvertTo-Json | Set-Content -LiteralPath $stateFile
@{baseUrl=$env:IMAGE_PUBLIC_BASE_URL;token=$env:IMAGE_TOKENS;expiresAt=$env:IMAGE_TOKEN_EXPIRES_AT;contractTest=[bool]$ContractTest} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $local 'image-connection.json')
$ready=$false
for($attempt=0;$attempt -lt 15;$attempt++) {
    $process.Refresh()
    if($process.HasExited){throw 'Server exited; inspect .local/image-server.stderr.log'}
    if(Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue | Where-Object OwningProcess -eq $process.Id){$ready=$true;break}
    Start-Sleep -Milliseconds 200
}
if(-not $ready){throw 'Server did not become ready; inspect .local/image-server.stderr.log'}
"Started local image server (PID $($process.Id)); connection settings: .local/image-connection.json"
'Loopback only. No public deployment was performed.'
