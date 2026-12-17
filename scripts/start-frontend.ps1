param([int]$Port=18281, [string]$FrontendDir='')
$ErrorActionPreference='Stop'
$projectDir=Split-Path -Parent $PSScriptRoot
if (-not $FrontendDir) { $FrontendDir=Join-Path $projectDir 'frontend' }
$FrontendDir=[IO.Path]::GetFullPath($FrontendDir)
$url="http://localhost:$Port/"
$probeUrl="http://127.0.0.1:$Port/"
$expectedRelease=(Get-Content -Raw -LiteralPath (Join-Path $FrontendDir 'release.txt')).Trim()
function Test-ExpectedFrontend {
    try {
        $reply=Invoke-WebRequest -Uri ($probeUrl + 'release.txt') -UseBasicParsing -TimeoutSec 3
        return ($reply.StatusCode -eq 200 -and ([string]$reply.Content).Trim() -ceq $expectedRelease)
    } catch { return $false }
}
if (Test-ExpectedFrontend) {
    $listener=Get-NetTCPConnection -LocalPort $Port -State Listen | Select-Object -First 1
    $owner=Get-CimInstance Win32_Process -Filter "ProcessId=$($listener.OwningProcess)"
    if ($owner.CommandLine -and $owner.CommandLine.Contains($FrontendDir)) {
        Write-Output "FRONTEND READY $expectedRelease $url"
        return
    }
}
if (Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue) { throw "PORT_IN_USE $Port。当前服务与本项目版本或目录不符，请选择空闲端口或核对已运行的版本。" }
$python=(Get-Command python -ErrorAction Stop).Source
$logs=Join-Path $projectDir '.artifacts'
New-Item -ItemType Directory -Force -Path $logs | Out-Null
$args=@('-X','utf8','-m','http.server',"$Port",'--bind','127.0.0.1','--directory',('"'+$FrontendDir+'"'))
$process=Start-Process -FilePath $python -ArgumentList $args -WindowStyle Hidden -PassThru `
    -RedirectStandardOutput (Join-Path $logs 'frontend.stdout.log') -RedirectStandardError (Join-Path $logs 'frontend.stderr.log')
for ($attempt=0; $attempt -lt 20; $attempt++) {
    if (Test-ExpectedFrontend) { Write-Output "FRONTEND READY $expectedRelease PID=$($process.Id) $url"; return }
    if ($process.HasExited) { break }
    Start-Sleep -Milliseconds 200
}
throw '前端启动失败，请查看 .artifacts/frontend.stderr.log。'
