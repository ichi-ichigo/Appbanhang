param(
    [Parameter(Mandatory=$true)][string]$DeviceSerial,
    [Parameter(Mandatory=$true)][string]$ConnectionFile,
    [switch]$TestConnection
)
$ErrorActionPreference='Stop'
if($DeviceSerial -notmatch '^[A-Za-z0-9_.:-]+$'){throw 'Invalid device serial.'}
$adb=Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$connection=Get-Content -LiteralPath $ConnectionFile -Raw -Encoding UTF8 | ConvertFrom-Json
$port=([uri]$connection.url).Port
if($connection.token -notmatch '^[A-Za-z0-9_-]{40,128}$' -or $port -lt 1024){throw 'Invalid bridge connection file.'}
& $adb -s $DeviceSerial reverse "tcp:$port" "tcp:$port"
if($LASTEXITCODE -ne 0){throw 'Could not set up USB forwarding.'}
& $adb -s $DeviceSerial shell run-as com.example.appbanhang mkdir -p no_backup
if($LASTEXITCODE -ne 0){throw 'Install the debug APK before pairing.'}
$filename=if($TestConnection){'javacard-test-connection.json'}else{'javacard-connection.json'}
$payload=@{url="http://127.0.0.1:$port";token=$connection.token;project=$connection.project}|ConvertTo-Json -Compress
$start=New-Object Diagnostics.ProcessStartInfo
$start.FileName=$adb
$start.Arguments="-s $DeviceSerial shell -T run-as com.example.appbanhang tee no_backup/$filename"
$start.UseShellExecute=$false;$start.CreateNoWindow=$true
$start.RedirectStandardInput=$true;$start.RedirectStandardOutput=$true;$start.RedirectStandardError=$true
$process=[Diagnostics.Process]::Start($start)
$stdout=$process.StandardOutput.ReadToEndAsync();$stderr=$process.StandardError.ReadToEndAsync()
$process.StandardInput.Write($payload);$process.StandardInput.Close();$process.WaitForExit()
$null=$stdout.GetAwaiter().GetResult();$null=$stderr.GetAwaiter().GetResult()
if($process.ExitCode -ne 0){throw 'Could not store pairing data in app private storage.'}
Write-Output "Simulator connection configured for $DeviceSerial (pairing token hidden)."
