param([string]$TomcatHome='', [string]$JdkHome='', [string]$RuntimeDir='', [int]$Port=8080)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'resolve-tools.ps1')
$JdkHome=Resolve-JdkHome $JdkHome
$TomcatHome=Resolve-TomcatHome $TomcatHome
$projectDir=Split-Path -Parent $PSScriptRoot
if (-not $RuntimeDir) { $RuntimeDir=Join-Path $projectDir '.artifacts\tomcat-10' }
$RuntimeDir=[IO.Path]::GetFullPath($RuntimeDir)
$stopArgs=@("-Dcatalina.home=$TomcatHome","-Dcatalina.base=$RuntimeDir",'-classpath',"$TomcatHome\bin\bootstrap.jar;$TomcatHome\bin\tomcat-juli.jar",'org.apache.catalina.startup.Bootstrap','stop')
$argfile=New-JavaArgumentFile $projectDir ('stop-' + (Get-InstanceTag $RuntimeDir)) $stopArgs
Push-Location -LiteralPath $projectDir
try {
    & (Join-Path $JdkHome 'bin\java.exe') $argfile
    if ($LASTEXITCODE -ne 0) { throw '后端停止失败，请检查运行目录。' }
} finally { Pop-Location }
for ($attempt=0; $attempt -lt 30; $attempt++) {
    if (-not (Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue)) { Write-Output 'API STOPPED; database retained'; return }
    Start-Sleep -Milliseconds 200
}
throw '停止请求已发送，但端口仍在监听。'
