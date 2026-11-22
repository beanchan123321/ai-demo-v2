# Kody Rules —— AI 评审规则源（10 条，V1 转译稿移植 + v2 条款重映射）

> 来源：V1 quality-platform/kody-rules/rules-draft.md（ADV-127）。
> 定位：**AI 代码评审的规则清单**（喂给 code_reviewer / ai_test_engineer 的评审 prompt，或未来接入 MR 评审机器人），不依赖 Kodus 平台；条款唯一事实源仍是 docs/standards（QD-09）。
> V1 的 Kodus 平台（Docker 栈 + GitLab 集成）未移植：v2 托管在 GitHub，webhook 集成不同；本清单是可即刻复用的纯规则源。

| # | 规则名 | scope | v2 权威条款 | 指令要点（评审指令） |
|---|---|---|---|---|
| 1 | no-mapper-in-controller | java:controller | SPEC-JAVA-CODING-02（职责分层：Controller 协议/Service 业务/Mapper SQL） | controller 不得注入/调用 mapper；发现即 P1 并建议下沉 service |
| 2 | no-select-star | mapper-xml / SQL | SPEC-CODE-SECURITY-13（禁 SELECT 星号与无条件 DML，分页显式列）+ SPEC-DATA-ACCESS-03（查询明确字段） | 新代码禁 SELECT *；分页必须显式列清单 |
| 3 | no-dollar-brace | mapper-xml | SPEC-CODE-SECURITY-02（SQL 参数绑定，Mapper XML 禁美元占位，动态排序白名单） | 禁 ${} 拼接；排序字段须白名单 |
| 4 | biz-exception-only | java | SPEC-EXCEPTIONS-AND-LOGGING-01（错误分类映射契约）+ SPEC-CODE-SECURITY-10（统一友好提示+traceId） | 业务异常走统一异常体系（BusinessException 等价物）并映射契约码；禁裸 RuntimeException 逃逸分层 |
| 5 | no-raw-objectmapper | java | 条款待映射（v2 未单列手工 JSON 条款；对齐 Jackson3Config 统一序列化实践，建议在 SPEC-JAVA-CODING 增补后回填） | 手工 JSON 走统一工厂（v2: JsonMapperFactory），禁散落 new ObjectMapper() |
| 6 | transaction-no-network | java:service | SPEC-TRANSACTIONS-04（事务内禁长耗时 AI/HTTP/文件处理）+ SPEC-TRANSACTIONS-05（消息等外部副作用走提交后动作与补偿） | @Transactional 方法内禁 HTTP/MQ 同步发送/LLM 调用 |
| 7 | idempotent-consumer | java:consumer | SPEC-ARCH-INTEGRATION-GOVERNANCE-02（MQ 消费者业务唯一键幂等，死信可观测） | MQ 消费者必须有业务幂等（messageId/dedup）与死信可观测 |
| 8 | fe-write-use-data | vue/js | SPEC-CODE-SECURITY-14（前端安全：写请求体传参） | 写请求必须 data 传体（绕过则 SM4 上行加密失效），禁 params |
| 9 | no-v-html | vue | SPEC-CODE-SECURITY-14（禁未过滤 HTML 渲染与动态执行）+ SPEC-CODE-SECURITY-07（XSS 富文本过滤） | 禁 v-html/innerHTML/eval；确需富文本走 sanitize 组件 |
| 10 | pagination-max | java:vo | SPEC-API-DESIGN-06（分页固定排序和上限）+ SPEC-DATA-ACCESS-03（分页上限） | 分页参数必须带上限（建议 @Max ≤200）且 Service 层再夹紧 |

## 使用方式

1. **评审 prompt 注入**：code_reviewer / ai_test_engineer 评审时逐条对照本表，finding 附规则名与条款号。
2. **CI/机器人接入（未来）**：若引入 GitHub PR AI 评审机器人，把「指令要点」列转成机器人规则即可；噪音校准遵循 QD-06 三分类裁决（真实缺陷/潜在风险/误报）。
3. **条款演进**：规范条款修订以 docs/standards 为准，本表映射同步更新；规则 #5 的「条款待映射」待 SPEC-JAVA-CODING 增补后回填真实条款号。

