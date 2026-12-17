param([string]$TomcatHome='', [string]$JdkHome='', [int]$Port=8080, [int]$ShutdownPort=8005,
      [string]$RuntimeDir='', [string]$Maven='mvn')
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'resolve-tools.ps1')
$projectDir=Split-Path -Parent $PSScriptRoot
if (-not $RuntimeDir) { $RuntimeDir=Join-Path $projectDir '.artifacts\tomcat-10' }
$RuntimeDir=[IO.Path]::GetFullPath($RuntimeDir)
$url="http://127.0.0.1:$Port/student-registration/"
$healthUri=$url+'api/health'
$expectedRelease=(Get-Content -Raw -Encoding UTF8 -LiteralPath (Join-Path $projectDir 'src\main\resources\release.txt')).Trim()
$runtimeTag=Get-InstanceTag $RuntimeDir
$instance=Get-InstanceTag "$RuntimeDir|$env:COURSE_DB_URL|$env:COURSE_DB_USER|$env:COURSE_APP_MODE|$env:COURSE_ALLOWED_ORIGINS"
function Test-ExpectedApi {
    try {
        $reply=Invoke-RestMethod -Uri $healthUri -TimeoutSec 3
        return ($reply.status -eq 'ok' -and $reply.storage -eq 'database' -and $reply.release -ceq $expectedRelease -and $reply.instance -ceq $instance)
    } catch { return $false }
}
if (Test-ExpectedApi) { Write-Output "平台已运行 $expectedRelease $url"; return }
if ([Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners() |
        Where-Object { $_.Port -in $Port,$ShutdownPort }) {
    throw "PORT_IN_USE 请核对 HTTP 端口 $Port 和关闭端口 $ShutdownPort。"
}
if (-not $env:COURSE_DB_URL -or -not $env:COURSE_DB_USER -or $null -eq $env:COURSE_DB_PASSWORD) {
    throw '请先按 db/README.md 设置 MySQL 连接环境变量。'
}
$JdkHome=Resolve-JdkHome $JdkHome
$TomcatHome=Resolve-TomcatHome $TomcatHome
$env:JAVA_HOME=$JdkHome
& (Join-Path $PSScriptRoot 'build-webapp.ps1') -Maven $Maven
$webapps=Join-Path $RuntimeDir 'webapps'
New-Item -ItemType Directory -Force -Path $webapps | Out-Null
$unpacked=Join-Path $webapps 'student-registration'
if (Test-Path -LiteralPath $unpacked) { Remove-Item -LiteralPath $unpacked -Recurse -Force }
Copy-Item -LiteralPath (Join-Path $projectDir 'target\student-registration.war') -Destination $webapps -Force
if (-not (Test-Path -LiteralPath (Join-Path $RuntimeDir 'conf'))) {
    Copy-Item -LiteralPath (Join-Path $TomcatHome 'conf') -Destination $RuntimeDir -Recurse
}
$serverXml=Get-Content -LiteralPath (Join-Path $projectDir 'config\server.xml') -Raw -Encoding UTF8
$serverXml=$serverXml.Replace('port="8080"',"port=`"$Port`"").Replace('port="8005"',"port=`"$ShutdownPort`"")
[IO.File]::WriteAllText((Join-Path $RuntimeDir 'conf\server.xml'),$serverXml,[Text.UTF8Encoding]::new($false))
foreach ($folder in 'logs','temp','work') { New-Item -ItemType Directory -Force -Path (Join-Path $RuntimeDir $folder) | Out-Null }
$javaArgs=@("-Dcatalina.home=$TomcatHome","-Dcatalina.base=$RuntimeDir",'-Dfile.encoding=UTF-8',
    '-Djava.util.logging.manager=org.apache.juli.ClassLoaderLogManager',"-Djava.util.logging.config.file=$RuntimeDir\conf\logging.properties",
    '--add-opens=java.base/java.lang=ALL-UNNAMED','--add-opens=java.base/java.io=ALL-UNNAMED','--add-opens=java.rmi/sun.rmi.transport=ALL-UNNAMED',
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
