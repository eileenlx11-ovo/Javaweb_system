# 默认只执行离线检查。完整 HTTP 回归需要已有的独立 MySQL 测试库和 Tomcat 测试实例。
param([string]$Maven='mvn', [switch]$Http)
$ErrorActionPreference='Stop'
Push-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
try {
    & $Maven test
    if ($LASTEXITCODE -ne 0) { throw 'JUnit 检查失败。' }
    & python -X utf8 tests/test_rest_architecture.py
    if ($LASTEXITCODE -ne 0) { throw '目录和依赖检查失败。' }
    if ($Http) {
        if ($env:REST_TEST_URL -ne 'http://127.0.0.1:18082/student-registration/api' -or -not $env:COURSE_LOG_DIR) {
            throw '请按 README 配置隔离测试实例及日志目录。'
        }
        & python -X utf8 -m unittest discover -s tests -p test_academic_portal.py
        if ($LASTEXITCODE -ne 0) { throw '默认批次和培养方案检查失败。' }
        & python -X utf8 tests/stage_test_calendar.py
        if ($LASTEXITCODE -ne 0) { throw '测试批次准备失败。' }
        & python -X utf8 tests/run_rest_checks.py
        if ($LASTEXITCODE -ne 0) { throw 'HTTP 回归失败。' }
    }
} finally { Pop-Location }
