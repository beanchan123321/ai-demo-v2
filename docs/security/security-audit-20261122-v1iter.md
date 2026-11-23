# ai-demo-v2 安全审计报告（2026-11-22 · V1.0 迭代启动批次）

---

id: SEC-AUDIT-20261122-V1ITER
status: ACTIVE
auditor: security_engineer（独立单元，与实现单元分离）
scope: 配置面 / 凭据面 / 鉴权链 / 依赖与镜像门禁 / 等保历史风险复现核查
date: 2026-11-22
task: LOCAL-20261122-SEC-AUDIT-V1ITERATION（ONES MCP 本轮不可用，LOCAL 任务号 fallback）
evidence: ../../.artifacts/agent-system/LOCAL-20261122-SEC-AUDIT-V1ITERATION/evidence.md
---

# 1. 范围与结论摘要

审计对象：ops/ 全部编排与初始化资产、四后端微服务鉴权链、docs/security 既有基线、CI 门禁接线、等保历史风险在 v2 的复现情况。全部结论基于实际文件读取与 rg 扫描（证据档案 E01-E15），无凭记忆推断。

| 维度 | 结论 |
|---|---|
| 凭据与密钥面 | 应用密钥管理合规（env 注入 + fail-fast + .env 不入库）；中间件凭据 2 处硬编码默认口令（P1）；seed 数据含测试账号与 TOTP 密钥（P2） |
| 认证与鉴权链 | JWT/内部 token/身份头签名/白名单/账号锁定/会话上限合规（合规项为主） |
| 中间件连接安全 | MySQL/Redis/Nacos/RocketMQ/ES 认证合规且端口全收敛 127.0.0.1；MinIO 默认口令（P1）；ES/TLS 与 SeaTunnel 认证留待生产前置（P3/备注） |
| 依赖与镜像门禁 | 基线与 CI 接线合规；Snyk/Trivy 本地不可用（BLOCKED 如实标注） |
| 等保历史风险复现 | 两类历史风险均部分复现：配置写死宿主机 IP（jmx P3）；默认口令残留（minioadmin P1） |

发现统计：P0 = 0；P1 = 2；P2 = 4；P3 = 4；合规项 7；BLOCKED 2。无阻断发布的 P0 问题。

# 2. 发现明细

## 2.1 确认问题

| 编号 | 严重度 | 位置 | 问题 | 实际影响 | 建议 |
|---|---|---|---|---|---|
| SEC-01 | P1 | ops/docker-compose.yml:262-263 | MinIO access/secret key 硬编码 minioadmin/minioadmin，Milvus 依赖该凭据读写对象存储 | 等保 P0 条款「中间件禁默认口令」直接违反；对象存储承载向量数据，拿到口令可读改全部向量文件 | 两值改为 .env 注入（MINIO_ACCESS_KEY/MINIO_SECRET_KEY 占位入 .env.example），milvus 服务同步改引用；注意存量卷首次创建后改 key 需重建 minio 数据卷或同步改 mc alias |
| SEC-02 | P1 | ops/mysql/init/02-seed-core.sql:323,361 | V1 迁移 seed 携带约 20 个非三权账号：perf_admin（压测超管，deleted=0 可登录，user_role 映射角色 1 超管）、e2ezr（E2E 账号，映射超管）、bean/bean2/bean3（含 TOTP 密钥明文列值）、test/test1/zr/wzj/zhangsan、批删测试 x2、zcode 临时号 x2 | 任何人拿到库文件即获得已知 BCrypt 哈希的账号集；perf_admin/e2ezr 是活超管账号；Bean 个人账号 TOTP 密钥随仓库分发 | 二选一：(a) 保持「V1 数据一模一样」口径，但 perf_admin/e2ezr/Bean 系账号须在导入后立即改密+删 TOTP；(b)（建议）seed 收敛为 admin/business/sysadmin/auditor 四账号 + 必要业务数据，其余账号导出时剔除；删除文件内 totp_secret 列值 |
| SEC-03 | P2 | ops/mysql/init/02-seed-core.sql:323 | seed 含历史登录 IP（172.18.x/172.20.x）与真实手机号、邮箱等 V1 测试期 PII | 与等保敏感数据最小化冲突；提示该文件是 V1 生产数据快照而非脱敏 seed | 数据导入走该文件前做一轮 PII 评审；长期建议 seed 改造为合成数据 |
| SEC-04 | P2 | gateway/admin-gateway/src/main/resources/application.yaml:42-45,57-60 | 本地兜底路由含 monitor-service、terminal-monitoring 两个已下线服务（terminal 注释已自认删除，monitor 无对应模块） | 路由表输出内部服务名；服务发现异常时请求打向不存在服务产生 503 噪音 | 删除两段死路由（纯注释级清理，无功能影响） |
| SEC-05 | P2 | api/data-warehouse/src/main/resources/application.yaml:74 | DATASOURCE_SECRET_KEY 冒号默认空串兜底 | 空串时数据源凭据加密功能可能静默禁用（未复核启用分支），与「密钥缺失 fail-fast」基线精神不符 | 改为无默认值（必填报错），或启动时显式校验非空 |
| SEC-06 | P3 | ops/doris/fe.conf:83、be.conf:3 | priority_networks 仍为 172.20.0.0/24，compose 头注释宣称已改 172.30 | 配置-注释漂移；Doris BE 注册可能落在错误网段导致 FE 发现失败 | 与 compose 注释对齐改为 172.30.0.0/24 |
| SEC-07 | P3 | quality/jmeter/ai-demo-v2-loadtest.jmx:11 | HOST 参数写死 192.168.1.26 | 等保历史风险「配置写死宿主机地址」在 v2 复现；换环境压测必改脚本 | HOST 参数化默认 127.0.0.1:18080 |
| SEC-08 | P3 | AuthProperties.java:41 | authServiceUrl 兜底 http://localhost:8084 | 容器内 localhost 不可达；Nacos 发现失败时鉴权兜底必然失败（fail-closed 方向正确，但兜底值应可配置） | 改为 env 可覆盖（AUTH_SERVICE_URL 默认 http://admin-auth:8084） |
| SEC-09 | P2 | 进程命令行（裸 java -jar 冒烟进程） | 2026-11-22 排障发现两个遗留裸 java -jar 冒烟进程（PID 2756=admin-api、8168=admin-gateway，12:42/12:43 创建），启动命令行以 -Dspring.nacos.password 等 6 个 -D 参数携带明文 Nacos 口令（已由 devops taskkill 清除） | 凭据经命令行传递会进进程列表（Win32_Process CommandLine）与诊断/日志记录，任何本机低权进程或排障截图均可读到；违反「凭据一律 env 注入」口径 | 统一走 ops/.env + compose 环境变量注入启动；冒烟需求用 docker compose run 或 mvn spring-boot:run + env；已复核当前 477 个进程命令行零凭据残留，无同类遗留 |

## 2.2 合规项（抽查通过，非全量证明）

| 编号 | 位置 | 结论 |
|---|---|---|
| OK-01 | ops/.env.example + .gitignore:52 + git ls-files | .env 真实值不入库；.env.example 仅键名与生成指引 |
| OK-02 | common/util/JwtService.java | JWT 密钥缺失/弱密钥启动即抛错（fail-fast）；HS512；≥32 字符拒绝弱密钥 |
| OK-03 | gateway AuthFilter + api/data-bi DataWarehouseClient + common InternalAuthTokenConfig | 服务间 X-Internal-Token + X-User-Ts/X-User-Sig HMAC 签名链路完整；internal-token 未配置时全局 fail-closed（401），无匿名降级 |
| OK-04 | AuthProperties.java | 网关白名单 6 项最小集（login/logout/captcha/health/refresh/favicon），无通配泄露面 |
| OK-05 | ops/docker-compose.yml | 全部端口 127.0.0.1 收敛；MySQL/Redis/Nacos/RocketMQ/ES 全部认证启用且凭据经 .env 注入 |
| OK-06 | api XML mapper 全量扫描 | MyBatis XML 零 美元花括号 拼接；动态表名/列名走标识符白名单 + NOSONAR 标注（抽查 MaterializedTableRefreshService/SyncTaskServiceImpl） |
| OK-07 | security_engineer 独立审计 + TEST 固定值说明 | rg 命中的 token/password 字符串均为测试代码固定值或字段名常量，非凭据 |

# 3. BLOCKED 项（工具不可用，不虚构结果）

| 工具 | 用途 | 状态 | 待补命令 |
|---|---|---|---|
| Snyk | 依赖漏洞扫描（PR 门禁口径） | 本地未安装、无 token | npm install -g snyk && snyk test --all-projects --severity-threshold=high |
| Trivy | 容器镜像漏洞扫描（push 门禁口径） | 本地未安装 | 镜像构建后 trivy image --severity CRITICAL,HIGH --ignore-unfixed ai-v2/admin-gateway:local 等 |

替代佐证：docs/security/deps-baseline.csv（292 组件、2026-11-22 随 Boot 4.2 升级重生成）已核对存在且口径与 TOOLCHAIN.md 一致；CI 两个 job 在无 token 时按设计 skip（quality.yml Snyk job 有显式 skip 分支），不算静默失效。

# 4. 与既有基线的关系

- v1-security-baseline.md 的 P0 条款（禁硬编码凭据、中间件禁默认口令、服务间鉴权）作为判定依据；v2 SPEC-CODE-SECURITY / SPEC-PROJECT-SECURITY 冲突时取更严者。
- dengbao-gap-review.md 记录的两类长期风险核查结果：配置写死宿主机 IP —— v2 主编排未复现（compose 全部用服务名/127.0.0.1），仅 jmx 残留（SEC-07）；仓库默认口令残留 —— 复现一处（minioadmin，SEC-01）。

# 5. 遗留与后续

1. SEC-01/SEC-02 是数据导入与首次启动前应决策的两个口子（是否保持 V1 全量口径）；决策后由 devops/data 单元落地，本单元不复核同目录实现。
2. ES 未开 TLS、SeaTunnel HTTP 无认证、Nacos identity key/value 为固定字面量：本地口径可接受（端口已收敛），生产化 checklist 时按等保口径补齐（TLS/认证/identity 值随机化）。
3. Snyk/Trivy 待凭据或安装后补跑，结果追加到本报告第 3 节。
4. gateway.yaml 死路由、doris conf 网段、jmx HOST 三项属低风险清理，可随下一次运维批次合并处理。
5. 2026-11-23 追加：SEC-09（进程命令行凭据传递，P2）由 devops 排障披露补录；当前系统已复核零残留。发现统计更新为 P2=5。
