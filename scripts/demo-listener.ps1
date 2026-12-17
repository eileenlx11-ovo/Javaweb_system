$ErrorActionPreference='Stop'
if ($env:REST_TEST_URL -ne 'http://127.0.0.1:18082/student-registration/api' -or -not $env:COURSE_LOG_DIR) {
    throw '请按 README 准备仅用于回归的测试实例，并先开放测试批次。'
}
Push-Location -LiteralPath (Join-Path $PSScriptRoot '..\tests')
try {
    & python -X utf8 -m unittest test_rest_listener.RequestLogTest.test_four_classroom_actions
    if ($LASTEXITCODE -ne 0) { throw '日志演示检查失败。' }
} finally { Pop-Location }
