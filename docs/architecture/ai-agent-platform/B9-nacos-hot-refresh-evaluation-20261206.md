# B9：Nacos 热更新评估（2026-12-06）

> 任务：ADV-239（PLAN B9） | 状态：评估完成 | 边界：只出结论，不改运行期行为
> 关联：[PLAN-20261205-agent-decoupling.md](./PLAN-20261205-agent-decoupling.md)、[CURRENT.md](./CURRENT.md)

## 0. 结论（先看这段）

1. **不要给 `AiAgentProperties` 整体加 `@RefreshScope`。** 在当前依赖组合下，它解决不了「Nacos 改了不生效」；即使强行让它生效，也会把一批「启动期只算一次」的 Bean 留在旧值上，形成更难排查的半更新状态。
2. **根因不在注解，而在刷新链路。** `@RefreshScope` 只负责「销毁并重建 Bean」，前提是 Environment 里已经有新值。当前 `spring.config.import: optional:nacos:...` 路径下，Nacos 变更事件到达后没有可靠地替换属性源 / 触发重绑，所以加注解也没有新值可读。
3. **推荐按「变更频率 × 出错代价」分三层处理：**
   - **结构/安全阀配置**（服务地址、白名单、Agent 编码、步数/预算/超时上限）：保持**重启发布**，Nacos 做版本化，滚动重启。改错会直接断链路或越权，不能在线裸改。
   - **业务话术/模板/提示词**（`messages.*`、`feedback.*`、`answer-templates.*`、`prompt-fragments.*`、`intent.*`、`route-eval.*`）：走 **DB 版本化内容配置**（`ai_agent.system_prompt` 已有先例），发布/回滚/审计 + 缓存失效，而不是让整个 properties 热更新。
   - **极少数确需在线微调的数值**：白名单键 + `ConfigService` 订阅 + 校验通过后**原子替换不可变快照**，校验失败保留旧值并告警。这是唯一建议的「热更新」形态。
4. **附带发现（不在本批修）：** `gateway/admin-gateway` 的 `@RefreshScope` 与同样的 `config.import` 组合，仓库内没有刷新验证用例，可能同样不生效。已登记发现池，另立任务实测。
5. **证据口径提醒：** PLAN 里记录的 `Refresh keys changed: []` 在当前依赖（SCA 2025.1.0.0）的 jar 中**找不到该字符串**，说明那条日志可能来自旧版本/旧镜像。结论不依赖这一条日志，而是依赖「现象 + 当前版本代码路径」；正式实施前应按 §3.4 做一次运行期判定实验。

## 1. 评估范围

**做：**

- 核实 `spring.config.import: optional:nacos:...` 模式下刷新事件为什么不生效。
- 分析 `@RefreshScope` 对 `AiAgentProperties` 及其 24 个引用方的影响面。
- 对比重启发布、`@RefreshScope`、`ConfigService` 订阅 + 原子替换、内容配置迁 DB 四类方案。
- 给出推荐路线、代价与实施前置条件。

**不做：**

- 不修改 `AiAgentProperties`、任何 `api/**` 运行期代码或 `application.yaml`。
- 不发布 Nacos、不重启容器、不改生产行为。
- 不在本批顺手修 gateway 的 `@RefreshScope`（只登记）。

## 2. 现状证据

| 编号 | 事实 | 证据位置 |
| --- | --- | --- |
| E1 | `AiAgentProperties` 是单例 `@Component` + `@ConfigurationProperties(prefix="ai-agent")`，没有 `@RefreshScope` | `api/ai-agent-service/src/main/java/com/aidemo/api/agent/config/AiAgentProperties.java:20-23` |
| E2 | 配置通过 Config Data API 导入：`optional:nacos:ai-agent-service.yaml`、`optional:nacos:nacos-common.yaml` | `api/ai-agent-service/src/main/resources/application.yaml:11-14` |
| E3 | 启动期校验只在 `afterPropertiesSet()` 执行一次，运行中不会重跑 | `AiAgentConfigValidator.java:38,49` |
| E4 | `WebMvcConfig` 在注册拦截器时把 `defaultTenantId` 取出来塞进 `TenantInterceptor`，之后不再读配置 | `WebMvcConfig.java:25-28`、`TenantInterceptor.java:24,33` |
| E5 | `RestClientConfig` 在构建 `RestClient` 时把 `toolTimeoutMs` / 治理超时烘进请求工厂，之后不再读配置 | `RestClientConfig.java:19-25,36-42` |
| E6 | `AgentErrorMessages` 构造时把 `errorMessages` 复制成 `Map` 快照 | `AgentErrorMessages.java:25-27` |
| E7 | 共有 24 个 Java 文件引用 `AiAgentProperties`（含 Controller、Client、Service、Config） | `rg -l "AiAgentProperties" api/ai-agent-service/src/main/java` |
| E8 | 依赖版本：Spring Cloud `2026.0.0`、Spring Cloud Alibaba `2025.1.0.0` | 根 `pom.xml:43-45` |
| E9 | 仓库内已有同类实测结论：config-import 模式下 Nacos 变更只触发 listener，属性不重绑，`@RefreshScope`/`Environment` 都读不到新值；因此 data-warehouse 改为直接订阅 `ConfigService` | `api/data-warehouse/.../NacosWhitelistListener.java:21-23` |
| E10 | gateway 对 `gateway.auth` 加了 `@RefreshScope`，同时使用 config-import，但 `src/test` 下没有刷新相关用例 | `gateway/admin-gateway/.../AuthProperties.java:21`、`gateway/admin-gateway/src/main/resources/application.yaml:5-7,22` |

## 3. 根因分析

### 3.1 刷新链路应该怎么走

一条 Nacos 配置变更要真正影响运行中的单例 Bean，至少要经过四步：

1. Nacos 客户端收到变更并回调 listener；
2. 变更内容被写入 Spring `Environment` 的属性源（或触发一次带 key 的刷新事件）；
3. 刷新事件触发 `@ConfigurationProperties` 重绑 / `@RefreshScope` Bean 重建；
4. 业务 Bean 在下一次调用时读到新值。

当前断点在 **第 2 步**：事件到了，但属性源没有被替换，所以第 3、4 步无从发生。

### 3.2 当前版本的代码级核查（SCA 2025.1.0.0）

对本地 `~/.m2` 中 `spring-alibaba-nacos-config-2025.1.0.0-sources.jar` 的核查结果：

1. `NacosConfigDataLoader` 会把 config-import 加载的配置登记进 `NacosPropertySourceRepository`，但交给 `Environment` 的属性源名是 **`group@dataId`**（如 `DEFAULT_GROUP@ai-agent-service.yaml`），由 `NacosDataParserHandler` 按文件名生成。
2. `NacosContextRefresher` 在 `ApplicationReadyEvent` 后为仓库中的 refreshable 源注册 listener；变更时只发布 `NacosConfigRefreshEvent`，**不再发布带 changedKeys 的 `EnvironmentChangeEvent`**。
3. `NacosPropertySourceRefreshListener` 本应消费该事件并替换属性源，但它：
   - 没有被 `NacosConfigAutoConfiguration` 注册为 Bean（该自动配置只注册了 `NacosContextRefresher`）；
   - 即使被注册，它查找的键是 **`dataId,group`**（如 `ai-agent-service.yaml,DEFAULT_GROUP`），与第 1 步实际写入的 `group@dataId` 不一致，`target.get(sourceName)` 会返回 `null`，替换不会发生。

结论：**在当前版本组合下，`@RefreshScope` 等不到新值。** 这不是「注解加得不够」，而是属性源替换链路断了。

### 3.3 即便链路修好，`@RefreshScope` 仍有三个断点

1. **启动期快照型 Bean 不会更新**：`WebMvcConfig` → `TenantInterceptor` 的 `defaultTenantId`、`RestClientConfig` 的读超时、`AgentErrorMessages` 的模板 Map，都是构造/初始化时取值。properties 刷新后它们仍是旧值，形成「一部分新、一部分旧」的静默不一致。
2. **启动期校验不会重跑**：`AiAgentConfigValidator` 只在 `afterPropertiesSet()` 执行。热更新可以绕过「缺服务地址、空提示词、数值越界」等拦截，把非法配置直接送进运行态。
3. **并发可见性与一致性**：重绑是逐字段写回同一个对象，多字段不变量（如「上限 ≥ 下限」）在写入过程中可能被读到半成品；一次 Run 内也可能前半段用旧提示词、后半段用新提示词，导致结果不可复现。

### 3.4 建议的判定实验（后续任务执行，不在本批）

目的：用 10 分钟确认当前镜像的真实行为，避免继续引用过期日志。

1. 临时把 `logging.level.com.alibaba.cloud.nacos` 调到 `DEBUG`（测试环境）。
2. 在 Nacos 对 `ai-agent-service.yaml` 发布一条**无害变更**（例如新增一个当前无人读取的临时键）。
3. 观察三类日志：
   - `[Nacos Config] Receive Nacos config change`（事件到达）
   - `Replace Nacos Property Source`（属性源被替换）
   - `Refresh keys changed`（旧版本日志，当前版本预计不出现）
4. 预期：只出现第 1 条，不出现第 2 条。若如此，即可确认 §3.2 的断点；此时加 `@RefreshScope` 无效。
5. 反向验证：若第 2 条出现但业务值仍旧，则断点在重绑/快照层，按 §3.3 逐项排查。

## 4. 影响面清单（如果硬加 `@RefreshScope`）

| 类型 | 代表 Bean | 取值时机 | 刷新后行为 | 风险 |
| --- | --- | --- | --- | --- |
| 按调用读取 | `AgentOrchestratorService`、`AgentPromptComposer`、`AgentQueryRewriteService`、`RouteEvalService`、`IntentEvalService` | 每次方法调用 | 会读到新值 | 一次 Run 内配置漂移，结果不可复现 |
| 构造期快照 | `AgentErrorMessages` | 构造时 `asMap()` | 不会更新 | 错误文案新旧混用，排查困难 |
| 初始化期注册 | `WebMvcConfig` / `TenantInterceptor` | `addInterceptors` 时 | 不会更新 | 默认租户改了不生效，误判为 Nacos 没发布 |
| 构建期绑定 | `RestClientConfig` 的两个 `RestClient` | `@Bean` 创建时 | 不会更新 | 超时改了不生效，长尾请求继续按旧超时挂住 |
| 启动期校验 | `AiAgentConfigValidator` | `afterPropertiesSet` | 不会重跑 | 非法配置绕过 fail-fast，直接进运行态 |
| 嵌套集合 | `serviceUrls`、`allowedToolServices`、`promptFragments`、`answerTemplates` 等 | 重绑时原地替换引用 | 取决于绑定实现 | 共享可变集合被并发读写，需不可变/深拷贝 |

补充：`@RefreshScope` 会给 Bean 加一层代理，`@ConfigurationProperties` 的绑定顺序、`proxyMode`、测试上下文都需要额外处理；对 24 个引用方的构造注入做一次全量回归，成本远高于收益。

## 5. 方案对比

| 方案 | 生效方式 | 改动面 | 主要风险 | 可回滚 | 适用配置 | 代价 |
| --- | --- | --- | --- | --- | --- | --- |
| A. 重启发布（现状） | 滚动重启容器 | 0 | 发布窗口内不可改；但行为最可预测 | 镜像回滚 | 结构/安全阀/协议类 | 已具备 |
| B. `@RefreshScope` | 刷新事件 + Bean 重建 | 中（properties + 24 个引用方 + 测试） | 当前链路下**不生效**；即使修好也有快照 Bean 与校验缺口 | 差（半更新难回滚） | 不推荐单独使用 | 0.5 人日「看起来完成」，实际无效；强行修链路 3–5 人日且依赖上游 |
| C. `ConfigService` 订阅 + 校验 + 原子替换 | 直接订阅 dataId/group，解析后校验，通过则替换不可变快照 | 中（新增 holder + listener + 测试） | 需要自己处理鉴权、解析、并发、回滚 | 好（保留上一版快照） | 极少数在线微调数值 | 2–3 人日 |
| D. 内容配置迁 DB 版本化 | 管理端发布新版本 → 缓存失效 → 运行态按版本读取 | 中大（表 + 发布/回滚 + 缓存 + 管理端） | 一次性投入较大；需定义版本与回滚口径 | 好（版本回滚） | 话术/模板/提示词 | 3–5 人日 |

## 6. 推荐路线

### 6.1 配置分级

| 配置组 | 例子 | 建议通道 |
| --- | --- | --- |
| 基础设施与安全阀 | `ai-gateway-url`、`service-urls`、`allowed-tool-services`、`default-tenant-id`、`max-steps`、`token-budget`、`tool-timeout-ms` | A：Nacos 版本化 + 滚动重启 |
| 治理与协议 | `builtin-tool-codes`、`cacheable-tool-codes`、`interaction.*`（含确认/取消 token）、`tool-governance.*` | A：重启/灰度。协议类变更会影响在途请求，禁止裸热更 |
| 业务话术与提示词 | `messages.*`、`feedback.*`、`answer-templates.*`、`prompt-fragments.*`、`intent.*`、`route-eval.*`、`validation-messages.*` | D：DB 版本化内容配置 |
| 少量运行调参 | 例如缓存 TTL、展示上限 | C：白名单键 + 订阅 + 校验 + 原子替换 |

### 6.2 实施顺序

1. **先做 D 的骨架**：内容配置版本表（键、版本、正文、状态、发布人/时间、回滚指针）+ 读取缓存 + 发布/回滚接口。提示词已有 DB 先例，复用成本最低。
2. **再做 C 的最小闭环**：只允许显式白名单键；新值先过 `AiAgentConfigValidator` 同口径校验；通过后替换不可变快照，失败保留旧值并告警；记录审计日志（谁、何时、旧值摘要、新值摘要）。
3. **最后才评估是否要扩大热更新范围**：用真实运维数据判断哪些键真的需要在线改，避免为了「热更新」而热更新。

### 6.3 若实施 C，必须满足的前置条件

- 键级白名单：未列入的键即使发布也不生效，避免结构配置被误改。
- 不可变快照：一次 Run 开始时取一份快照，Run 内不再变化，保证可复现。
- 校验失败回滚：保留上一版快照，校验不通过只告警不切换。
- 审计与可观测：记录发布来源、操作人、变更摘要；暴露当前配置版本号。
- 并发测试：读写并发、连续两次发布、发布与回滚交错。

## 7. 对 gateway 的附带发现

`gateway/admin-gateway` 的 `AuthProperties` 加了 `@RefreshScope`，也使用 `spring.config.import`，但：

- 仓库内没有「改 Nacos → 断言白名单变化」的测试；
- 与 ai-agent-service 属于同一类依赖组合，按 §3.2 的代码路径推断，刷新很可能同样不生效。

处理建议：另立任务，用 §3.4 的实验方法在测试环境实测；确认前不要把它当作「仓库内已跑通的热更新范例」引用。

## 8. 本批验证与边界

- 交付物：本文档 + PLAN 状态/执行日志更新 + `agents/tasks/ADV-239.json`。
- 未修改 `api/**`、`web/**`、`ops/**`、`pom.xml`；运行期行为零变更。
- 未运行 `mvn test` 与 Phase 0 基线：本批无运行期改动；如需运行期复核，按 B7 同口径补跑。
- `task_packet.py agents/tasks/ADV-239.json` 通过。

## 9. 后续动作

| 动作 | 归属 | 触发条件 |
| --- | --- | --- |
| 运行期判定实验（§3.4） | 运维/后端 | Bean 确认要做热更新前 |
| gateway `@RefreshScope` 实测 | 后端 | 另立任务 |
| 内容配置 DB 版本化方案 | 架构 + 后端 | Bean 确认优先级后 |
| 白名单键热更新（C 方案） | 后端 | 有明确在线调参需求时 |
