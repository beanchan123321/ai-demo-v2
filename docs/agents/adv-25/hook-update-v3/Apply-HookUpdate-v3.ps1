# ADV-25 Hook update v3: add memory/ to WRITE_ALLOW (cross-AI-tool shared memory).
# 契约（Notion 7.4 变更流程修订版，ADV-25-P1 提案）：
#   用户明确同意后，主控先记录策略授权（.artifacts/agent-system/policy-authorization.json），
#   再由 Agent 执行本脚本；脚本自行校验 授权记录 + 现行哈希 + 候选哈希，全部通过才写入并备份。
#   人工仅保留 /hooks 重新 trust（Codex CLI 机制要求）。
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../../..')).Path

# --- 1. 策略授权记录校验（模式沿用 git_authorization.mjs：真实用户原话 + 范围 + 有效期）---
$authPath = Join-Path $repo '.artifacts/agent-system/policy-authorization.json'
if (-not (Test-Path -LiteralPath $authPath)) { throw '缺少策略授权记录 .artifacts/agent-system/policy-authorization.json；先记录用户同意原话再执行。' }
$auth = Get-Content -LiteralPath $authPath -Raw | ConvertFrom-Json
if ($auth.status -ne 'APPROVED') { throw '授权记录状态不是 APPROVED。' }
if ($auth.approved_by -ne 'Bean') { throw 'approved_by 不是 Bean。' }
if (-not $auth.source_quotes -or @($auth.source_quotes).Count -eq 0) { throw '缺少用户真实原话（source_quotes）。' }
if (@($auth.scope) -notcontains 'hook-write') { throw '授权 scope 不含 hook-write。' }
if ($auth.target -ne '.codex/hooks/policy_guard.mjs') { throw '授权 target 与本脚本修订目标不一致。' }
if ($auth.expires_at -and ([datetime]::Parse($auth.expires_at) -lt (Get-Date))) { throw '策略授权已过期。' }

# --- 2. 哈希基线校验（现行未被动过、候选未被改动过）---
$target = Join-Path $repo '.codex/hooks/policy_guard.mjs'
$source = Join-Path $repo 'docs/agents/adv-25/hook-update-v3/policy_guard.mjs'
$before = '5017d11b8134932c2b2c9f3c3fefb52834f034bdad2fb75180ab6096f3c92905'
$after  = '445f9dbb2e2ca552037f3b25bc430537488a38aae737f91306f20a776c14f97a'
$authHashOk = $true
if ($auth.candidate_sha256) { $authHashOk = ($auth.candidate_sha256.ToLower() -eq $after) }
if (-not $authHashOk) { throw '授权记录的 candidate_sha256 与候选文件不一致。' }
if ((Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash.ToLowerInvariant() -ne $before) { throw '现行 Hook 已变化，先复核再重新出包。' }
if ((Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash.ToLowerInvariant() -ne $after) { throw '候选文件已变化，重新核验后再执行。' }

# --- 3. 备份 + 写入 + 复验 ---
$backup = Join-Path $repo ('.artifacts/agent-system/hook-backup/' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
New-Item -ItemType Directory -Path $backup -Force | Out-Null
Copy-Item -LiteralPath $target -Destination (Join-Path $backup 'policy_guard.mjs') -ErrorAction Stop
[System.IO.File]::WriteAllBytes($target, [System.IO.File]::ReadAllBytes($source))
$installed = (Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash.ToLowerInvariant()
if ($installed -ne $after) { throw ('安装后哈希不匹配，请立即从备份恢复: ' + $backup) }
Write-Output ('policy_guard.mjs 已更新（memory/ 白名单生效），授权来源: ' + (@($auth.source_quotes) -join ' | '))
Write-Output ('备份位置: ' + $backup)
