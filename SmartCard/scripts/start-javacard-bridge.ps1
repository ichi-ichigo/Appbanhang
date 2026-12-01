param(
    [string]$Project = 'appbanhang-b322a',
    [int]$Port = 17891,
    [string]$DeviceSerial = '',
    [string]$JdkHome = '',
    [switch]$SkipBuild,
    [switch]$AutoConnect
)
$ErrorActionPreference='Stop'
if($Project -notmatch '^[a-z][a-z0-9-]{3,62}$' -or $Port -lt 1024 -or $Port -gt 65535){throw 'Invalid project or port.'}
$root=(Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$appRoot=(Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
$gradleWrapper=Join-Path $appRoot 'gradlew.bat'
$stateRoot=Join-Path $root 'javacard\state'
$stateDir=[IO.Path]::GetFullPath((Join-Path $stateRoot $Project))
if(-not $stateDir.StartsWith(([IO.Path]::GetFullPath($stateRoot)+'\'),[StringComparison]::OrdinalIgnoreCase)){throw 'Invalid state directory.'}
$connectionFile=Join-Path $stateDir 'connection.json'
$oldJava=$env:JAVA_HOME;$oldDebug=$env:DEBUG;$oldAuth=$env:FIREBASE_AUTH_EMULATOR_HOST;$oldStore=$env:FIRESTORE_EMULATOR_HOST
Push-Location -LiteralPath $root
try {
    $candidates=@($JdkHome,$env:JAVA_HOME,'C:\Program Files\Android\Android Studio\jbr')
    $jdkCache=Join-Path $env:USERPROFILE '.gradle\jdks'
    if(Test-Path -LiteralPath $jdkCache){$candidates+=@(Get-ChildItem -LiteralPath $jdkCache -Directory | Where-Object {$_.Name -match '-(21|17)-'} | ForEach-Object FullName)}
    $selected=$null
    foreach($candidate in $candidates){
        if(-not $candidate){continue};$java=Join-Path $candidate 'bin\java.exe'
        if(-not(Test-Path -LiteralPath $java)){continue}
        $version=(& $java --version 2>$null | Out-String)
        if($LASTEXITCODE -eq 0 -and $version -match '(?:openjdk|java) (\d+)' -and [int]$Matches[1] -ge 17){$selected=$candidate;break}
    }
    if(-not $selected){throw 'JDK 17+ is required. Pass -JdkHome with its installation directory.'}
    $env:JAVA_HOME=$selected;$env:DEBUG=''
    $managedPidFile=Join-Path $stateDir 'bridge.pid'
    if(Test-Path -LiteralPath $managedPidFile){
        $managedProcessId=0
        if([int]::TryParse((Get-Content -LiteralPath $managedPidFile -Raw).Trim(),[ref]$managedProcessId)){
            $managed=Get-CimInstance Win32_Process -Filter "ProcessId=$managedProcessId"
            $expectedServer=Join-Path $root 'javacard\bridge\server.cjs'
            if($managed-and$managed.Name-eq'node.exe'-and$managed.CommandLine.Contains($expectedServer)-and$managed.CommandLine.Contains("--project=$Project")-and$managed.CommandLine.Contains($stateDir)-and$managed.CommandLine.Contains('--engine=jcardsim')){
                Write-Output 'Dang dung bridge cu de chuyen sang JCIDE; giu nguyen kho the ma hoa.'
                & (Join-Path $PSScriptRoot 'stop-javacard-bridge.ps1') -Project $Project
            }
        }
    }
    if($Project.StartsWith('demo-')){$env:FIREBASE_AUTH_EMULATOR_HOST='127.0.0.1:9095';$env:FIRESTORE_EMULATOR_HOST='127.0.0.1:8085'}
    else{Remove-Item Env:FIREBASE_AUTH_EMULATOR_HOST,Env:FIRESTORE_EMULATOR_HOST -ErrorAction SilentlyContinue}
    & (Join-Path $PSScriptRoot 'install-native-tools.ps1')
    if(-not $SkipBuild){
        & $gradleWrapper '-p' $appRoot ':javacard:classes' ':javacard:runtimeJars' '--console=plain';if($LASTEXITCODE -ne 0){throw 'Bridge build failed.'}
        & (Join-Path $PSScriptRoot 'build-javacard-cap.ps1')
    }
    & (Join-Path $PSScriptRoot 'start-jcide-simulator.ps1') -JdkHome $selected
    $node=(Get-Command node -ErrorAction Stop).Source
    $nodeMajor=& $node -p 'parseInt(process.versions.node)'
    if([int]$nodeMajor -lt 24){throw 'Node.js 24+ is required.'}
    function Get-BridgeHealth {
        if(-not(Test-Path -LiteralPath $connectionFile)){return $false}
        try{$config=Get-Content -LiteralPath $connectionFile -Raw | ConvertFrom-Json
            if($config.project -ne $Project -or ([uri]$config.url).Port -ne $Port){return $false}
            $health=Invoke-RestMethod -Uri ($config.url+'/health') -Headers @{'x-smartcard-bridge'=$config.token} -TimeoutSec 3
            return $health.ok -and $health.runtime.engine -eq 'JCIDE_PCSC' -and $health.runtime.cardPresent
        }catch{return $false}
    }
    if(-not(Get-BridgeHealth)){
        $server=Join-Path $root 'javacard\bridge\server.cjs'
        # Journal creates and restricts this directory before writing keys or pairing data.
        & $node -e "require('./javacard/bridge/private-directory.cjs').privateDirectory(process.argv[1])" $stateDir
        if($LASTEXITCODE -ne 0){throw 'Could not create private runtime storage.'}
        $arguments=@(('"'+$server+'"'),"--project=$Project",'--engine=jcide',"--port=$Port",('"--state='+$stateDir+'"'))
        $process=Start-Process -FilePath $node -ArgumentList $arguments -WorkingDirectory $root -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $stateDir 'bridge.out.log') -RedirectStandardError (Join-Path $stateDir 'bridge.err.log')
        [IO.File]::WriteAllText((Join-Path $stateDir 'bridge.pid'),[string]$process.Id)
        $ready=$false
        foreach($attempt in 1..600){if(Get-BridgeHealth){$ready=$true;break};$process.Refresh();if($process.HasExited){break};Start-Sleep -Milliseconds 500}
        if(-not $ready){throw "Bridge did not start. See $stateDir\bridge.err.log"}
    }
    Write-Output "JCIDE native bridge ready on http://127.0.0.1:$Port ($Project)."
    if($AutoConnect -and -not $DeviceSerial){
        $adb=Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
        if(-not(Test-Path -LiteralPath $adb)){throw 'Simulator da chay, nhung khong tim thay Android SDK Platform Tools de ket noi dien thoai.'}
        $listing=& $adb devices -l
        if($LASTEXITCODE -ne 0){throw 'Simulator da chay, nhung khong doc duoc danh sach dien thoai.'}
        $phones=@(foreach($line in $listing){
            if($line -match '^(\S+)\s+(device|offline|unauthorized)\b' -and $Matches[1] -notmatch '^emulator-\d+$'){
                [pscustomobject]@{Serial=$Matches[1];State=$Matches[2]}
            }
        })
        $readyPhones=@($phones | Where-Object {$_.State -eq 'device'})
        if($readyPhones.Count -eq 1){$DeviceSerial=$readyPhones[0].Serial}
        elseif($readyPhones.Count -gt 1){Write-Output 'Simulator da chay. Co nhieu dien thoai: chi ket noi mot may, roi bam RUN_SIMULATOR.bat lai de ghep noi.'}
        elseif(@($phones | Where-Object {$_.State -eq 'unauthorized'}).Count){Write-Output 'Simulator da chay. Mo khoa dien thoai, chon Cho phep go loi USB, roi bam RUN_SIMULATOR.bat lai.'}
        else{Write-Output 'Simulator da chay. Chua thay dien thoai san sang: cam USB, bat go loi USB, roi bam RUN_SIMULATOR.bat lai.'}
    }
    if($DeviceSerial){& (Join-Path $PSScriptRoot 'set-javacard-connection.ps1') -DeviceSerial $DeviceSerial -ConnectionFile $connectionFile}
} finally {
    $env:JAVA_HOME=$oldJava;$env:DEBUG=$oldDebug;$env:FIREBASE_AUTH_EMULATOR_HOST=$oldAuth;$env:FIRESTORE_EMULATOR_HOST=$oldStore
    Pop-Location
}
