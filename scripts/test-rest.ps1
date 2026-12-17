param([string]$TomcatHome='', [string]$JdkHome='')
$ErrorActionPreference='Stop'
$OutputEncoding=[Text.UTF8Encoding]::new($false)
[Console]::OutputEncoding=$OutputEncoding
. (Join-Path $PSScriptRoot 'resolve-tools.ps1')
$TomcatHome=Resolve-TomcatHome $TomcatHome
$JdkHome=Resolve-JdkHome $JdkHome
$projectDir=Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectDir
$runtime=Join-Path $projectDir '.artifacts\rest-test\runtime'
$testDatabase=Join-Path $projectDir ('.artifacts\rest-test\data-' + [guid]::NewGuid().ToString('N') + '\student-registration')
$testFrontend=Join-Path $projectDir '.artifacts\rest-test\frontend'
New-Item -ItemType Directory -Force -Path (Join-Path $projectDir '.artifacts') | Out-Null
# 测试会修改演示记录，只能复用本项目专用测试进程，不能碰其他服务。
foreach ($port in 18082,18083) {
    $listener=Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($listener) {
        $process=Get-CimInstance Win32_Process -Filter "ProcessId = $($listener.OwningProcess)"
        $expected=if ($port -eq 18082) { "start-" + (Get-InstanceTag $runtime) } else { $testFrontend }
        if (-not $process.CommandLine.Contains($expected)) { throw "测试端口 $port 被其他进程占用，未执行数据测试。" }
    }
}
$backendStarted=$false
$frontendStarted=$false
$previousTestUrl=$env:REST_TEST_URL
$previousUiUrl=$env:REST_UI_URL
$env:REST_TEST_URL='http://127.0.0.1:18082/student-registration/api'
$env:REST_UI_URL='http://127.0.0.1:18083/'
Start-Transcript -Path (Join-Path $projectDir '.artifacts\rest-tests.log') -Force | Out-Null
try {
    # 每次重新编译，避免上一次留下的测试进程掩盖源码变更。
    if (Get-NetTCPConnection -LocalPort 18082 -State Listen -ErrorAction SilentlyContinue) {
        & (Join-Path $PSScriptRoot 'stop-webapp.ps1') -TomcatHome $TomcatHome -JdkHome $JdkHome -RuntimeDir $runtime -Port 18082
    }
    & (Join-Path $PSScriptRoot 'start-webapp.ps1') -TomcatHome $TomcatHome -JdkHome $JdkHome -Port 18082 -ShutdownPort 18006 -RuntimeDir $runtime -DatabasePath $testDatabase -AllowedOrigins 'http://localhost:18081,http://127.0.0.1:18083'
    $backendStarted=$true
    & (Join-Path $PSScriptRoot 'start-webapp.ps1') -TomcatHome $TomcatHome -JdkHome $JdkHome -Port 18082 -ShutdownPort 18006 -RuntimeDir $runtime -DatabasePath $testDatabase -AllowedOrigins 'http://localhost:18081,http://127.0.0.1:18083'
    & python -X utf8 -m unittest discover -s tests -p test_academic_portal.py
    if ($LASTEXITCODE -ne 0) { throw '默认排期或培养方案检查失败。' }
    & python -X utf8 tests/stage_test_calendar.py
    if ($LASTEXITCODE -ne 0) { throw '测试批次准备失败。' }
    & python -X utf8 tests/run_rest_checks.py | Out-Host
    if ($LASTEXITCODE -ne 0) { throw 'HTTP 或架构检查失败。' }
    & node --check frontend/app.js | Out-Host
    if ($LASTEXITCODE -ne 0) { throw '前端 JavaScript 语法检查失败。' }
    $classes=Join-Path $projectDir '.artifacts\db-checks'
    New-Item -ItemType Directory -Force -Path $classes | Out-Null
    $classpath=(Join-Path $TomcatHome 'lib\servlet-api.jar')+';'+(Join-Path $runtime 'webapps\student-registration\WEB-INF\classes')+';'+((Get-ChildItem -LiteralPath (Join-Path $projectDir 'backend\src\main\webapp\WEB-INF\lib') -Filter '*.jar').FullName -join ';')
    $compileTests=New-JavaArgumentFile $projectDir 'compile-tests' @('--release','17','-encoding','UTF-8','-classpath',$classpath,'-d',$classes,'tests/DatabaseCheck.java','tests/MigrationCheck.java','tests/AcademicUpgradeCheck.java')
    & (Join-Path $JdkHome 'bin\javac.exe') '-J-Dfile.encoding=UTF-8' $compileTests | Out-Host
    if ($LASTEXITCODE -ne 0) { throw '数据库检查编译失败。' }
    $runTests=New-JavaArgumentFile $projectDir 'database-tests' @('-Dfile.encoding=UTF-8','-classpath',"$classpath;$classes",'edu.demo.DatabaseCheck',$classes)
    & (Join-Path $JdkHome 'bin\java.exe') $runTests | Out-Host
    if ($LASTEXITCODE -ne 0) { throw '数据库检查失败。' }
    & python -X utf8 tests/persistence_http.py prepare | Out-Host
    if ($LASTEXITCODE -ne 0) { throw '持久化样本准备失败。' }
    & (Join-Path $PSScriptRoot 'stop-webapp.ps1') -TomcatHome $TomcatHome -JdkHome $JdkHome -RuntimeDir $runtime -Port 18082
    & (Join-Path $PSScriptRoot 'start-webapp.ps1') -TomcatHome $TomcatHome -JdkHome $JdkHome -Port 18082 -ShutdownPort 18006 -RuntimeDir $runtime -DatabasePath $testDatabase -AllowedOrigins 'http://localhost:18081,http://127.0.0.1:18083'
    & python -X utf8 tests/persistence_http.py check | Out-Host
    if ($LASTEXITCODE -ne 0) { throw '真实重启后的持久化检查失败。' }
    & node tests/attendance_pdf_check.cjs
    if ($LASTEXITCODE -ne 0) { throw 'PDF 分页与字体检查失败。' }
    & node -e "try {require.resolve('playwright')} catch {process.exit(1)}"
    if ($LASTEXITCODE -eq 0) {
        New-Item -ItemType Directory -Force -Path $testFrontend | Out-Null
        Copy-Item -Path (Join-Path $projectDir 'frontend\*') -Destination $testFrontend -Recurse -Force
        [IO.File]::WriteAllText((Join-Path $testFrontend 'config.js'),"window.APP_CONFIG={apiBase:'http://127.0.0.1:18082/student-registration/api'};",[Text.UTF8Encoding]::new($false))
        & (Join-Path $PSScriptRoot 'start-frontend.ps1') -Port 18083 -FrontendDir $testFrontend
        $frontendStarted=$true
        & (Join-Path $PSScriptRoot 'start-frontend.ps1') -Port 18083 -FrontendDir $testFrontend
        & node tests/academic_ui.cjs | Out-Host
        if ($LASTEXITCODE -ne 0) { throw '浏览器回归失败。' }
    } else { Write-Output 'SKIP browser: 缺少 Playwright，已完成接口和 PDF 检查。' }
    # 用真正的 v1 文件启动两次 Tomcat，核对学生原账号和选课接口。
    $legacyDatabase=Join-Path $projectDir ('.artifacts\rest-test\v1-' + [guid]::NewGuid().ToString('N') + '\registration')
    $makeLegacy=New-JavaArgumentFile $projectDir 'make-v1-fixture' @('-classpath',"$classpath;$classes",'edu.demo.MigrationCheck',$legacyDatabase)
    & (Join-Path $JdkHome 'bin\java.exe') $makeLegacy
    if ($LASTEXITCODE -ne 0) { throw '旧库测试数据准备失败。' }
    foreach ($phase in 'upgrade', 'restart') {
        & (Join-Path $PSScriptRoot 'stop-webapp.ps1') -TomcatHome $TomcatHome -JdkHome $JdkHome -RuntimeDir $runtime -Port 18082
        $backendStarted=$false
        & (Join-Path $PSScriptRoot 'start-webapp.ps1') -TomcatHome $TomcatHome -JdkHome $JdkHome -Port 18082 -ShutdownPort 18006 -RuntimeDir $runtime -DatabasePath $legacyDatabase -AllowedOrigins 'http://localhost:18081,http://127.0.0.1:18083'
        $backendStarted=$true
        & python -X utf8 tests/persistence_http.py legacy | Out-Host
        if ($LASTEXITCODE -ne 0) { throw "旧库 $phase 后的账号或选课核对失败。" }
    }
    Write-Output 'REST CHECKS PASSED'
} finally {
    $env:REST_TEST_URL=$previousTestUrl
    $env:REST_UI_URL=$previousUiUrl
    if ($backendStarted) { & (Join-Path $PSScriptRoot 'stop-webapp.ps1') -TomcatHome $TomcatHome -JdkHome $JdkHome -RuntimeDir $runtime -Port 18082 }
    if ($frontendStarted) {
        $listener=Get-NetTCPConnection -LocalPort 18083 -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($listener) {
            $process=Get-CimInstance Win32_Process -Filter "ProcessId = $($listener.OwningProcess)"
            if ($process.CommandLine.Contains($testFrontend)) { Stop-Process -Id $listener.OwningProcess }
        }
    }
    Stop-Transcript | Out-Null
}
