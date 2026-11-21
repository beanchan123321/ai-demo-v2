---
topic: BI性能
conclusion: BI/物化表的坑集中在四处：schema 位置对齐、连接池配置、公开页身份上下文、SM4 时代响应瘦身
source: bi-materialized-doris-traps.md
last_verified: 2026-10-26
class: mixed
---

# BI 大屏与 Doris 物化表陷阱总集（v1）

## 现状

v1 BI 数据仓库（Doris + 物化表 + SM4 全加密）的实测陷阱集，2026-10-20 ~ 10-26 多轮排查结论：

- **图表查询格式**：`POST /api/bi/chart/data` 的 yAxis 会被强制聚合成 COUNT 且别名 f0/f1——取指标原始值必须把指标字段（groupType=q）放进 xAxis。19 位雪花 ID 在 JSON body 里必须字符串传。
- **物化表 schema 错位**：`synchronizeTableSchema` 的 ADD COLUMN 不带 AFTER → 新列追加表尾，而刷新是按位置 INSERT SELECT → 新列加中间位置数据整体错位。改物化表流程：GET config/get → 改 refreshSql → POST config/update（自动 schema+字段同步）→ POST refresh/{tableName}；**新增列必须放 SELECT 末尾**；patch 脚本必须幂等（重复 patch 会二次插 JOIN 报 Not unique table/alias）。
- **网关语义**：401=token 缺失/无效；**403=admin-auth checkPermission 路径权限拒绝**（角色缺 api_path），不是 token 过期。
- **sql/db 型数据集**：chart/data 完全忽略聚合轴（sql 路径包一层 `SELECT * FROM (sql) WHERE customFilter`），传聚合轴静默退化为全列原始行；真实总数走 preview 接口（服务端 COUNT 包裹子查询，两型都准）。
- **会议月看板性能（10-26 治理闭环）**：SM4 全加密时代大响应真瓶颈=网关加密（10MB≈12-14s）+浏览器解密（~5s/MB），Doris/warehouse 不慢。治本三件套：月看板瘦身响应（预计算 orgNames，不下发 rooms，20.2MB→556KB）、新增 day-detail 端点（按天取全量）、**DorisProvider 连接池修复**——每个查询都 DriverManager 新建 JDBC 连接（数据源配置 JSON 无 datasourceId 键 + 建池调错 Provider）被 docker DNS 抖动放大成 15-30s 尖刺；修法=injectDatasourceId 两处注入 + acquireConnection 改 dsId!=null 即走 Druid 池 + connectTimeout/socketTimeout 兜底。
- **公开分享页**：数据集 SQL 带 CURRENT_USER_* 系统注入参数时公开页必 500（无用户身份）；正解=分享链接自带创建人上下文快照（bi_panel_link.context_snapshot 存 CURRENT_USER_ID/NAME/DEPT/DEPT_AND_CHILDREN 四参数），公开查数以受信 userContext 传入；**旧链接（快照为空）必须在分享对话框重存一次补快照**（token 轮换旧 URL 失效，设计如此）；同一看板部分图表有数据部分空白=各图表数据集不同。大屏媒体组件公开页无数据通道，渲染占位。
- **面板过滤只编辑器生效**（10-23 确诊 + 方案A修复）：过滤机制原本只在 Editor.vue，ViewPanel 零实现 → 查看页全量；修复=共享 panelFilterUtils.js + open 端点 /view/{linkId}/filters + ViewPanel 挂载前 loadViewFilters 并透传 customFilter；PanelCanvasRenderer（首页驾驶舱）仍未覆盖。
- **Doris JDBC Catalog**：跨源查 MySQL 用 CREATE CATALOG ... jdbc_url；坑=driver_url 必须 file:// URI；connector jar 要 docker cp 到 FE **和** BE 的 /opt/apache-doris/jdbc_drivers/（容器 recreate 后丢失需重放）。
- **部署**：jar scp 落点必须是 /opt/ai-demo/api/<svc>/target/（Dockerfile COPY 相对路径），传根目录会"假成功旧代码"；data-warehouse 双 tag latest+heapfix（compose-update 钉住）；验证容器内 md5sum /app/app.jar 对账。
- **编辑器/渲染**：编辑器画布不发 chart/data 请求，验证走预览弹窗；ViewPanel 与 Editor 是两份独立渲染实现，修复必须两边同步；radar series value 需 Number 强转（Doris JDBC 数值列返回字符串）；el-select 下拉是虚拟滚动（>8 项需输入过滤再 ArrowDown）；生产 build 无 __vueParentComponent，只能 DOM 驱动测试；词云/指标卡 yAxis 元素双重 JSON 编码需解析两次。
- **地图**：GeoJSON 已本地化（public/geo/areas_v3/bound），市级文件未下载，下钻到市会加载失败。

## 根因

- schema 同步用"表尾追加"策略 + 刷新按位置写入 → 列顺序是隐式契约。
- 连接池键缺失被 DNS 抖动放大——"偶发慢"优先怀疑连接建立路径而非查询本身。
- 公开页/查看页/编辑器三个渲染面各自实现，过滤与身份机制只改一处必然漏。

## 结论

- 改物化表：新列放 SELECT 末尾；错位修复=DROP → ADD AFTER → 等 schema FINISHED → refresh。
- 响应治理在 SM4 全加密时代是性能第一杠杆；缓存不省加解密信封层。
- 公开页数据集禁用 CURRENT_USER_*；按组织过滤的看板走上下文快照或登录态页面。
- 字段显示名批量维护走 /warehouse/dataset/fields/batchEdit（自带 @CacheEvict 清 dw:fields）；AI 中文名回写只在 name 为空或仍等于 origin_name 时发生，已设中文名不会被 schema 同步覆盖。

## 复用条件

- Doris/物化表/BI 大屏体系复用度最高；v1 特定细节（数据集 ID、行数、组件清单、9086/9087 端口、1.29 环境）绑定当时环境，复用前核实（最后验证 2026-10-26）。
