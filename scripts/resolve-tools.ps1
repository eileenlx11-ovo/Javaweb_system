# 供 start/stop/build 脚本复用：解析 JDK 与 Tomcat 安装目录。
# 优先使用显式参数，其次环境变量，最后常见安装路径；找到可用目录即返回。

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
    $candidates += 'C:\develop\jdk'
    foreach ($candidate in $candidates) {
        if (-not $candidate) { continue }
        if ((Test-Path -LiteralPath (Join-Path $candidate 'bin\java.exe')) -and
            (Test-Path -LiteralPath (Join-Path $candidate 'bin\javac.exe'))) { return $candidate }
    }
    throw '找不到 JDK：请用 -JdkHome 指定，或设置环境变量 JAVA_HOME。需要 JDK 17 或更高版本。'
}

function Resolve-TomcatHome([string]$Explicit) {
    $candidates = @()
    if ($Explicit) { $candidates += $Explicit }
    if ($env:CATALINA_HOME) { $candidates += $env:CATALINA_HOME }
    $candidates += 'D:\software\Tomcat\apache-tomcat-9.0.123'
    $roots = @('C:\', 'D:\', 'C:\Program Files', (Join-Path $env:LOCALAPPDATA 'Programs'))
    foreach ($root in $roots) {
        if (-not $root -or -not (Test-Path -LiteralPath $root)) { continue }
        foreach ($found in Get-ChildItem -LiteralPath $root -Directory -Filter 'apache-tomcat-9*' -ErrorAction SilentlyContinue) {
            $candidates += $found.FullName
        }
    }
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path -LiteralPath (Join-Path $candidate 'bin\bootstrap.jar'))) { return $candidate }
    }
    throw '找不到 Tomcat：请用 -TomcatHome 指定，或设置环境变量 CATALINA_HOME。本项目需要 Tomcat 9（javax.servlet）。'
}
