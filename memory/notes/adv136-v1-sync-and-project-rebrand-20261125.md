# ADV-136 · V1 数据迁移与系统配置项目化（2026-11-25）

## 背景
data_warehouse 清空后同步 V1 数据，随后完成系统配置项目化、外观文案、微服务管理菜单修复与 V1 注释清理，全部冒烟通过并推送 origin/main（45465af / 24479fa / f9512be）。

## 关键经验
- **数据仓清空流程**：停 ai-v2-data-warehouse → mysqldump 备份到 .artifacts → SET FOREIGN_KEY_CHECKS=0 后逐表 TRUNCATE 14 张 → 重启。备份落到 .artifacts/adv-warehouse-clear/，完整数据 2.7MB。
- **V1→V2 迁移**：V1 mysql 容器 ai-mysql（密码 s0B3I6ue9JBjMbRTzOLq9a!）、V2 为 ai-v2-mysql（root 密码 Ub0VHffol5KhNVrdAHsPkhN2）。data_warehouse 全量导入用 --ignore-table 排除 sys_scheduler_job_slot；monitor_db 合并到 sys_user 库 monitor_* 表用 --complete-insert；sys_user V2 是等保收敛成果不覆盖。
- **perm_type 根因**：sys_permission.perm_type=1 是 API 权限、0 才是页面菜单。菜单树 SQL selectMenuIdsByUserId 只认 perm_type=0。06-micro-app.sql 中 micro:view 曾错标 2 导致菜单缺失。
- **sys_config 超长行替换**：mysqldump 单行 INSERT 用 apply_patch 匹配失败，改用 PowerShell [IO.File]::ReadAllText/WriteAllText + String.Replace（UTF8 无 BOM）。
- **外观默认皮肤**：SKINS 数组顺序决定 UI 顺序，DEFAULT_SKIN_ID='ocean-blue'；原 national-green 改名「企业绿」保留。皮肤文件只在 styles/skins/*.scss。
- **文案改动检查**：摘要声称已落盘的文件可能实际不存在（上批断电），必须 rg 验证，不能只信摘要。
- **gitignore 漏项**：.tmp-shots/ 冒烟目录含登录态，必须 gitignore；本次已补并从仓库移除。

## 关联
- ONES: ADV-136（已完成）
- 提交：45465af、24479fa、f9512be
