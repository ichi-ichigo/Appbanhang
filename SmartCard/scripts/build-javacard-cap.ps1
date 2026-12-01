param([string]$KitRoot = 'C:\JavaCardKit')
$ErrorActionPreference = 'Stop'
$project = Join-Path $PSScriptRoot '..\javacard\applet'
$project = (Resolve-Path -LiteralPath $project).Path
$compiler = Join-Path $KitRoot 'SDK\Tools\JCIDE\builder\JDK\bin\javac.exe'
$java = Join-Path $KitRoot 'SDK\Tools\JCIDE\builder\JDK\bin\java.exe'
$apiRoot = Join-Path $KitRoot 'SDK\Tools\ChipPack\JAVACOS\lib\java_card_kit\3_0_5'
$converter = Join-Path $KitRoot 'SDK\Tools\JCIDE\builder\converter\jc305\*'
$classes = Join-Path $project 'build\classes'
$output = Join-Path $project 'bin'
New-Item -ItemType Directory -Force -Path $classes,$output | Out-Null
$sources = @(Get-ChildItem (Join-Path $project 'src') -Filter '*.java' -Recurse | ForEach-Object FullName)
& $compiler -encoding UTF-8 -source 1.7 -target 1.7 -g -classpath (Join-Path $apiRoot 'lib\api_classic.jar') -d $classes @sources
if ($LASTEXITCODE -ne 0) { throw 'Java Card compilation failed.' }
& $java -classpath $converter com.sun.javacard.converter.Main -i -debug -classdir $classes -exportpath (Join-Path $apiRoot 'export_files\api_classic_files') -applet '0xA0:0x00:0x00:0x00:0x62:0x03:0x01:0x0C:0x06:0x01' com.smarteshop.card.MemberCardApplet -d $output -out CAP EXP JCA com.smarteshop.card '0xA0:0x00:0x00:0x00:0x62:0x03:0x01:0x0C:0x06' 1.0
if ($LASTEXITCODE -ne 0) { throw 'Java Card CAP conversion/verification failed.' }
Get-ChildItem $output -Filter '*.cap' -Recurse | Select-Object FullName,Length
