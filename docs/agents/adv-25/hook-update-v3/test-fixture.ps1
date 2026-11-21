#!/usr/bin/env pwsh
# ADV-25 候选 Hook 隔离 fixture 测试：临时目录伪造仓库根（.git + .codex/hooks），
# 注入事件 JSON 断言 allow/deny；不触碰真实 .codex/hooks。
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../../..')).Path
$candidate = Join-Path $repo 'docs/agents/adv-25/hook-update-v3/policy_guard.mjs'
$fixture = Join-Path ([System.IO.Path]::GetTempPath()) ('hookfix-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path (Join-Path $fixture ".codex/hooks") -Force | Out-Null
New-Item -ItemType Directory -Path (Join-Path $fixture ".git") -Force | Out-Null
New-Item -ItemType Directory -Path (Join-Path $fixture ".agents/tools") -Force | Out-Null
Copy-Item -LiteralPath $candidate -Destination (Join-Path $fixture '.codex/hooks/policy_guard.mjs')
Copy-Item -LiteralPath (Join-Path $repo '.agents/tools/git_authorization.mjs') -Destination (Join-Path $fixture '.agents/tools/git_authorization.mjs')

function Invoke-Hook($toolName, $toolInput) {
  $event = @{ tool_name = $toolName; tool_input = $toolInput; cwd = $fixture; session_id = "fixture-session" } | ConvertTo-Json -Depth 5 -Compress
  $output = $event | & node (Join-Path $fixture ".codex/hooks/policy_guard.mjs") 2>&1
  return ($output | Out-String)
}

$nl = [string][char]10
$patchMemory = "*** Begin Patch" + $nl + "*** Add File: memory/notes/demo.md" + $nl + "+demo" + $nl + "*** End Patch"
$patchPom = "*** Begin Patch" + $nl + "*** Update File: pom.xml" + $nl + "@@" + $nl + "*** End Patch"
$patchEnv = "*** Begin Patch" + $nl + "*** Add File: .env" + $nl + "+SECRET=1" + $nl + "*** End Patch"
$patchUnknown = "*** Begin Patch" + $nl + "*** Add File: unknown/foo.txt" + $nl + "+x" + $nl + "*** End Patch"

$cases = @(
  @{ name = "memory/notes 放行"; expectDeny = $false; actual = (Invoke-Hook "apply_patch" @{ command = $patchMemory }) },
  @{ name = "pom.xml 放行（原有域）"; expectDeny = $false; actual = (Invoke-Hook "apply_patch" @{ command = $patchPom }) },
  @{ name = ".env 拒绝（HUMAN_ONLY）"; expectDeny = $true; actual = (Invoke-Hook "apply_patch" @{ command = $patchEnv }) },
  @{ name = "未知路径拒绝"; expectDeny = $true; actual = (Invoke-Hook "apply_patch" @{ command = $patchUnknown }) },
  @{ name = "git status 只读放行"; expectDeny = $false; actual = (Invoke-Hook "Bash" @{ command = "git status" }) },
  @{ name = "git push 拒绝"; expectDeny = $true; actual = (Invoke-Hook "Bash" @{ command = "git push origin main" }) }
)

$failed = 0
foreach ($case in $cases) {
  $denied = ($case.actual -match 'permissionDecision"\s*:\s*"deny')
  $ok = if ($case.expectDeny) { $denied } else { -not $denied }
  if ($ok) { Write-Output ("[PASS] " + $case.name) } else { $failed += 1; Write-Output ("[FAIL] " + $case.name); Write-Output ("  actual: " + $case.actual.Trim()) }
}

Remove-Item -LiteralPath $fixture -Recurse -Force
if ($failed -gt 0) { throw ("fixture 失败 " + $failed + " 项") }
Write-Output 'fixture 全部通过。'
