# Run manually from the repository root; the Agent must not execute this self-protected change.
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../..')).Path
$updates = @(
    @{ Target = '.codex/hooks/policy_guard.mjs'; Source = 'docs/agents/hook-update/policy_guard.mjs'; Before = '6b757cc3099f1e9cbbbe738a13a4f2ee5613f8e504d66540353ae98187f1c53a'; After = '8aa55d10e70bc6412614174a4c7746abc40abdfb09b308f7890ddcbfd110e568' },
    @{ Target = '.codex/hooks.json'; Source = 'docs/agents/hook-update/hooks.json'; Before = '71bb1dd565bc682203d85dc3089e561f0613dc7d27e42ac072fcb05bdebcfe65'; After = '1413723e7c8d8d969cf8f2e11e903a095fa615a01bf3694decc0db952c96ae12' }
)
foreach ($update in $updates) {
    $targetPath = Join-Path $repo $update.Target
    $sourcePath = Join-Path $repo $update.Source
    if ((Get-FileHash -LiteralPath $targetPath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $update.Before) { throw ('Current Hook changed; review before applying: ' + $update.Target) }
    if ((Get-FileHash -LiteralPath $sourcePath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $update.After) { throw ('Candidate changed; verify before applying: ' + $update.Source) }
}
$backup = Join-Path $repo ('.artifacts/agent-system/hook-backup/' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
New-Item -ItemType Directory -Path $backup | Out-Null
foreach ($update in $updates) {
    $targetPath = Join-Path $repo $update.Target
    $sourcePath = Join-Path $repo $update.Source
    Copy-Item -LiteralPath $targetPath -Destination (Join-Path $backup ($update.Target.Replace('/', '_'))) -ErrorAction Stop
    [System.IO.File]::WriteAllBytes($targetPath, [System.IO.File]::ReadAllBytes($sourcePath))
    if ((Get-FileHash -LiteralPath $targetPath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $update.After) { throw ('Installed Hook hash mismatch: ' + $update.Target) }
}
Write-Output 'Installed scoped user-authorized local Git policy. Backup:'
Write-Output $backup
