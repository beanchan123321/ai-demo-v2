---
topic: Spring Cloud 2025.1.x 装配与配置陷阱
conclusion: WebClient.Builder 必须自带 @LoadBalanced 才装配 LB 过滤器（5.x 行为变更）；SCG httpclient.connect-timeout 是整数毫秒不是 Duration
source: sc2025-lb-webclient-trap.md
last_verified: 2026-10-24
class: pattern
---

## 现状

Spring Cloud 2025.1.x（Boot 4.1）部署实测出的两个陷阱，v2 同版本栈（2025.1.2）直接适用。

## 根因

spring-cloud-commons 5.0.x 的 LoadBalancerWebClientBuilderBeanPostProcessor **只给带 @LoadBalanced 注解的 WebClient.Builder Bean 追加 LB 过滤器**（4.x 是给所有注入的 builder 自动加）。普通注入的 builder 不带过滤器，lb://svc URI 在 reactor-netty 层瞬时失败（不触发 Nacos 订阅）。

## 结论

- 修复：定义 `@Bean @LoadBalanced WebClient.Builder`（如网关 LoadBalancedWebClientConfig）+ 注入点加 @LoadBalanced 限定符。诊断特征：AuthFilter 走兜底、日志无 [SUBSCRIBE-SERVICE]。类位置：ReactorLoadBalancerExchangeFilterFunction 在 spring-cloud-commons 的 org.springframework.cloud.client.loadbalancer.reactive（不在 loadbalancer 包）。
- SCG 配置：spring.cloud.gateway.server.webflux.httpclient.connect-timeout 必须写整数毫秒（如 30000），写 30s 会启动失败（NumberFormatException）；response-timeout 才是 Duration（300s 合法）。此 bug 易潜伏在 Nacos 配置里一天（旧网关不重启读不到新配置所以没暴露）。
- 热修 jar 方法（大 jar 走中继慢时）：本地 mvn 增量构建 → 从 fat jar 抽出改动的 .class（含内部类）→ scp → 远端 python zipfile 重写条目（**必须沿用原 ZipInfo 保留 compress_type**，BOOT-INF/lib/*.jar 保持 STORED）→ docker build --no-cache；备份用 .pre-<tag> 后缀。

## 复用条件

- v2 网关/任意服务用 WebClient 调 lb:// 前先核 @LoadBalanced 装配；Nacos 里的 SCG 超时配置一律整数毫秒。
