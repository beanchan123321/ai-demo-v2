# ai-demo-v2 性能测试入口（复用 1.0 的负载脚本，host/port 通过 -J 注入）
# 用法：pwsh scripts/run-jmeter.ps1 -TargetHost localhost -Port 8080 -Duration 60 -Threads 5
param(
    [string]$TargetHost = "localhost",
    [int]$Port = 8080,
    [int]$Duration = 60,
    [int]$Threads = 5,
    [string]$Token = "",
    [string]$JmeterHome = "D:\data\tools\apache-jmeter-5.6.3"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
# 本机 PATH 上的 java 指向失效旧 JRE，jmeter.bat 裸调 java -version 会失败；
# 优先用 JAVA_HOME 的 java 直接跑 ApacheJMeter.jar，找不到再退回 bat。
$jmeterBat = Join-Path $JmeterHome "bin\jmeter.bat"
$jmeterJar = Join-Path $JmeterHome "bin\ApacheJMeter.jar"
$javaExe = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "bin\java.exe" } else { $null }
if (-not $javaExe -or -not (Test-Path $javaExe)) { $javaExe = "C:\Program Files\Java\jdk-25\bin\java.exe" }
if (-not (Test-Path $javaExe)) { throw "未找到可用 JDK，请设置 JAVA_HOME" }
$useJar = Test-Path $jmeterJar
if (-not $useJar -and -not (Test-Path $jmeterBat)) {
    throw "未找到 JMeter：$JmeterHome；安装后通过 -JmeterHome 指定"
}

# 产物统一进 .artifacts/（已 gitignore），仓库里只留计划与脚本
$outDir = Join-Path $root ".artifacts\jmeter\results"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$result = Join-Path $outDir "result-$stamp.jtl"
$report = Join-Path $outDir "report-$stamp"
$plan = Join-Path $root "quality\jmeter\ai-demo-v2-loadtest.jmx"

$jmeterArgs = @(
    "-n", "-t", $plan,
    "-JHOST=$TargetHost", "-JPORT=$Port",
    "-JDURATION=$Duration",
    "-JTHREADS_ANON=$Threads", "-JTHREADS_AUTH=0", "-JTHREADS_FRONT=0",
    "-JTOKEN=$Token", "-JRESULT_FILE=$result",
    "-l", $result, "-e", "-o", $report
)

Write-Host "运行: $javaExe -jar ApacheJMeter.jar $($jmeterArgs -join ' ')"
if ($useJar) { & $javaExe -jar $jmeterJar @jmeterArgs } else { & $jmeterBat @jmeterArgs }
if ($LASTEXITCODE -ne 0) { throw "JMeter 执行失败（exit $LASTEXITCODE）" }
Write-Host "报告: $report\index.html"
