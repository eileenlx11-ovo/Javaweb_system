param([string]$Maven='mvn')
$ErrorActionPreference='Stop'
Push-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
try {
    & $Maven clean package
    if ($LASTEXITCODE -ne 0) { throw 'Maven 打包失败。' }
} finally { Pop-Location }
