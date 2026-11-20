# 本地 SonarQube 扫描入口：构建 + 分析一次完成
# 用法：pwsh scripts/sonar-scan.ps1 [-SonarHostUrl http://localhost:9000] [-ProjectKey ai-demo-v2] [-SkipTests]
param(
    [string]$SonarHostUrl,
    [string]$ProjectKey = "ai-demo-v2",
    [switch]$SkipTests
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# 1) JDK：JAVA_HOME 失效时回退到本机已安装的 JDK（PATH 里的 java 可能指向旧 JRE）
$javaExe = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "binjava.exe" } else { $null }
if (-not $javaExe -or -not (Test-Path $javaExe)) {
    $fallback = @(
        "C:\Program Files\Java\jdk-25",
        "C:\Program Files\Java\jdk-21",
        "C:\Program Files\Java\jdk-17"
    ) | Where-Object { Test-Path (Join-Path $_ "bin\java.exe") } | Select-Object -First 1
    if (-not $fallback) { throw "未找到可用 JDK，请安装 JDK 并设置 JAVA_HOME" }
    $env:JAVA_HOME = $fallback
    Write-Host "JAVA_HOME 已回退为 $env:JAVA_HOME"
}

# 2) 本地凭据：不入库，token 只通过环境变量传给扫描器
$envFile = Join-Path $root ".env.quality.local"
if (Test-Path $envFile) {
    Get-Content $envFile | Where-Object { $_ -match '^\s*[^#].*=' } | ForEach-Object {
        $pair = $_ -split '=', 2
        $key = $pair[0].Trim()
        $value = $pair[1].Trim()
        if ($key -eq 'SONAR_HOST_URL' -and -not $SonarHostUrl) { $SonarHostUrl = $value }
        if ($key -eq 'SONAR_TOKEN' -and -not $env:SONAR_TOKEN) { $env:SONAR_TOKEN = $value }
    }
}
if (-not $SonarHostUrl) { $SonarHostUrl = "http://localhost:9000" }
if (-not $env:SONAR_TOKEN) { throw "缺少 SONAR_TOKEN：请写入 .env.quality.local 或设置同名环境变量" }

# 3) 构建 + 分析
$mvnArgs = @("-B", "verify")
if ($SkipTests) { $mvnArgs += "-DskipTests" }
$mvnArgs += @("sonar:sonar", "-Dsonar.host.url=$SonarHostUrl", "-Dsonar.projectKey=$ProjectKey")

Write-Host "运行: mvn $($mvnArgs -join ' ')"
& mvn @mvnArgs
if ($LASTEXITCODE -ne 0) { throw "SonarQube 扫描失败（mvn 退出码 $LASTEXITCODE）" }

$dashboard = "$SonarHostUrl/dashboard?id=$ProjectKey"
Write-Host "扫描完成：$dashboard"
