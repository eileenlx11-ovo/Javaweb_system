# 独立的 Tomcat、全新演示库、独立日志。原项目的批次、选课与日志不受影响。
$ErrorActionPreference='Stop'
[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false)
$project=Split-Path -Parent $PSScriptRoot
$base=Join-Path $project '.artifacts\listener-demo'
$runtime=Join-Path $base 'runtime'
$database=Join-Path $base ('data-' + [guid]::NewGuid().ToString('N') + '\registration')
if ([Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners() |
        Where-Object { $_.Port -in 18480,18405 }) {
    throw '演示端口 18480 或 18405 已在使用，请等待上一次演示结束。'
}
$previous=$env:REST_TEST_URL
$env:REST_TEST_URL='http://127.0.0.1:18480/student-registration/api'
Push-Location -LiteralPath (Join-Path $project 'tests')
try {
    & (Join-Path $PSScriptRoot 'start-webapp.ps1') -RuntimeDir $runtime -DatabasePath $database -Port 18480 -ShutdownPort 18405 -AllowedOrigins 'http://localhost:18081'
    try {
        # 只在本次新建的演示库里开放 2024 级。正式系统不受演示日期影响。
        & python -X utf8 stage_test_calendar.py
        if ($LASTEXITCODE -ne 0) { throw '演示批次准备失败。' }
        & python -X utf8 -m unittest test_rest_listener.RequestLogTest.test_four_classroom_actions
        if ($LASTEXITCODE -ne 0) { throw '操作日志演示未通过，请检查上面的请求结果。' }
    } finally {
        & (Join-Path $PSScriptRoot 'stop-webapp.ps1') -RuntimeDir $runtime -Port 18480
    }
} finally {
    Pop-Location
    $env:REST_TEST_URL=$previous
}
