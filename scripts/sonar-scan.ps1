# SonarQube 统一扫描入口：构建（含 Java/前端覆盖率）-> 扫描 -> 等待质量门禁
# 用法：pwsh scripts/sonar-scan.ps1 [-SonarHostUrl http://localhost:9000] [-ProjectKey beanchan123321_ai-demo-v2] [-SkipTests] [-SkipWebCoverage] [-SkipClasspath] [-SkipQualityGate]
param(
    [string]$SonarHostUrl,
    [string]$ProjectKey = "beanchan123321_ai-demo-v2",
    [string]$ScannerHome,
    [switch]$SkipTests,
    [switch]$SkipWebCoverage,
    [switch]$SkipClasspath,
    [switch]$SkipBuild,
    [switch]$SkipQualityGate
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
if (-not $SonarHostUrl) { $SonarHostUrl = "http://localhost:9000" }
if (-not $env:SONAR_TOKEN) { throw "缺少 SONAR_TOKEN：请写入 .env.quality.local 或设置同名环境变量" }
$env:SONAR_SCANNER_SKIP_JRE_PROVISIONING = "true"
if (-not $env:SONAR_USER_HOME) {
    $sonarHome = if (Test-Path "D:\data\tools") { "D:\data\tools\sonar-home" } else { Join-Path $env:LOCALAPPDATA "sonar-home" }
    $env:SONAR_USER_HOME = $sonarHome
}
New-Item -ItemType Directory -Force -Path $env:SONAR_USER_HOME | Out-Null

$version = (& git rev-parse --short HEAD 2>$null)
if ($LASTEXITCODE -ne 0 -or -not $version) { $version = "local" }

# 3) 构建：统一使用仓库内 settings-v2.xml（全局镜像 TLS 不可靠）
$mvnArgs = @("-B", "-q")
$settings = Join-Path $root ".mvn\settings-v2.xml"
if (Test-Path $settings) { $mvnArgs = @("-s", $settings) + $mvnArgs }
$mvnArgs += "verify"
if ($SkipTests) { $mvnArgs += "-DskipTests" }

if ($SkipBuild) {
    Write-Host "跳过构建：复用已有 target/ 产物（-SkipBuild）"
}
else {
    Write-Host "运行: mvn $($mvnArgs -join ' ')"
    & mvn @mvnArgs
    if ($LASTEXITCODE -ne 0) { throw "构建失败（mvn 退出码 $LASTEXITCODE）" }
}

# 4) 前端覆盖率：Node test runner -> lcov，供 Sonar 导入
if (-not $SkipWebCoverage) {
    $node = Get-Command node -ErrorAction SilentlyContinue
    if (-not $node) { throw "未找到 node，无法生成前端覆盖率；可显式使用 -SkipWebCoverage" }
    Write-Host "运行: node scripts/sonar-web-coverage.mjs"
    & node "scripts/sonar-web-coverage.mjs"
    if ($LASTEXITCODE -ne 0) { throw "前端覆盖率生成失败（node 退出码 $LASTEXITCODE）" }
}

# 5) 分析：优先 Sonar Scanner CLI（不依赖 mvn 的 sonar 插件解析全局镜像）
function Resolve-ScannerHome {
    if ($ScannerHome -and (Test-Path (Join-Path $ScannerHome "bin\sonar-scanner.bat"))) { return $ScannerHome }
    $known = Get-ChildItem "D:\data\tools\sonar-scanner" -Directory -ErrorAction SilentlyContinue |
        Where-Object { Test-Path (Join-Path $_.FullName "bin\sonar-scanner.bat") } |
        Select-Object -First 1
    if ($known) { return $known.FullName }
    $cmd = Get-Command "sonar-scanner" -ErrorAction SilentlyContinue
    if ($cmd) { return Split-Path -Parent (Split-Path -Parent $cmd.Source) }
    return $null
}

# 5.5) Java 依赖 classpath：缺失 sonar.java.libraries 时 Sonar 只能做不完整类型解析，会漏报规则
$generatedSettings = Join-Path $root ".artifacts\sonar-scan.generated.properties"
if (-not $SkipClasspath) {
    $cpArgs = @("-B", "-q")
    if (Test-Path $settings) { $cpArgs = @("-s", $settings) + $cpArgs }
    $cpArgs += @("dependency:build-classpath", "-Dmdep.outputFile=target/sonar-classpath.txt", "-DskipTests")
    Write-Host "运行: mvn $($cpArgs -join ' ')"
    & mvn @cpArgs
    if ($LASTEXITCODE -ne 0) { throw "生成 Java 依赖 classpath 失败（mvn 退出码 $LASTEXITCODE）" }

    $cpFiles = Get-ChildItem -Path $root -Recurse -Depth 3 -Filter "sonar-classpath.txt" -ErrorAction SilentlyContinue
    $jars = New-Object System.Collections.Generic.List[string]
    foreach ($cpFile in $cpFiles) {
        foreach ($entry in ((Get-Content $cpFile.FullName -Raw) -split ';')) {
            $jar = $entry.Trim()
            if ($jar) { $jars.Add($jar) }
        }
    }
    # .properties 中反斜杠是转义符，Windows 绝对路径必须转成正斜杠，否则 sonar.java.libraries 全部失效
    $normalizedJars = @($jars | Sort-Object -Unique | ForEach-Object { $_ -replace '\\', '/' })
    $libraries = ($normalizedJars -join ',')
    if (-not $libraries) { throw "classpath 为空，无法为 Sonar 提供 sonar.java.libraries" }

    $baseProperties = Get-Content (Join-Path $root "sonar-project.properties")
    $generatedLines = @(
        "# 本文件由 scripts/sonar-scan.ps1 生成，勿手工编辑（.artifacts/ 已 gitignore）",
        "sonar.java.libraries=$libraries",
        "sonar.java.test.libraries=$libraries"
    )
    New-Item -ItemType Directory -Force -Path (Split-Path $generatedSettings) | Out-Null
    Set-Content -Path $generatedSettings -Value ($baseProperties + $generatedLines) -Encoding UTF8
    Write-Host "Java 依赖 classpath: $((($jars | Sort-Object -Unique) | Measure-Object).Count) 个 jar"
}

$gateWait = if ($SkipQualityGate) { "false" } else { "true" }
$scanner = Resolve-ScannerHome
if ($scanner) {
    $scannerArgs = @(
        "-Dsonar.host.url=$SonarHostUrl",
        "-Dsonar.projectKey=$ProjectKey",
        "-Dsonar.projectVersion=$version",
        "-Dsonar.projectBaseDir=$root",
        "-Dsonar.qualitygate.wait=$gateWait"
    )
    if (Test-Path $generatedSettings) { $scannerArgs += "-Dproject.settings=$generatedSettings" }
    Write-Host "运行: $scanner\bin\sonar-scanner.bat $($scannerArgs -join ' ')"
    & (Join-Path $scanner "bin\sonar-scanner.bat") @scannerArgs
    $scanExit = $LASTEXITCODE
}
else {
    Write-Host "未找到 Sonar Scanner CLI，回退到 mvn sonar:sonar"
    $sonarArgs = @("-B")
    if (Test-Path $settings) { $sonarArgs = @("-s", $settings) + $sonarArgs }
    $sonarArgs += @(
        "sonar:sonar",
        "-Dsonar.host.url=$SonarHostUrl",
        "-Dsonar.projectKey=$ProjectKey",
        "-Dsonar.projectVersion=$version",
        "-Dsonar.qualitygate.wait=$gateWait"
    )
    & mvn @sonarArgs
    $scanExit = $LASTEXITCODE
}

# 6) 读取后台最终结论（上传成功不等于门禁通过）
function Get-QualityGate {
    $headers = @{ Authorization = "Bearer $env:SONAR_TOKEN" }
    $uri = "$SonarHostUrl/api/qualitygates/project_status?projectKey=$ProjectKey"
    return Invoke-RestMethod -Uri $uri -Headers $headers -TimeoutSec 30
}

$gate = $null
try {
    $gate = Get-QualityGate
    Write-Host "质量门禁: $($gate.projectStatus.status)"
    $gate.projectStatus.conditions | Where-Object { $_.status -ne "OK" } | ForEach-Object {
        Write-Host "  [FAIL] $($_.metricKey) 实际=$($_.actualValue) 阈值=$($_.comparator) $($_.errorThreshold)"
    }
}
catch {
    Write-Warning "读取质量门禁失败：$($_.Exception.Message)"
}

if ($scanExit -ne 0) {
    if ($gate -and $gate.projectStatus.status -eq "ERROR") {
        throw "质量门禁未通过（adv152-max）；分析已完成，详见 $SonarHostUrl/dashboard?id=$ProjectKey"
    }
    throw "SonarQube 扫描失败（退出码 $scanExit）"
}

$dashboard = "$SonarHostUrl/dashboard?id=$ProjectKey"
Write-Host "扫描完成：$dashboard"
