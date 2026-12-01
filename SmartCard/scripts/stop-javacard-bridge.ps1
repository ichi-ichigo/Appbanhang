param([string]$Project='appbanhang-b322a')
$ErrorActionPreference='Stop'
if($Project -notmatch '^[a-z][a-z0-9-]{3,62}$'){throw 'Invalid project.'}
$root=(Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$stateDir=Join-Path $root "javacard\state\$Project"
$pidFile=Join-Path $stateDir 'bridge.pid'
if(-not(Test-Path -LiteralPath $pidFile)){Write-Output 'No managed bridge process.';return}
$bridgeProcessId=[int](Get-Content -LiteralPath $pidFile -Raw)
$process=Get-CimInstance Win32_Process -Filter "ProcessId=$bridgeProcessId"
if(-not $process){Write-Output 'Bridge already stopped.';return}
$expectedServer=Join-Path $root 'javacard\bridge\server.cjs'
if($process.Name -ne 'node.exe' -or -not $process.CommandLine.Contains($expectedServer) -or -not $process.CommandLine.Contains("--project=$Project") -or -not $process.CommandLine.Contains($stateDir)){throw 'PID does not belong to this workspace bridge; refusing to stop it.'}
Stop-Process -Id $bridgeProcessId -ErrorAction Stop
foreach($attempt in 1..40){
    $workers=@(Get-CimInstance Win32_Process -Filter "ParentProcessId=$bridgeProcessId" | Where-Object {$_.Name -eq 'java.exe' -and $_.CommandLine -like '*com.smarteshop.bridge.RuntimeWorker*'})
    if(-not $workers.Count){break};Start-Sleep -Milliseconds 150
}
if($workers.Count){throw 'The previous card runtime is still shutting down.'}
Write-Output "Bridge stopped for $Project; card data retained."
