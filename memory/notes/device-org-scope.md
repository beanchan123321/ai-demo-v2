---
topic: 业务约定
conclusion: 设备组织过滤靠前端展开 orgIds、分页参数是 page/size、跨库组织表真名是 sys_user.sys_dept
source: device-org-scope.md
last_verified: 2026-10-22
class: mixed
---

# 设备管理组织过滤与分页/序列化陷阱

## 现状

v1 设备管理平台（/device/management）的组织范围过滤实现（2026-10-22）：

- 平台表 dm_platform_mcu、MCU 表 dm_mcu_info 已有 org_id 列（DDL+反写脚本 add-device-org-id.sql）。
- **过滤约定**：前端 el-select 传 orgScope=SELF/SELF_AND_CHILDREN，前端用 /admin/dept/tree 自己展开成 orgIds（逗号分隔字符串）传后端，Controller parseOrgIds 解析进 MyBatis foreach IN。**后端不做单位展开**（device-management 不读部门表，ai_user 跨库权限反写除外）。
- 当前登录用户的单位：LoginVO 不含 departmentId，前端要 getUserById 取 SysUserVO.departmentId；部门树 ID 是雪花 Long，Jackson 全局 Long→String，前端一律按字符串处理。
- 历史反写：DeviceOrgBackfillRunner（ApplicationRunner）启动时按 org_name 精确匹配跨库回填 org_id（仅 NULL，幂等）。

## 根因

分页参数名错位（page/size vs pageNum/pageSize）会静默只返回前 10 条；admin-api 与 device-management 的 Jackson 配置不一致（前者 Long→字符串，后者 Long→数字）导致前端拿到的 ID 类型不统一；组织表真名与仓库过时脚本不一致。

## 结论

- device-management 分页接口绑定 `page`/`size`（非 pageNum/pageSize）；新增设备类分页参数先核对 Controller @RequestParam 名。
- 前端拿设备 orgId/orgIds 拼组织树/下拉时必须 String() 归一，否则 el-tree-select 回显原始数字。
- **组织表真名是 sys_user.sys_dept**（id/parent_id/name/deleted）；仓库 mysql/init/add-department.sql 建的 sys_department 是过时脚本，线上根本没建；跨库反写/查询一律用 sys_dept。
- MCU 编辑/新增表单必须回填 isSsl=0（曾因发 null 报 Column 'is_ssl' cannot be null，前后端都已兜底）。
- **IAB 自动化浏览器 rAF 冻结**：内嵌浏览器 requestAnimationFrame 不触发（visibilityState 却是 visible），Vue 过渡动画走不完——ElMessage 不消失、dialog"关不上"是自动化环境假象，判定功能成败看网关 ACCESS 日志 + DB。

## 复用条件

- 多模块 Jackson 序列化不一致 + 跨库组织数据的任何项目；IAB/内嵌浏览器自动化测试。v1 特定：表名、脚本路径绑定当时环境（最后验证 2026-10-22）。
