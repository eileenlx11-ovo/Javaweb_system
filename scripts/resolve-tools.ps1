# Windows 的 Java 启动器可能以本地代码页读取命令行。UTF-8 参数文件保留中文和空格。
function New-JavaArgumentFile([string]$ProjectDir, [string]$Name, [string[]]$Arguments) {
    $relative=".artifacts/java-arguments/$Name.args"
    $output=Join-Path $ProjectDir $relative
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $output) | Out-Null
    $projectPrefix=$ProjectDir.Replace('\','/').TrimEnd('/') + '/'
    $lines=@($Arguments | ForEach-Object { '"' + $_.Replace('\','/').Replace($projectPrefix,'./').Replace('"','\"') + '"' })
    [IO.File]::WriteAllLines($output, [string[]]$lines, [Text.UTF8Encoding]::new($false))
    return "@$relative"
}

function Get-InstanceTag([string]$Path) {
    $sha=[Security.Cryptography.SHA256]::Create()
    try {
        $bytes=[Text.Encoding]::UTF8.GetBytes($Path.ToLowerInvariant())
        return ([BitConverter]::ToString($sha.ComputeHash($bytes))).Replace('-','').ToLowerInvariant()
    } finally { $sha.Dispose() }
}

function Resolve-JdkHome([string]$Explicit) {
    $candidates = @()
    if ($Explicit) { $candidates += $Explicit }
    if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
    foreach ($candidate in $candidates) {
        if (-not $candidate) { continue }
        if ((Test-Path -LiteralPath (Join-Path $candidate 'bin\java.exe')) -and
            (Test-Path -LiteralPath (Join-Path $candidate 'bin\javac.exe'))) { return $candidate }
    }
    throw '找不到 JDK：请用 -JdkHome 指定，或设置环境变量 JAVA_HOME。需要 JDK 17 或更高版本。'
}

function Resolve-TomcatHome([string]$Explicit, [string]$JdkHome='') {
    $resolvedJdk = Resolve-JdkHome $JdkHome
    $candidates = @()
    if ($Explicit) { $candidates += $Explicit }
    if ($env:CATALINA_HOME) { $candidates += $env:CATALINA_HOME }
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path -LiteralPath (Join-Path $candidate 'bin\bootstrap.jar'))) {
            $info = & (Join-Path $resolvedJdk 'bin\java.exe') -classpath (Join-Path $candidate 'lib\catalina.jar') org.apache.catalina.util.ServerInfo
            if ($info -match 'Tomcat/10\.1\.') { return $candidate }
        }
    }
    throw '需要 Tomcat 10.1。请设置 CATALINA_HOME 或指定 -TomcatHome。'
}
