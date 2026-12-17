param([string]$TomcatHome='', [string]$JdkHome='', [int]$Port=18280, [int]$ShutdownPort=18205,
      [string]$RuntimeDir='', [string]$DatabasePath='', [string]$AllowedOrigins='http://localhost:18281,http://127.0.0.1:18281')
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'resolve-tools.ps1')
$projectDir=Split-Path -Parent $PSScriptRoot
if (-not $RuntimeDir) { $RuntimeDir=Join-Path $projectDir '.tomcat-rest' }
$RuntimeDir=[IO.Path]::GetFullPath($RuntimeDir)
if (-not $DatabasePath) { $DatabasePath=Join-Path $projectDir 'data\student-registration' }
$DatabasePath=[IO.Path]::GetFullPath($DatabasePath)
$url="http://localhost:$Port/student-registration/api/health"
$healthUri="http://127.0.0.1:$Port/student-registration/api/health"
$expectedRelease=(Get-Content -Raw -LiteralPath (Join-Path $projectDir 'frontend\release.txt')).Trim()
$runtimeTag=Get-InstanceTag $RuntimeDir
$instance=Get-InstanceTag "$RuntimeDir|$DatabasePath|$AllowedOrigins"
function Test-ExpectedApi {
    try {
        $reply=Invoke-RestMethod -Uri $healthUri -TimeoutSec 3
        return ($reply.status -eq 'ok' -and $reply.storage -eq 'database' -and $reply.release -ceq $expectedRelease -and $reply.instance -ceq $instance)
    } catch { return $false }
}
if (Test-ExpectedApi) { Write-Output "API 已运行 $expectedRelease $url"; return }
$listeners=Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
if ($listeners) { throw "PORT_IN_USE $Port。当前服务与本项目版本或数据库配置不符，请选择空闲端口或核对已运行的版本。" }
$TomcatHome=Resolve-TomcatHome $TomcatHome
$JdkHome=Resolve-JdkHome $JdkHome
& (Join-Path $PSScriptRoot 'build-webapp.ps1') -TomcatHome $TomcatHome -JdkHome $JdkHome -RuntimeDir $RuntimeDir
if (-not (Test-Path -LiteralPath (Join-Path $RuntimeDir 'conf'))) {
    Copy-Item -LiteralPath (Join-Path $TomcatHome 'conf') -Destination $RuntimeDir -Recurse
}
$serverXml=Get-Content -LiteralPath (Join-Path $projectDir 'config\server.xml') -Raw -Encoding UTF8
$serverXml=$serverXml.Replace('port="18080"',"port=`"$Port`"").Replace('port="18005"',"port=`"$ShutdownPort`"")
[IO.File]::WriteAllText((Join-Path $RuntimeDir 'conf\server.xml'),$serverXml,[Text.UTF8Encoding]::new($false))
foreach ($folder in 'logs','temp','work') { New-Item -ItemType Directory -Force -Path (Join-Path $RuntimeDir $folder) | Out-Null }
[IO.File]::WriteAllText((Join-Path $RuntimeDir 'conf\student-database.txt'), $DatabasePath, [Text.UTF8Encoding]::new($false))
# 默认启动时直接在项目 logs 目录看日志。测试实例使用自己的 Tomcat 日志目录。
$operationDir=if ($RuntimeDir -eq (Join-Path $projectDir '.tomcat-rest')) { Join-Path $projectDir 'logs' } else { Join-Path $RuntimeDir 'logs' }
$javaArgs=@("-Dcatalina.home=$TomcatHome","-Dcatalina.base=$RuntimeDir","-Dstudent.logDir=$operationDir","-Dstudent.origins=$AllowedOrigins",'-Dfile.encoding=UTF-8',
    '-Djava.util.logging.manager=org.apache.juli.ClassLoaderLogManager',"-Djava.util.logging.config.file=$RuntimeDir\conf\logging.properties",
    '--add-opens=java.base/java.lang=ALL-UNNAMED','--add-opens=java.base/java.io=ALL-UNNAMED','--enable-native-access=ALL-UNNAMED',
    '-classpath',"$TomcatHome\bin\bootstrap.jar;$TomcatHome\bin\tomcat-juli.jar",'org.apache.catalina.startup.Bootstrap','start')
$argfile=New-JavaArgumentFile $projectDir ("start-" + $runtimeTag) (@("-Dstudent.instance=$instance") + $javaArgs)
$server=Start-Process -FilePath (Join-Path $JdkHome 'bin\java.exe') -ArgumentList $argfile -WorkingDirectory $projectDir -WindowStyle Hidden -PassThru `
    -RedirectStandardOutput (Join-Path $RuntimeDir 'logs\startup.stdout.log') -RedirectStandardError (Join-Path $RuntimeDir 'logs\startup.stderr.log')
for ($attempt=0; $attempt -lt 160; $attempt++) {
    if (Test-ExpectedApi) { Write-Output "API READY $expectedRelease PID=$($server.Id) $url"; return }
    if ($server.HasExited) { break }
    Start-Sleep -Milliseconds 300
}
throw "后端启动失败，请查看 $RuntimeDir\logs\startup.stderr.log"
