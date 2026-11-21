---
topic: 权限↔按钮映射与 403 弹窗治理
conclusion: 权限数据有三处真相（运行库/init.sql/前端）必须靠流程对齐；403 刷屏根因是前端发了后端必拒的请求，治理=前端按权限门控且必须带菜单兜底
source: perm-button-mapping.md
last_verified: 2026-10-25
class: mixed
---

## 现状

v1 权限链路修复与 403 弹窗治理（2026-10-23 修复、10-25 治理，29 环境验证）。链路模式对 v2 直接适用；远程库操作记录属环境实态。

## 根因

- 权限三处真相漂移（运行库/init.sql/前端引用码）导致按钮消失/裸奔/403；会议模块 api_path 全是匹配器不认识的格式时全靠 menuPaths contains 兜底（粗粒度）。
- 403 弹窗三层根因全部是「前端发了后端必拒的请求」：request.js 对 HTTP 403 无条件 ElMessage.error、axios 拦截器先于调用方 catch → 组件层无法抑制；强制改密期/无监控权限角色仍在轮询 monitor 接口、无 BI 权限角色仍拉 panel/home。

## 结论

- **链路事实**：登录 → TokenService（status=1&deleted=0）→ Redis auth:permissions:{userId} → 前端 hasPermission()；无超管旁路；API 级鉴权在网关 AuthFilter → admin-auth checkPermission（apiPaths 前缀/Ant/METHOD: 前缀 → menuPaths 兜底）。
- **checkPermission 增强**：支持 METHOD:/path 按方法细粒度 + Ant ** 通配符；网关 check body 带 method（新旧双向兼容）；改匹配逻辑必须跑 AuthServiceTest。
- **前端门控**（hasApiAccess）：与后端 checkPermission 同口径（apiPath 精确/前缀 + menuPaths 取 /api/ 首段 contains 兜底；METHOD:/Ant 保守按无权限）。**坑：面板类接口 admin 也没有直接前缀，靠菜单首段兜底——前端门控必须带菜单兜底否则误伤 admin 驾驶舱（实测踩过）**。
- **数据修复纪律**：JDBC 写中文必须 characterEncoding=UTF-8；数据库写事务**必须显式 commit**（连接关闭静默回滚）；权限修复按 perm_code 关联不硬编码 ID。
- 新增模块流程：运行库加菜单+权限+role 授权 → 前端 v-if → init.sql 合并段追加并校验（python 解析防 CR/引号坑）。

## 复用条件

- v2 权限体系设计直接采用同口径前端门控+code 关联纪律；403 治理清单适用于任何后端加白名单改动时同步检查前端轮询点。
