---
topic: 安全合规
conclusion: 核心模块安全加固有大量"静默失效"陷阱：YAML 配置不生效、旧前缀不识别、密钥 setter 可被 Nacos 覆盖
source: core-modules-security-fix.md
last_verified: 2026-10-24
class: mixed
---

# 四核心模块安全加固（2026-10-23 批次）关键行为变化

## 现状

v1 2026-10-23 完成 admin-api/admin-auth/admin-log/admin-gateway + common 约 60 项审查修复（4×P0 全修），5 模块 compile+test-compile 通过。排查问题时先想到这些行为变化：

- **JWT**：secret/sm4Key 移除 setter（Nacos 绑定不能再覆盖环境变量 JWT_SECRET/SM4_KEY）；JwtService 拒绝 <32 字符密钥（启动 fail-fast）；Nacos 占位 jwt.secret 已删除。
- **AuthFilter**：入口无条件剥离 X-Operator-Id/X-User-Id 等身份头（白名单路径也剥）；路径含 ../ // \\ 返回 400；auth 服务异常返回 503 不再 401；WebClient 3s/5s 超时；GlobalLogFilter 顺序移到 AuthFilter 之后(+4)。
- **refresh token 轮换**：getAndDelete 原子作废旧值签发新值；logout 按 `auth:refresh-ids:{userId}` Set 反向索引吊销全部 refresh token；权限快照缺失返回 401 触发重新登录（TTL 24h→7天）。
- **白名单收紧**：/api/admin/user/register、/api/auth/check 移出网关认证白名单；register 移出 SM4 白名单（前端 sm4.js AUTH_PATHS 同步只剩 /admin/user/logout）。
- **admin-log**：maxReconsumeTimes=3 必须写消费者注解（rocketmq-spring 2.3.2 无 `rocketmq.consumer.max-reconsume-times` 属性，YAML 静默无效实际16次）；MQ 消息体加 messageId(UUID)+ON DUPLICATE KEY 幂等；poison message 落 log_dead_letter 表。
- **限流/超时**：配置前缀已迁 `spring.cloud.gateway.server.webflux.*`（旧前缀下 SCG 5.x 彻底不识别，限流此前从未生效）；admin-auth 端口统一 8084。

## 根因

安全参数的覆盖链（Nacos 绑定 > 环境变量 > 代码默认）在多配置源下会产生"看起来配了实际没生效"的静默失效；Spring 版本升级会整体迁移配置前缀，旧前缀不报错只是不识别。

## 结论

- 安全密钥类配置在代码层封死 setter，只留环境变量/启动参数入口；启动时校验密钥长度 fail-fast。
- rocketmq-spring 的重试次数只能写消费者注解，YAML 属性不存在——配置改动后要验证真实行为（压测/日志）而非只看配置文件。
- SCG 配置前缀随版本迁移（`spring.cloud.gateway.server.webflux.*`），旧前缀不报错；升级后限流/超时验证必须实测 429。
- 上线必做（代码不自动生效）：Nacos 重导配置后重启网关；存量库 ALTER；前端重建 dist；压测验证。

## 复用条件

- Spring Boot 4 / Spring Cloud 2025.x 的网关与认证体系（v2 同构栈直接适用）；配置前缀迁移与密钥管理约定在任何多配置源项目通用。最后验证 2026-10-24。
