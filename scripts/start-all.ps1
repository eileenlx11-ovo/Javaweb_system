param([string]$TomcatHome='', [string]$JdkHome='', [string]$DatabasePath='')
$ErrorActionPreference='Stop'
& (Join-Path $PSScriptRoot 'start-webapp.ps1') -TomcatHome $TomcatHome -JdkHome $JdkHome -DatabasePath $DatabasePath
& (Join-Path $PSScriptRoot 'start-frontend.ps1')
