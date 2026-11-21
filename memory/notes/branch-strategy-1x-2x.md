---
topic: 分支策略
conclusion: 双线分支合并方向单向（发布线→开发线），架构绑定分支，反向合并必须用户确认
source: branch-strategy-1x-2x.md
last_verified: 2026-10-26
class: mixed
---

# v1 双线分支策略（1.0 发布线 / 2.0 微前端线）

## 现状

v1 用户明确规定（2026-10-25，10-26 再次确认）的双线分支策略：

- **master = 1.0**：发布版本线，前端是单体应用（ai-admin 单体 SPA，无微应用）。
- **change-mini-app = 2.0**：下一代开发线，微前端体系（micro-admin + api/micro-app-manager）只存在于这个分支（提交 6f1abc0"微应用开发"）。
- **合并方向只能 master → change-mini-app**（把 1.0 修复同步进 2.0），**禁止把 change-mini-app 合入 master**（2.0 功能不能泄漏进 1.0）。
- 微应用与分支绑定：只有 change-mini-app 用 micro-admin/micro-app 架构；master 前端需求一律改 ai-admin 单体。master 工作区磁盘上的 micro-admin/ 目录只是 2.0 构建残留，与 master 前端架构无关。

## 根因

2.0 微前端是未发布的大版本，1.0 还要在 master 上独立维护发布；混线会导致 1.0 带上未验收的 2.0 功能。

## 结论

- 在 change-mini-app 上开发 2.0 功能；master 有新提交时在 change-mini-app 上 `git merge master` 同步。
- 任何"把开发线合回发布线"的请求都要先跟用户确认——默认不做。
- AGENTS.md 里"main 分支即发布分支"的说法已过时（v1 语境）。
- **本地排除文件是仓库级、跨分支生效的**：v1 曾用 `.git/info/exclude` 排除 master 工作区的 micro-admin 构建残留（含真实 SM4 密钥的 .env.local，不可删除），副作用是在 2.0 分支上 micro-admin/ 下**新建**的未跟踪文件不进 git status，需 `git add -f` 或临时注释 exclude（最后验证 2026-10-26）。

## 复用条件

- 双线维护（稳定发布线 + 大版本开发线）的仓库分支治理；架构与分支绑定的约定要写进 AGENTS.md 防漂移。
- v2 现状：v2 已独立成库（ai-demo-v2，main 单线），此双线策略仅适用于 v1 仓库语境。
