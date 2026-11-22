#Requires -Version 5.1
<#
.SYNOPSIS
  GitNexus 代码图谱封装（ai-demo-v2）。ADV-127 交付物。
.DESCRIPTION
  统一封装 gitnexus CLI：
  - 运行时定位：便携 Node22（D:\data\tools\node22\node.exe，CLI 要求 >=22.18）+ npm 全局入口
    %APPDATA%\npm\node_modules\gitnexus\dist\cli\index.js（与索引 analyzer identity 同源）。
    不走 .gitnexus\run.cjs 自举：其回退 npx 缓存副本与索引身份不一致，触发身份哈希竞态。
  - 进程内 PATH 前置 Git mingw64\bin（修复 FTS 原生库加载）与 npm 全局目录，仅限脚本运行期。
  - analyze 使用 --index-only 纯索引模式（不向 AGENTS.md/CLAUDE.md 注入内容）。
  - detect-changes 按 V1 纪律解析 Changes/Affected processes/Risk level 三行：
    HIGH/CRITICAL/UNKNOWN 退出码 2（需人工确认）；有输出且风险可控退出 0；空输出 WARN 退出 0（索引未建/过期）。
  - 不封装 serve/常驻进程类操作。
.EXAMPLE
  powershell -NoProfile -File scripts/gitnexus.ps1 version
  powershell -NoProfile -File scripts/gitnexus.ps1 analyze [-Force]
  powershell -NoProfile -File scripts/gitnexus.ps1 status
  powershell -NoProfile -File scripts/gitnexus.ps1 detect-changes [-Scope all|staged|unstaged|compare] [-BaseRef main]
  powershell -NoProfile -File scripts/gitnexus.ps1 impact -Symbol Sm4Util [-Direction upstream] [-File <path>] [-Depth 3]
  powershell -NoProfile -File scripts/gitnexus.ps1 context -Symbol Sm4Util [-File <path>] [-Content]
#>
[CmdletBinding()]
param(
  [Parameter(Position = 0, Mandatory = $true)]
  [ValidateSet('version', 'analyze', 'status', 'detect-changes', 'impact', 'context')]
  [string]$Command,
  [string]$Scope = 'all',
  [string]$BaseRef = '',
  [string]$Symbol = '',
  [ValidateSet('upstream', 'downstream')]
  [string]$Direction = 'upstream',
  [string]$File = '',
  [int]$Depth = 0,
  [switch]$Content,
  [switch]$Force
)

$ErrorActionPreference = 'Stop'

# ---- 定位仓库根（脚本位于 scripts/ 下）----
$repoRoot = Split-Path -Parent (Split-Path -Parent $PSCommandPath)
if (-not (Test-Path (Join-Path $repoRoot '.git'))) {
  Write-Error ("repo root resolve failed: " + $repoRoot + " (.git missing)")
  exit 2
}

# ---- 进程内 PATH 前置：Git mingw64（FTS 原生库依赖）+ npm 全局目录 ----
$mingwBin = 'C:\Program Files\Git\mingw64\bin'
$npmBin = Join-Path $env:APPDATA 'npm'
$prependParts = @()
if (Test-Path $mingwBin) { $prependParts += $mingwBin }
if (Test-Path $npmBin) { $prependParts += $npmBin }
if ($prependParts.Count -gt 0) {
  $env:Path = ($prependParts -join ';') + ';' + $env:Path
}

function Resolve-GitNexusInvocation {
  # CLI 要求 Node >=22.18；本机 shim 固定便携 Node22.23.5，系统 node22.14 不可用
  $nodeExe = 'D:\data\tools\node22\node.exe'
  if (-not (Test-Path $nodeExe)) { $nodeExe = 'node' }

  # 优先全局 dist 入口：与索引 analyzer identity 同源，避免 run.cjs 自举回退
  # npx 缓存副本导致的身份哈希竞态（Analyzer identity input changed while being hashed）
  $entryJs = Join-Path $env:APPDATA 'npm\node_modules\gitnexus\dist\cli\index.js'
  if (Test-Path $entryJs) {
    return @{ Exe = $nodeExe; Args = @($entryJs) }
  }

  $shim = Join-Path $env:APPDATA 'npm\gitnexus.cmd'
  if (Test-Path $shim) { return @{ Exe = $shim; Args = @() } }

  $bare = Get-Command gitnexus -ErrorAction SilentlyContinue
  if ($bare) { return @{ Exe = $bare.Source; Args = @() } }

  return $null
}

function Invoke-GitNexus {
  param(
    [Parameter(Mandatory = $true)][string[]]$GitArgs,
    [switch]$Capture,
    [int]$TimeoutSeconds = 0
  )
  $inv = Resolve-GitNexusInvocation
  if (-not $inv) {
    Write-Error 'gitnexus entry not found (check %APPDATA%\npm\node_modules\gitnexus)'
    exit 3
  }
  $allArgs = @($inv.Args) + $GitArgs

  if ($Capture) {
    # PS5.1：ErrorActionPreference=Stop 时 2>&1 会把 stderr 提升为终止错误，需局部降级
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
      $out = & $inv.Exe @allArgs 2>&1
      $code = $LASTEXITCODE
    } finally {
      $ErrorActionPreference = $prevEap
    }
    return @{ Code = $code; Output = @($out) }
  }

  if ($TimeoutSeconds -gt 0) {
    $quoted = $allArgs | ForEach-Object {
      if ("$_" -match '\s') { '"' + $_ + '"' } else { $_ }
    }
    $spArgs = @{
      FilePath        = $inv.Exe
      ArgumentList    = ($quoted -join ' ')
      NoNewWindow     = $true
      PassThru        = $true
      WorkingDirectory = $repoRoot
    }
    $proc = Start-Process @spArgs
    if (-not $proc.WaitForExit($TimeoutSeconds * 1000)) {
      try { $proc.Kill() } catch { }
      Write-Error ("gitnexus timeout killed after " + $TimeoutSeconds + "s: " + ($GitArgs -join ' '))
      exit 124
    }
    if ($null -eq $proc.ExitCode) { exit 1 }
    exit $proc.ExitCode
  }

  & $inv.Exe @allArgs
  exit $LASTEXITCODE
}

switch ($Command) {
  'version' {
    $r = Invoke-GitNexus -GitArgs @('--version') -Capture
    $versionLine = ($r.Output | ForEach-Object { "$_" } | Where-Object { $_ -match '\S' } | Select-Object -First 1)
    if ($versionLine) { Write-Output $versionLine }
    exit $r.Code
  }

  'analyze' {
    # --index-only：纯索引，不写 AGENTS.md/CLAUDE.md/skills（v2 治理资产保护）
    $ga = @('analyze', $repoRoot, '--index-only')
    if ($Force) { $ga += '--force' }
    Invoke-GitNexus -GitArgs $ga -TimeoutSeconds 600
  }

  'status' {
    # 新鲜度检查：up-to-date PASS；否则 WARN（不阻断，对齐 V1 run-all 语义）
    $r = Invoke-GitNexus -GitArgs @('status') -Capture
    $r.Output | ForEach-Object { Write-Output $_ }
    if ($r.Code -ne 0) {
      Write-Warning 'status execution failed (see output above)'
      exit $r.Code
    }
    $joined = ($r.Output | ForEach-Object { "$_" }) -join [Environment]::NewLine
    if ($joined -match 'up-to-date') {
      Write-Output '[PASS] index up-to-date'
      exit 0
    }
    Write-Warning 'index may be stale: powershell -NoProfile -File scripts/gitnexus.ps1 analyze'
    exit 0
  }

  'detect-changes' {
    $ga = @('detect-changes', '--scope', $Scope)
    if ($Scope -eq 'compare') {
      if (-not $BaseRef) {
        Write-Error 'compare scope requires -BaseRef (branch/commit)'
        exit 2
      }
      $ga += @('--base-ref', $BaseRef)
    }
    $r = Invoke-GitNexus -GitArgs $ga -Capture
    $r.Output | ForEach-Object { Write-Output $_ }

    $lines = @($r.Output | ForEach-Object { "$_" })
    $changes = $lines | Where-Object { $_ -match '^Changes:' } | Select-Object -First 1
    $processes = $lines | Where-Object { $_ -match '^Affected processes:' } | Select-Object -First 1
    $risk = $lines | Where-Object { $_ -match '^Risk level:' } | Select-Object -First 1

    if (-not $changes -and -not $processes -and -not $risk) {
      Write-Warning 'graph query returned nothing (index missing or stale): powershell -NoProfile -File scripts/gitnexus.ps1 analyze'
      exit 0
    }

    $riskValue = ''
    if ($risk) { $riskValue = ($risk -replace '^Risk level:\s*', '').Trim().ToUpper() }
    switch -Regex ($riskValue) {
      '^(HIGH|CRITICAL|UNKNOWN)' {
        Write-Warning ("risk level requires manual confirmation: " + $riskValue + " (HIGH/CRITICAL: no direct code change; UNKNOWN: treat as unresolved, do text review)")
        exit 2
      }
      default { exit $r.Code }
    }
  }

  'impact' {
    if (-not $Symbol) {
      Write-Error 'impact requires -Symbol'
      exit 2
    }
    $ga = @('impact', $Symbol, '--direction', $Direction)
    if ($File) { $ga += @('--file', $File) }
    if ($Depth -gt 0) { $ga += @('--depth', "$Depth") }
    Invoke-GitNexus -GitArgs $ga
  }

  'context' {
    if (-not $Symbol) {
      Write-Error 'context requires -Symbol'
      exit 2
    }
    $ga = @('context', $Symbol)
    if ($File) { $ga += @('--file', $File) }
    if ($Content) { $ga += '--content' }
    Invoke-GitNexus -GitArgs $ga
  }
}
