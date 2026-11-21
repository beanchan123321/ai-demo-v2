---
topic: 构建环境
conclusion: Maven 镜像负缓存要 -U 强刷；.gitignore 的 memory/ 规则会误伤任意层级的源码目录
source: build-env-gotchas.md
last_verified: 2026-10-24
class: pattern
---

# 构建环境陷阱：镜像负缓存与 .gitignore 误伤

## 现状

两个影响干净构建的环境陷阱（v1 2026-10-23 实测）：

1. 腾讯 Maven 镜像抖动：settings.xml 全局 mirror `tencent-maven`（mirrorOf *）偶发 Connection reset，Maven 把失败写入 `.lastUpdated` 负缓存，后续构建直接报 "Could not find artifact ... in tencent-maven"（构件实际存在）。
2. .gitignore 的 `memory/` 规则（无前导斜杠）匹配任意层级，曾把 `api/ai-agent/src/main/java/.../infrastructure/memory/`（AgentStateStore/ConversationMemory 源码）整体忽略，从未入库。

## 根因

- 镜像负缓存：新发布版本（如 Boot 4.1.2）镜像同步滞后 + 传输被重置，失败结果被缓存，掩盖构件真实存在的事实。
- gitignore 误伤：规则本意是忽略本地运行数据目录，但 `memory/` 不带 `/` 前缀时匹配任意目录层级。

## 结论

- 遇 "Could not find" 先 curl 验证构件在镜像上是否存在（存在=缓存问题），再 `mvn -U` 强制刷新重试 2-3 次。
- .gitignore 写目录规则要明确层级意图：仓库根目录用 `/memory/`，任意层级匹配必须确认不会误伤源码包；干净克隆构建失败先查 .gitignore 是否吞了源码。

## 复用条件

- 任何用国内 Maven 镜像的项目；任何仓库里同时存在"运行时数据目录"与"源码包同名目录"的场景。
- v2 相关性：v2 仓库 2026-11-21 起启用仓库内 `memory/` 目录，.gitignore 与工具白名单须只匹配根级 `/memory/`，避免重蹈覆辙。
