# SonarQube Cloud 扫描入口：先构建（含单测覆盖率），再由 Sonar Scanner CLI 上传结果
# 用法：powershell -File scripts/sonar-scan.ps1 [-SonarHostUrl https://sonarcloud.io] [-ProjectKey beanchan123321_ai-demo-v2] [-SkipTests]
param(
    [string]$SonarHostUrl,
    [string]$ProjectKey = "beanchan123321_ai-demo-v2",
    [string]$ScannerHome,
    [switch]$SkipTests
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# 1) JDK：PATH 上的 java 可能指向失效旧 JRE，统一按 JAVA_HOME -> 本机常见安装目录解析
function Resolve-JdkHome {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
    $candidates += @(
        "C:\Program Files\Java\jdk-25",
        "C:\Program Files\Java\jdk-21",
        "C:\Program Files\Java\jdk-17"
    )
    foreach ($dir in $candidates) {
        if ($dir -and (Test-Path (Join-Path $dir "bin\java.exe"))) { return $dir }
    }
    throw "未找到可用 JDK（bin\java.exe），请安装 JDK 25 或设置 JAVA_HOME"
}
$env:JAVA_HOME = Resolve-JdkHome
Write-Host "使用 JDK: $env:JAVA_HOME"

# 2) 本地凭据：.env.quality.local 不入库，token 只经环境变量传给扫描器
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
if (-not $SonarHostUrl) { $SonarHostUrl = "https://sonarcloud.io" }
if (-not $env:SONAR_TOKEN) { throw "缺少 SONAR_TOKEN：请写入 .env.quality.local 或设置同名环境变量" }
$env:SONAR_SCANNER_SKIP_JRE_PROVISIONING = "true"
if (-not $env:SONAR_USER_HOME) {
    $sonarHome = if (Test-Path "D:\data\tools") { "D:\data\tools\sonar-home" } else { Join-Path $env:LOCALAPPDATA "sonar-home" }
    $env:SONAR_USER_HOME = $sonarHome
}
New-Item -ItemType Directory -Force -Path $env:SONAR_USER_HOME | Out-Null

# 3) 构建：统一使用仓库内 settings-v2.xml（全局镜像 TLS 不可靠）
$mvnArgs = @("-B", "-q")
$settings = Join-Path $root ".mvn\settings-v2.xml"
if (Test-Path $settings) { $mvnArgs = @("-s", $settings) + $mvnArgs }
$mvnArgs += "verify"
if ($SkipTests) { $mvnArgs += "-DskipTests" }

Write-Host "运行: mvn $($mvnArgs -join ' ')"
& mvn @mvnArgs
if ($LASTEXITCODE -ne 0) { throw "构建失败（mvn 退出码 $LASTEXITCODE）" }

# 4) 分析：优先 Sonar Scanner CLI（不依赖 mvn 的 sonar 插件解析全局镜像）
function Resolve-ScannerHome {
    if ($ScannerHome -and (Test-Path (Join-Path $ScannerHome "bin\sonar-scanner.bat"))) { return $ScannerHome }
    $known = Get-ChildItem "D:\data\tools" -Directory -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -like "sonar-scanner*" } |
        ForEach-Object { Get-ChildItem $_.FullName -Directory -ErrorAction SilentlyContinue } |
        Where-Object { $_.Name -like "sonar-scanner-*" } |
        Where-Object { Test-Path (Join-Path $_.FullName "bin\sonar-scanner.bat") } |
        Select-Object -First 1
    if ($known) { return $known.FullName }
    $cmd = Get-Command "sonar-scanner" -ErrorAction SilentlyContinue
    if ($cmd) { return Split-Path -Parent (Split-Path -Parent $cmd.Source) }
    return $null
}

$scanner = Resolve-ScannerHome
if ($scanner) {
    $scannerArgs = @(
        "-Dsonar.host.url=$SonarHostUrl",
        "-Dsonar.projectKey=$ProjectKey",
        "-Dsonar.projectBaseDir=$root"
    )
    Write-Host "运行: $scanner\bin\sonar-scanner.bat $($scannerArgs -join ' ')"
    & (Join-Path $scanner "bin\sonar-scanner.bat") @scannerArgs
    if ($LASTEXITCODE -ne 0) { throw "SonarQube 扫描失败（scanner 退出码 $LASTEXITCODE）" }
}
else {
    Write-Host "未找到 Sonar Scanner CLI，回退到 mvn sonar:sonar"
    $sonarArgs = @("-B")
    if (Test-Path $settings) { $sonarArgs = @("-s", $settings) + $sonarArgs }
    $sonarArgs += @("sonar:sonar", "-Dsonar.host.url=$SonarHostUrl", "-Dsonar.projectKey=$ProjectKey")
    & mvn @sonarArgs
    if ($LASTEXITCODE -ne 0) { throw "SonarQube 扫描失败（mvn sonar:sonar 退出码 $LASTEXITCODE）" }
}

$dashboard = "$SonarHostUrl/dashboard?id=$ProjectKey"
Write-Host "扫描完成：$dashboard"

