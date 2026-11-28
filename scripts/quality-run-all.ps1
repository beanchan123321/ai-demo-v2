#Requires -Version 5.1
<#
.SYNOPSIS
  ai-demo-v2 分级质量检查流水线（Quick / Standard / Full）。
.DESCRIPTION
  按开发阶段分层执行本地质量门禁，报告输出至 .artifacts/quality-reports/summary.md：
  - Quick    : 日常小量开发（~5-15s）——仅检查本次 git 改动受影响模块/文件 + GW-SEC
  - Standard : 提交/PR 前（~30-90s）——GitNexus detect-changes + 安全三件套 + 变更模块单测 + 前端 Lint + 治理校验
  - Full     : 发布/验收前（全量 7 步）——完整 GitNexus + 安全三件套 + 全量 mvn verify + 前端 Lint + vue-review + 治理校验 + SonarCloud
.EXAMPLE
  powershell -NoProfile -File scripts/quality-run-all.ps1 -Mode Quick
  powershell -NoProfile -File scripts/quality-run-all.ps1 -Mode Standard
  powershell -NoProfile -File scripts/quality-run-all.ps1 -Mode Full -RefreshGraph
#>
[CmdletBinding()]
param(
  [ValidateSet('Quick', 'Standard', 'Full')]
  [string]$Mode = 'Full',
  [switch]$RefreshGraph,
  [switch]$SkipGraph,
  [switch]$SkipSecurity,
  [switch]$SkipTests,
  [switch]$SkipFrontend,
  [switch]$SkipVueReview,
  [switch]$SkipDesignVerify,
  [switch]$SkipSonar
)

$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# 进程内 PATH 补齐 npm 全局目录与 Python Scripts（确保 ast-grep / semgrep 可被定位）
$extraPaths = @(
  (Join-Path $env:APPDATA 'npm')
)
$pyScripts = (& py -3 -c "import sysconfig; print(sysconfig.get_path('scripts'))" 2>$null)
if ($pyScripts -and (Test-Path $pyScripts)) { $extraPaths += $pyScripts }
$validExtra = $extraPaths | Where-Object { $_ -and (Test-Path $_) }
if ($validExtra.Count -gt 0) { $env:Path = ($validExtra -join ';') + ';' + $env:Path }

# 按 Mode 设定默认跳过策略（显式传参优先）
if ($Mode -eq 'Quick') {
  if (-not $PSBoundParameters.ContainsKey('SkipGraph')) { $SkipGraph = $true }
  if (-not $PSBoundParameters.ContainsKey('SkipVueReview')) { $SkipVueReview = $true }
  if (-not $PSBoundParameters.ContainsKey('SkipSonar')) { $SkipSonar = $true }
} elseif ($Mode -eq 'Standard') {
  if (-not $PSBoundParameters.ContainsKey('SkipVueReview')) { $SkipVueReview = $true }
  if (-not $PSBoundParameters.ContainsKey('SkipSonar')) { $SkipSonar = $true }
}

# 解析本次改动文件与受影响模块（供 Quick / Standard 增量加速）
$changedFiles = @()
$statusLines = & git status --porcelain 2>$null
foreach ($line in $statusLines) {
  if ($line.Length -ge 4) {
    $p = $line.Substring(3).Trim()
    if ($p -match ' -> ') { $p = ($p -split ' -> ')[-1] }
    $p = $p.Trim('"') -replace '\\', '/'
    if ($p -and (Test-Path $p -PathType Leaf)) { $changedFiles += $p }
  }
}
$changedModules = @()
$rootPomChanged = $false
foreach ($f in $changedFiles) {
  if ($f -eq 'pom.xml') { $rootPomChanged = $true }
  elseif ($f -match '^(common)/') { $changedModules += 'common' }
  elseif ($f -match '^(api/[^/]+)/') { $changedModules += $Matches[1] }
  elseif ($f -match '^(gateway/[^/]+)/') { $changedModules += $Matches[1] }
}
$changedModules = $changedModules | Select-Object -Unique
$hasJavaChanges = $rootPomChanged -or ($changedFiles | Where-Object { $_ -match '\.(java|xml|yml|yaml|properties)$' -and $_ -match '^(common|api|gateway)/' }).Count -gt 0
$hasFeChanges = ($changedFiles | Where-Object { $_ -match '\.(js|mjs|cjs|ts|vue|css|scss)$' -or $_ -match '^(eslint\.config|package\.json|\.stylelintrc)' }).Count -gt 0
$hasGovChanges = ($changedFiles | Where-Object { $_ -match '^(\.agent/|agents/|docs/standards/|docs/workflows/|\.codex/|AGENTS\.md)' }).Count -gt 0

$reportDir = Join-Path $root '.artifacts\quality-reports'
New-Item -ItemType Directory -Force -Path $reportDir | Out-Null
$summary = Join-Path $reportDir 'summary.md'

$commit = (& git rev-parse --short HEAD 2>$null)
if (-not $commit) { $commit = 'unknown' }
$branch = (& git rev-parse --abbrev-ref HEAD 2>$null)
if (-not $branch) { $branch = 'unknown' }

@(
  "# ai-demo-v2 七步质量流水线报告（Mode=$Mode）"
  ''
  ("- 时间：" + (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'))
  ("- 提交：$commit")
  ("- 分支：$branch")
  ("- 模式：$Mode（改动文件数：$($changedFiles.Count)）")
  ''
  '| 步骤 | 阶段 | 结果 | 耗时(s) | 证据 |'
  '|---|---|---|---|---|'
) | Set-Content -LiteralPath $summary -Encoding UTF8

$script:failed = 0
$totalSw = [System.Diagnostics.Stopwatch]::StartNew()

function Record-Step {
  param([string]$Step, [string]$Name, [string]$Result, [int]$Secs, [string]$Evidence)
  "| $Step | $Name | $Result | $Secs | $Evidence |" | Add-Content -LiteralPath $summary -Encoding UTF8
  Write-Host ("[{0}] {1} {2} ({3}s) - {4}" -f $Result, $Step, $Name, $Secs, $Evidence)
}

function Invoke-Logged {
  param([string]$LogPath, [scriptblock]$Action)
  & $Action *> $LogPath
  return $LASTEXITCODE
}

# 1. GitNexus 代码图谱
if (-not $SkipGraph) {
  $sw = [System.Diagnostics.Stopwatch]::StartNew()
  if ($RefreshGraph) {
    $null = Invoke-Logged (Join-Path $reportDir 'gitnexus-analyze.log') {
      powershell -NoProfile -File scripts/gitnexus.ps1 analyze
    }
  }
  $rcStatus = 0
  if ($Mode -eq 'Full') {
    $rcStatus = Invoke-Logged (Join-Path $reportDir 'gitnexus-status.log') {
      powershell -NoProfile -File scripts/gitnexus.ps1 status
    }
  }
  $rcDiff = Invoke-Logged (Join-Path $reportDir 'gitnexus-detect-changes.log') {
    powershell -NoProfile -File scripts/gitnexus.ps1 detect-changes -Scope all
  }
  $sw.Stop()
  $secs = [int][Math]::Round($sw.Elapsed.TotalSeconds)
  if ($rcDiff -eq 2) {
    Record-Step '1/7' 'GitNexus 代码图谱' 'WARN' $secs '风险为 HIGH/CRITICAL/UNKNOWN，见 gitnexus-detect-changes.log'
  } elseif ($rcStatus -ne 0 -or $rcDiff -ne 0) {
    Record-Step '1/7' 'GitNexus 代码图谱' 'WARN' $secs '执行异常，见 gitnexus-*.log'
  } elseif ($Mode -eq 'Full') {
    $statusText = Get-Content -LiteralPath (Join-Path $reportDir 'gitnexus-status.log') -Raw -ErrorAction SilentlyContinue
    if ($statusText -match 'up-to-date') {
      Record-Step '1/7' 'GitNexus 代码图谱' 'PASS' $secs 'up-to-date + detect-changes PASS'
    } else {
      Record-Step '1/7' 'GitNexus 代码图谱' 'WARN' $secs '索引可能过期（stale），建议 -RefreshGraph'
    }
  } else {
    Record-Step '1/7' 'GitNexus 代码图谱' 'PASS' $secs 'detect-changes PASS'
  }
} else {
  $skipReason = if ($Mode -eq 'Quick') { 'Quick 模式跳过（提交时 post-commit 后台同步）' } else { '已指定 -SkipGraph' }
  Record-Step '1/7' 'GitNexus 代码图谱' 'SKIP' 0 $skipReason
}

# 2. 安全静态门禁（GW-SEC + ast-grep + Semgrep）
if (-not $SkipSecurity) {
  $sw = [System.Diagnostics.Stopwatch]::StartNew()
  $rcGw = Invoke-Logged (Join-Path $reportDir 'gw-sec.log') {
    py -3 quality/security/check_code_security.py
  }
  $secNotes = @()
  if ($rcGw -eq 0) { $secNotes += 'GW-SEC=PASS' } else { $secNotes += "GW-SEC=FAIL($rcGw)"; $script:failed = 1 }

  if ($Mode -eq 'Quick') {
    $codeTargets = $changedFiles | Where-Object { $_ -match '\.(java|js|mjs|ts|vue)$' }
    if ((Get-Command ast-grep -ErrorAction SilentlyContinue) -and $codeTargets.Count -gt 0) {
      $astJson = Join-Path $reportDir 'ast-grep.json'
      $astOut = (& ast-grep scan --config quality/security/ast-grep/sgconfig.yml --json=pretty @codeTargets 2> (Join-Path $reportDir 'ast-grep.err'))
      [System.IO.File]::WriteAllText($astJson, ($astOut -join "`n"), (New-Object System.Text.UTF8Encoding $false))
      $rcAst = Invoke-Logged (Join-Path $reportDir 'ast-grep-gate.log') {
        py -3 quality/security/ast_grep_gate.py --report $astJson
      }
      if ($rcAst -eq 0) { $secNotes += "ast-grep=PASS($($codeTargets.Count)文件)" } else { $secNotes += "ast-grep=FAIL($rcAst)"; $script:failed = 1 }
    } else {
      $secNotes += 'ast-grep=SKIP(Quick无代码改动)'
    }
    $secNotes += 'Semgrep=SKIP(Quick模式)'
  } else {
    if (Get-Command ast-grep -ErrorAction SilentlyContinue) {
      $astJson = Join-Path $reportDir 'ast-grep.json'
      $astOut = (& ast-grep scan --config quality/security/ast-grep/sgconfig.yml --json=pretty 2> (Join-Path $reportDir 'ast-grep.err'))
      [System.IO.File]::WriteAllText($astJson, ($astOut -join "`n"), (New-Object System.Text.UTF8Encoding $false))
      $rcAst = Invoke-Logged (Join-Path $reportDir 'ast-grep-gate.log') {
        py -3 quality/security/ast_grep_gate.py --report $astJson
      }
      if ($rcAst -eq 0) { $secNotes += 'ast-grep=PASS' } else { $secNotes += "ast-grep=FAIL($rcAst)"; $script:failed = 1 }
    } else {
      $secNotes += 'ast-grep=SKIP(未安装)'
    }

    if (Get-Command semgrep -ErrorAction SilentlyContinue) {
      $semJson = Join-Path $reportDir 'semgrep.json'
      semgrep scan --config quality/security/semgrep.yml --metrics=off --json --output $semJson *> (Join-Path $reportDir 'semgrep.log')
      $rcSem = Invoke-Logged (Join-Path $reportDir 'semgrep-gate.log') {
        py -3 quality/security/semgrep_gate.py --report $semJson
      }
      if ($rcSem -eq 0) { $secNotes += 'Semgrep=PASS' } else { $secNotes += "Semgrep=FAIL($rcSem)"; $script:failed = 1 }
    } else {
      $secNotes += 'Semgrep=SKIP(未安装)'
    }
  }

  $sw.Stop()
  $secs = [int][Math]::Round($sw.Elapsed.TotalSeconds)
  $res = if ($rcGw -eq 0 -and ($secNotes -notmatch 'FAIL')) { 'PASS' } else { 'FAIL' }
  Record-Step '2/7' '安全静态门禁' $res $secs ($secNotes -join '; ')
} else {
  Record-Step '2/7' '安全静态门禁' 'SKIP' 0 '已指定 -SkipSecurity'
}

# 3. 后端 Maven (Quick=增量test-compile; Standard=增量test; Full=全量verify)
if (-not $SkipTests) {
  if ($Mode -ne 'Full' -and -not $hasJavaChanges) {
    Record-Step '3/7' 'JUnit + JaCoCo' 'SKIP' 0 "$Mode 模式无 Java/POM 改动"
  } else {
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $mvnLog = Join-Path $reportDir 'maven-verify.log'
    if ($Mode -eq 'Quick') {
      if ($rootPomChanged -or $changedModules.Count -eq 0) {
        $rcMvn = Invoke-Logged $mvnLog { mvn -s .mvn/settings-v2.xml -T 1C -q test-compile }
        $desc = '全量增量 test-compile'
      } else {
        $pl = $changedModules -join ','
        $rcMvn = Invoke-Logged $mvnLog { mvn -s .mvn/settings-v2.xml -T 1C -q test-compile -pl $pl -am }
        $desc = "增量 test-compile ($pl)"
      }
    } elseif ($Mode -eq 'Standard') {
      if ($rootPomChanged -or ($changedModules -contains 'common') -or $changedModules.Count -eq 0) {
        $rcMvn = Invoke-Logged $mvnLog { mvn -s .mvn/settings-v2.xml -T 1C -q test }
        $desc = '并行 mvn test'
      } else {
        $pl = $changedModules -join ','
        $rcMvn = Invoke-Logged $mvnLog { mvn -s .mvn/settings-v2.xml -T 1C -q test -pl $pl -am }
        $desc = "受影响模块 mvn test ($pl)"
      }
    } else {
      $rcMvn = Invoke-Logged $mvnLog { mvn -s .mvn/settings-v2.xml -q verify }
      $desc = '全量 mvn verify'
    }
    $sw.Stop()
    $secs = [int][Math]::Round($sw.Elapsed.TotalSeconds)
    if ($rcMvn -eq 0) {
      Record-Step '3/7' 'JUnit + JaCoCo' 'PASS' $secs "$desc 通过"
    } else {
      $script:failed = 1
      Record-Step '3/7' 'JUnit + JaCoCo' 'FAIL' $secs "$desc 失败，见 maven-verify.log"
    }
  }
} else {
  Record-Step '3/7' 'JUnit + JaCoCo' 'SKIP' 0 '已指定 -SkipTests'
}

# 4. 前端规范检查 (ESLint + Stylelint)
if (-not $SkipFrontend) {
  if ($Mode -eq 'Quick' -and -not $hasFeChanges) {
    Record-Step '4/7' '前端 ESLint + Stylelint' 'SKIP' 0 'Quick 模式无前端/JS 改动'
  } else {
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $rcJs = Invoke-Logged (Join-Path $reportDir 'lint-js.log') { npm run lint:js }
    $rcCss = Invoke-Logged (Join-Path $reportDir 'lint-css.log') { npm run lint:css }
    $sw.Stop()
    $secs = [int][Math]::Round($sw.Elapsed.TotalSeconds)
    if ($rcJs -eq 0 -and $rcCss -eq 0) {
      Record-Step '4/7' '前端 ESLint + Stylelint' 'PASS' $secs 'lint:js + lint:css 通过'
    } else {
      $script:failed = 1
      Record-Step '4/7' '前端 ESLint + Stylelint' 'FAIL' $secs "lint:js=$rcJs, lint:css=$rcCss，见 lint-*.log"
    }
  }
} else {
  Record-Step '4/7' '前端 ESLint + Stylelint' 'SKIP' 0 '已指定 -SkipFrontend'
}

# 5. AI 前端逻辑审查 (vue-review, advisory)
if (-not $SkipVueReview) {
  $hasAiEnv = ($env:AI_GATEWAY_BASE_URL -and $env:AI_GATEWAY_API_KEY) -or (Test-Path (Join-Path $root 'quality/ai/.env.local'))
  if (-not (Test-Path 'quality/ai/vue-review/vue-review.ps1')) {
    Record-Step '5/7' 'vue-review 逻辑审查' 'SKIP' 0 'quality/ai/vue-review/vue-review.ps1 不存在'
  } elseif (-not $hasAiEnv) {
    Record-Step '5/7' 'vue-review 逻辑审查' 'SKIP' 0 '缺少 AI_GATEWAY_BASE_URL / AI_GATEWAY_API_KEY（quality/ai/.env.local）'
  } else {
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $rcVr = Invoke-Logged (Join-Path $reportDir 'vue-review.log') {
      powershell -NoProfile -File quality/ai/vue-review/vue-review.ps1 review
    }
    $sw.Stop()
    $secs = [int][Math]::Round($sw.Elapsed.TotalSeconds)
    if ($rcVr -eq 0) {
      Record-Step '5/7' 'vue-review 逻辑审查' 'PASS' $secs 'advisory 完成，见 vue-review.log'
    } else {
      Record-Step '5/7' 'vue-review 逻辑审查' 'WARN' $secs 'advisory 执行异常，见 vue-review.log'
    }
  }
} else {
  $skipReason = if ($Mode -ne 'Full') { "$Mode 模式跳过" } else { '已指定 -SkipVueReview' }
  Record-Step '5/7' 'vue-review 逻辑审查' 'SKIP' 0 $skipReason
}

# 6. Agent 治理资产校验
if (-not $SkipDesignVerify) {
  if ($Mode -eq 'Quick' -and -not $hasGovChanges) {
    Record-Step '6/7' '治理资产校验' 'SKIP' 0 'Quick 模式无治理资产改动'
  } else {
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $rcVerify = Invoke-Logged (Join-Path $reportDir 'verify-agents.log') {
      py -3 -X utf8 .agent/tools/verify_agents.py
    }
    $sw.Stop()
    $secs = [int][Math]::Round($sw.Elapsed.TotalSeconds)
    if ($rcVerify -eq 0) {
      Record-Step '6/7' '治理资产校验' 'PASS' $secs 'verify_agents.py 全部通过'
    } else {
      $script:failed = 1
      Record-Step '6/7' '治理资产校验' 'FAIL' $secs '见 verify-agents.log'
    }
  }
} else {
  Record-Step '6/7' '治理资产校验' 'SKIP' 0 '已指定 -SkipDesignVerify'
}

# 7. SonarQube 扫描
if (-not $SkipSonar) {
  $hasEnvFile = Test-Path (Join-Path $root '.env.quality.local')
  if (-not $env:SONAR_TOKEN -and -not $hasEnvFile) {
    Record-Step '7/7' 'SonarQube 扫描' 'SKIP' 0 '缺少 SONAR_TOKEN / .env.quality.local'
  } else {
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $rcSonar = Invoke-Logged (Join-Path $reportDir 'sonar-scan.log') {
      powershell -NoProfile -File scripts/sonar-scan.ps1 -SkipTests
    }
    $sw.Stop()
    $secs = [int][Math]::Round($sw.Elapsed.TotalSeconds)
    if ($rcSonar -eq 0) {
      Record-Step '7/7' 'SonarQube 扫描' 'PASS' $secs 'sonar-scan.ps1 完成'
    } else {
      $script:failed = 1
      Record-Step '7/7' 'SonarQube 扫描' 'FAIL' $secs '见 sonar-scan.log'
    }
  }
} else {
  $skipReason = if ($Mode -ne 'Full') { "$Mode 模式跳过" } else { '已指定 -SkipSonar' }
  Record-Step '7/7' 'SonarQube 扫描' 'SKIP' 0 $skipReason
}

$totalSw.Stop()
$totalSecs = [int][Math]::Round($totalSw.Elapsed.TotalSeconds)
$overall = if ($script:failed -eq 0) { '通过（无阻断失败）' } else { '存在阻断失败' }
@(
  ''
  ("总耗时：${totalSecs}s；结果：$overall")
) | Add-Content -LiteralPath $summary -Encoding UTF8

Write-Host "报告：$summary"
exit $script:failed
