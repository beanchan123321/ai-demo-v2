---
topic: 等保三权分立角色模型
conclusion: 业务员/系统管理员/数据审计员职责定版与鉴权链路（Redis 权限缓存+网关前缀匹配）；init.sql 与运行库 ID 漂移是常态陷阱，关联一律按 code 不硬编码 ID
source: mlps-three-roles.md
last_verified: 2026-10-23
class: mixed
---

## 现状

v1 等保 2.0 三权分立角色已落地（2026-10-23）。角色模型与鉴权链路模式适用于 v2 权限体系设计；ID/账号为 v1 实态。

## 根因

等保要求管理与审计分离：知识库设置与数仓全套归业务员，系统管理员只管纯系统配置（用户/角色/菜单/权限/组织/角色组），审计员只读三类日志+导出。

## 结论

- **鉴权链路**：登录时 sys_user_role → sys_role_menu/sys_role_permission 生成 menuPaths/apiPaths 存 Redis（TokenService），网关按 api_path 前缀匹配→菜单路径兜底→否则拒绝；改角色后需重新登录刷新 Redis 权限缓存。
- **ID 漂移陷阱**：init.sql 基线与远程运行库的角色/菜单 ID 必然漂移（v1：远程 201/202/203 ↔ init 5/6/7）；init.sql 尾部追加段曾与既有段主键冲突，需重编号；dangling 引用运行时无害勿删。**关联一律按 role_code/perm_code，不硬编码权限 ID**（BI 权限 ID 曾被两个文件双重占用导致不可同时执行）。
- 幂等脚本形态：按 code 关联、先删后插可重复执行。

## 复用条件

- v2 设计权限/菜单体系时直接采用 code 关联纪律；做等保测评前核对三权角色覆盖；涉及具体 ID 段以 v2 当前 init 脚本为准。
