param(
    [string]$ProjectFile = (Join-Path $PSScriptRoot '..\javacard\applet\MemberCard.jcproj')
)
$ErrorActionPreference = 'Stop'

function Read-JcideXml([string]$Path) {
    $settings = New-Object Xml.XmlReaderSettings
    $settings.DtdProcessing = [Xml.DtdProcessing]::Prohibit
    $settings.XmlResolver = $null
    $reader = [Xml.XmlReader]::Create($Path, $settings)
    try {
        $document = New-Object Xml.XmlDocument
        $document.XmlResolver = $null
        $document.Load($reader)
        return ,$document
    } finally { $reader.Dispose() }
}

function Assert-JcideComponent([string]$Name) {
    if ([string]::IsNullOrWhiteSpace($Name) -or $Name -in @('.', '..') -or
        $Name.IndexOfAny([IO.Path]::GetInvalidFileNameChars()) -ge 0 -or
        $Name.TrimEnd([char[]]' .') -ne $Name -or
        $Name -match '^(?i:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\.|$)') {
        throw 'Invalid JCIDE project or solution name.'
    }
}

$projectItem = Get-Item -LiteralPath $ProjectFile
if ($projectItem.PSIsContainer -or $projectItem.Extension -ne '.jcproj') { throw 'Expected a .jcproj file.' }
$project = Read-JcideXml $projectItem.FullName
if ($project.DocumentElement.LocalName -ne 'JavaCardProject') { throw 'Invalid JCIDE project XML.' }
$projectName = $project.DocumentElement.GetAttribute('name')
Assert-JcideComponent $projectName
$solution = Read-JcideXml ([IO.Path]::ChangeExtension($projectItem.FullName, '.jcsln'))
if ($solution.DocumentElement.LocalName -ne 'JavaCardSolution') { throw 'Invalid JCIDE solution XML.' }
$solutionName = $solution.DocumentElement.GetAttribute('name')
Assert-JcideComponent $solutionName

$directory = [IO.Path]::GetFullPath((Join-Path $projectItem.DirectoryName ('.jcideslndata\' + $solutionName)))
$prefix = [IO.Path]::GetFullPath($projectItem.DirectoryName).TrimEnd('\') + '\'
if (-not $directory.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase)) { throw 'JCIDE configuration escaped the project.' }
$target = Join-Path $directory 'debug_config.xml'
if (Test-Path -LiteralPath $target) {
    $existing = Read-JcideXml $target
    if ($existing.DocumentElement.LocalName -ne 'JavaCardConfiguration') { throw 'Invalid JCIDE run configuration XML.' }
    if ($existing.SelectNodes('/JavaCardConfiguration/Config/ConfigItem/InstallConfig/PKG').Count -gt 0) {
        Write-Output 'JCIDE run configuration already contains a package; retained.'
        return
    }
}

$packages = @($project.SelectNodes('/JavaCardProject/USER/PKG'))
$appletCount = 0
foreach ($package in $packages) {
    if ($package.GetAttribute('name') -notmatch '^[A-Za-z_$][A-Za-z0-9_$]*(\.[A-Za-z_$][A-Za-z0-9_$]*)*$') { throw 'Invalid Java Card package name.' }
    foreach ($version in @('major', 'minor')) {
        $value = $package.GetAttribute($version)
        if ($value -notmatch '^\d{1,3}$' -or [int]$value -gt 255) { throw 'Invalid Java Card package version.' }
    }
    foreach ($node in @($package) + @($package.SelectNodes('APPLET'))) {
        if (($node.GetAttribute('aid') -replace '[\s:]', '') -notmatch '^(?:[A-Fa-f0-9]{2}){5,16}$') { throw 'Invalid package or applet AID.' }
    }
    $appletCount += $package.SelectNodes('APPLET').Count
}
if ($packages.Count -eq 0 -or $appletCount -eq 0) { throw 'No applet package configured in the project.' }

New-Item -ItemType Directory -Path $directory -Force | Out-Null
$temporary = Join-Path $directory ('debug_config.xml.' + [Guid]::NewGuid().ToString('N') + '.tmp')
$writerSettings = New-Object Xml.XmlWriterSettings
$writerSettings.Encoding = New-Object Text.UTF8Encoding($false)
$writerSettings.Indent = $true
try {
    $writer = [Xml.XmlWriter]::Create($temporary, $writerSettings)
    try {
        $writer.WriteStartDocument()
        $writer.WriteStartElement('JavaCardConfiguration'); $writer.WriteAttributeString('name', $solutionName)
        $writer.WriteStartElement('Config'); $writer.WriteAttributeString('activeconfig', $projectName)
        $writer.WriteStartElement('ConfigItem'); $writer.WriteAttributeString('name', $projectName)
        $writer.WriteStartElement('InstallConfig')
        foreach ($package in $packages) {
            $writer.WriteStartElement('PKG')
            $writer.WriteAttributeString('project_name', $projectName)
            $writer.WriteAttributeString('pkg_name', $package.GetAttribute('name'))
            foreach ($attribute in @('aid', 'major', 'minor')) { $writer.WriteAttributeString($attribute, $package.GetAttribute($attribute)) }
            foreach ($applet in $package.SelectNodes('APPLET')) {
                $writer.WriteStartElement('APPLET')
                foreach ($attribute in @('aid', 'authority', 'instanceaid', 'parameter', 'privileges', 'index', 'name')) {
                    $value = $applet.GetAttribute($attribute)
                    if ($attribute -eq 'index' -and -not $value) { $value = '0' }
                    $writer.WriteAttributeString($attribute, $value)
                }
                $writer.WriteEndElement()
            }
            $writer.WriteEndElement()
        }
        $writer.WriteEndElement()
        $writer.WriteStartElement('ScriptConfig')
        $writer.WriteAttributeString('before_build', ''); $writer.WriteAttributeString('after_build', '')
        $writer.WriteEndElement()
        $writer.WriteEndElement(); $writer.WriteEndElement(); $writer.WriteEndElement()
        $writer.WriteEndDocument()
    } finally { $writer.Dispose() }
    if (Test-Path -LiteralPath $target) { [IO.File]::Replace($temporary, $target, [NullString]::Value) }
    else { [IO.File]::Move($temporary, $target) }
    Write-Output 'JCIDE run configuration initialized from project metadata.'
} finally {
    if (Test-Path -LiteralPath $temporary) { Remove-Item -LiteralPath $temporary -Force }
}
