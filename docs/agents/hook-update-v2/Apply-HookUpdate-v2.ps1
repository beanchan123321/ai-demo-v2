# Run manually from the repository root; the Agent must not execute this self-protected change.
# v2 update (2026-11-21, ADV-13): extend WRITE_ALLOW with common/ api/ gateway/ after microservice migration.
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../../..')).Path
$updates = @(
    @{ Target = '.codex/hooks/policy_guard.mjs'; Source = 'docs/agents/hook-update-v2/policy_guard.mjs'; Before = 'e02abbfd79e87a2053fa3d5eb3180b0df15d6c0f22a0eac496d6c08f49cfe0e5'; After = '5017d11b8134932c2b2c9f3c3fefb52834f034bdad2fb75180ab6096f3c92905' }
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
Write-Output 'Installed multi-module WRITE_ALLOW policy. Backup:'
Write-Output $backup
