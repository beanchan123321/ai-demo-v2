<#
.SYNOPSIS
  安装 / 卸载 Phase 0 Jira 前置门禁的 Git pre-commit Hook（ADV-157）。

.DESCRIPTION
  在 .git/hooks/pre-commit 写入受管区块，调用 .codex/hooks/phase0_guard.mjs --git。
  - 已存在受管区块时原地更新，不重复追加；
  - 已存在其它 pre-commit 时默认中止；-Force 会先备份再保留原逻辑串联执行；
  - -Uninstall 只移除受管区块，若文件因此为空则删除该 pre-commit。
  已存在的 .git/hooks/post-commit（GitNexus 索引）不受影响。

.EXAMPLE
  powershell -NoProfile -ExecutionPolicy Bypass -File .agent/tools/install_phase0_hook.ps1

.EXAMPLE
  powershell -NoProfile -ExecutionPolicy Bypass -File .agent/tools/install_phase0_hook.ps1 -Uninstall
#>
[CmdletBinding()]
param(
    [switch]$Uninstall,
    [switch]$Force
)

$ErrorActionPreference = 'Stop'

$root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
$gitPath = Join-Path $root '.git'
if (-not (Test-Path -LiteralPath $gitPath -PathType Container)) {
    throw "未找到 $gitPath；本脚本仅支持普通 git checkout，linked worktree 请手工安装。"
}

$hookPath = Join-Path $gitPath 'hooks\pre-commit'
$guardPath = Join-Path $root '.codex\hooks\phase0_guard.mjs'
if (-not (Test-Path -LiteralPath $guardPath -PathType Leaf)) {
    throw "缺少守卫脚本：$guardPath"
}

$startMarker = '# phase0-guard:start'
$endMarker = '# phase0-guard:end'
$pattern = '(?ms)^# phase0-guard:start.*?^# phase0-guard:end[ \t]*\r?\n?'

$block = @'
#!/bin/sh
# phase0-guard:start — managed by .agent/tools/install_phase0_hook.ps1 (ADV-157)
# 业务写域提交前必须存在覆盖目标的 phase0 任务包（Jira 或 LOCAL 兜底）。
if ! command -v node >/dev/null 2>&1; then
  echo "phase0-guard: node not found; refusing commit. Install Node.js or run install_phase0_hook.ps1 -Uninstall." >&2
  exit 1
fi
node "$(git rev-parse --show-toplevel)/.codex/hooks/phase0_guard.mjs" --git || exit 1
# phase0-guard:end
'@

function Write-Hook([string]$content) {
    $normalized = ($content -replace "`r`n", "`n").TrimEnd() + "`n"
    $encoding = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($hookPath, $normalized, $encoding)
}

$exists = Test-Path -LiteralPath $hookPath -PathType Leaf
$existing = if ($exists) { Get-Content -LiteralPath $hookPath -Raw -Encoding UTF8 } else { '' }
$managed = $existing -match [regex]::Escape($startMarker)

if ($Uninstall) {
    if (-not $exists) {
        [pscustomobject]@{ status = 'PASS'; action = 'noop'; hook = $hookPath; detail = 'pre-commit 不存在' } | ConvertTo-Json
        exit 0
    }
    if (-not $managed) {
        [pscustomobject]@{ status = 'BLOCKED'; action = 'noop'; hook = $hookPath; detail = 'pre-commit 不含 phase0-guard 受管区块，未改动' } | ConvertTo-Json
        exit 1
    }
    $remaining = [regex]::Replace($existing, $pattern, '')
    $meaningful = ($remaining -replace "`r`n", "`n").Trim()
    if (-not $meaningful -or $meaningful -eq '#!/bin/sh') {
        Remove-Item -LiteralPath $hookPath -Force
        [pscustomobject]@{ status = 'PASS'; action = 'removed'; hook = $hookPath } | ConvertTo-Json
    } else {
        Write-Hook $remaining
        [pscustomobject]@{ status = 'PASS'; action = 'uninstalled'; hook = $hookPath; detail = '保留原有 pre-commit 逻辑' } | ConvertTo-Json
    }
    exit 0
}

if ($exists -and -not $managed) {
    if (-not $Force) {
        [pscustomobject]@{
            status = 'BLOCKED'
            action = 'noop'
            hook = $hookPath
            detail = '已存在非受管 pre-commit；确认串联执行后加 -Force 重试（会先备份原文件）'
        } | ConvertTo-Json
        exit 1
    }
    $backup = "$hookPath.bak-" + (Get-Date -Format 'yyyyMMddHHmmss')
    Copy-Item -LiteralPath $hookPath -Destination $backup
    $body = ($existing -replace "`r`n", "`n")
    if ($body -match '^(?s)#!/bin/sh\s*\n') { $body = $body -replace '^(?s)#!/bin/sh\s*\n', '' }
    Write-Hook ($block + "`n" + $body)
    [pscustomobject]@{ status = 'PASS'; action = 'installed'; hook = $hookPath; backup = $backup; detail = '保留原 pre-commit 逻辑并串联执行' } | ConvertTo-Json
    exit 0
}

if ($managed) {
    $evaluator = [System.Text.RegularExpressions.MatchEvaluator] { param($match) $block + "`n" }
    Write-Hook ([regex]::Replace($existing, $pattern, $evaluator))
    [pscustomobject]@{ status = 'PASS'; action = 'updated'; hook = $hookPath } | ConvertTo-Json
    exit 0
}

Write-Hook $block
[pscustomobject]@{ status = 'PASS'; action = 'installed'; hook = $hookPath } | ConvertTo-Json
exit 0
