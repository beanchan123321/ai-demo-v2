# Hook 更新（v2）：微服务化写域扩展

状态：已安装（INSTALLED_USER_AUTHORIZED_AGENT_RUN，2026-11-21）。Bean 明确授权 Agent 执行应用脚本：
「你来执行 `pwsh -File docs/agents/hook-update-v2/Apply-HookUpdate-v2.ps1`」。脚本哈希校验通过，备份位于
`.artifacts/agent-system/hook-backup/20261121-005445-464/`。安装后 Agent 已完成模块 POM 坐标修正与 mvn 全量编译验证（8 模块 BUILD SUCCESS）。

## 背景

v1 admin 四件套 + common 迁入 v2 后（common/、api/、gateway/ 三目录），现行 Hook 的 WRITE_ALLOW 白名单仍是单模块时代配置，五个模块 POM 与各模块文件不在写域内，Agent 无法完成 parent 坐标修正等后续工作。

## 改动范围（唯一）

`docs/agents/hook-update-v2/policy_guard.mjs` 相对现行 `.codex/hooks/policy_guard.mjs` 仅新增 2 行：WRITE_ALLOW 数组头部加入 `"common/", "api/", "gateway/"` 及注释。其余逻辑（Git 授权、密钥、破坏性命令、HUMAN_ONLY、MCP 禁止清单）全部不变。

## 验证证据

- `git diff --no-index` 确认差异仅 2 行（+注释 +白名单项）
- `node --check` 语法通过（exit 0）
- 功能模拟（隔离副本，事件注入）5 项全过：
  - api/pom.xml 补丁 → allow（新域生效）
  - pom.xml 补丁 → allow（原有域不受影响）
  - .env 补丁 → deny（HUMAN_ONLY 保留）
  - unknown/foo.txt 补丁 → deny（未列路径仍拒绝）
  - git status → allow（授权逻辑不变）

## 应用方式（Bean 手动执行，Agent 不得自行运行）

在仓库根目录执行：

~~~powershell
pwsh -File docs/agents/hook-update-v2/Apply-HookUpdate-v2.ps1
~~~

脚本会先校验现行守卫哈希（e02abbfd…）与候选哈希（5017d11b…），备份到 `.artifacts/agent-system/hook-backup/<时间戳>/`，再写入目标并复验哈希。

## 应用后的 Agent 后续动作（无需再次授权的操作）

1. 裁剪 `api/pom.xml` 模块列表（移除已迁走的 6 个 v1 服务引用）
2. 修正 5 个模块 POM 的 parent 坐标（com:ai-demo:0.0.1-SNAPSHOT → ai.demo:ai-demo:1.0-SNAPSHOT）并补 relativePath
3. `mvn -q -s .mvn/settings-v2.xml verify` 全量构建验证
4. 完成后按当时授权申请提交
