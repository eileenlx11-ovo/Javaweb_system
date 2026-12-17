param([string]$TomcatHome='', [string]$JdkHome='', [string]$RuntimeDir='')
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'resolve-tools.ps1')
$TomcatHome=Resolve-TomcatHome $TomcatHome
$JdkHome=Resolve-JdkHome $JdkHome
$projectDir=Split-Path -Parent $PSScriptRoot
if (-not $RuntimeDir) { $RuntimeDir=Join-Path $projectDir '.tomcat-rest' }
$RuntimeDir=[IO.Path]::GetFullPath($RuntimeDir)
$allowedDefault=[IO.Path]::GetFullPath((Join-Path $projectDir '.tomcat-rest'))
$allowedTests=[IO.Path]::GetFullPath((Join-Path $projectDir '.artifacts')) + [IO.Path]::DirectorySeparatorChar
if ($RuntimeDir -ne $allowedDefault -and -not $RuntimeDir.StartsWith($allowedTests,[StringComparison]::OrdinalIgnoreCase)) { throw '运行目录必须在项目 .tomcat-rest 或 .artifacts 内。' }
$webappDir=Join-Path $RuntimeDir 'webapps\student-registration'
# 这里只清理经绝对路径校验的部署产物；数据库位于独立 data 目录。
if (Test-Path -LiteralPath $webappDir) { Remove-Item -LiteralPath $webappDir -Recurse -Force }
$classesDir=Join-Path $webappDir 'WEB-INF\classes'
New-Item -ItemType Directory -Force -Path $classesDir | Out-Null
Copy-Item -Path (Join-Path $projectDir 'backend\src\main\webapp\*') -Destination $webappDir -Recurse -Force
$sources=@(Get-ChildItem -LiteralPath (Join-Path $projectDir 'backend\src\main\java') -Filter '*.java' -Recurse | Select-Object -ExpandProperty FullName)
$classpath=(Join-Path $TomcatHome 'lib\servlet-api.jar') + ';' + ((Get-ChildItem -LiteralPath (Join-Path $webappDir 'WEB-INF\lib') -Filter '*.jar').FullName -join ';')
$compilerArgs=@('--release','17','-encoding','UTF-8','-classpath',$classpath,'-d',$classesDir) + $sources
$argfile=New-JavaArgumentFile $projectDir ('build-' + (Get-InstanceTag $RuntimeDir)) $compilerArgs
Push-Location -LiteralPath $projectDir
try {
    & (Join-Path $JdkHome 'bin\javac.exe') '-J-Dfile.encoding=UTF-8' '-J-Dstderr.encoding=UTF-8' '-J-Dstdout.encoding=UTF-8' $argfile
    if ($LASTEXITCODE -ne 0) { throw '后端编译失败。' }
} finally { Pop-Location }
Copy-Item -Path (Join-Path $projectDir 'backend\src\main\resources\*') -Destination $classesDir -Recurse -Force
Copy-Item -LiteralPath (Join-Path $projectDir 'frontend\release.txt') -Destination (Join-Path $classesDir 'release.txt') -Force
Write-Output "BUILD OK: $webappDir"
