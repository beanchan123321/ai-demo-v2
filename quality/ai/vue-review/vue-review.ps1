#Requires -Version 5.1
<#
.SYNOPSIS
  vue-review Windows 入口薄封装（ADV-127）。
.DESCRIPTION
  逻辑在 review.mjs（Node ESM），本脚本只做参数转发与输出目录时间戳。
  产物落 vue-review/out/<ts>/（gitignored）。
.EXAMPLE
  powershell -NoProfile -File vue-review.ps1 review [-Req <需求md>] [-Limit 5]
  powershell -NoProfile -File vue-review.ps1 gen-tests [-Findings <file>] [-MinConf 0.55]
#>
[CmdletBinding()]
param(
  [Parameter(Position = 0, Mandatory = $true)]
  [ValidateSet('review', 'gen-tests')]
  [string]$Mode,
  [string]$Req = '',
  [int]$Limit = 0,
  [string]$Findings = '',
  [double]$MinConf = 0.55
)

$ErrorActionPreference = 'Stop'
$dir = Split-Path -Parent $PSCommandPath

if ($Mode -eq 'review') {
  $ts = Get-Date -Format 'yyyyMMdd-HHmmss'
  $out = Join-Path $dir ('out/' + $ts)
  New-Item -ItemType Directory -Force -Path $out | Out-Null
  $argv = @((Join-Path $dir 'review.mjs'), 'review', '--out', $out)
  if ($Req) { $argv += @('--req', $Req) }
  if ($Limit -gt 0) { $argv += @('--limit', "$Limit") }
  & node @argv
  $rc = $LASTEXITCODE
  if ($rc -eq 0) { Write-Output ('[vue-review] 暂存产物：' + $out + '（findings.json / report.md / meta.json）') }
  exit $rc
}

if ($Mode -eq 'gen-tests') {
  $argv = @((Join-Path $dir 'review.mjs'), 'gen-tests')
  if ($Findings) { $argv += @('--findings', $Findings) }
  $argv += @('--min-conf', "$MinConf")
  & node @argv
  exit $LASTEXITCODE
}

