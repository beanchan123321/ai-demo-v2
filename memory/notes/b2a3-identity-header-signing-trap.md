---
topic: 安全合规
conclusion: 服务间转发身份头必须同步补签 X-User-Ts/X-User-Sig，否则下游 fail-closed 守卫一律 401
source: b2a3-identity-header-signing-trap.md
last_verified: 2026-11-04
class: mixed
---

# 等保身份头签名守卫：转发身份头必须补签

## 现状

等保 2.0 B2-A3 身份头签名机制（v1 2026-10-30 上线，11-04 暴雷）：网关 AuthFilter 注入身份头时同时写 `X-User-Ts`（epoch秒）+ `X-User-Sig` = HMAC-SHA256(subject:ts, internal-token) hex小写；所有 servlet 服务经 common `InternalAuthFilterConfig.identityHeaderGuardFilter`（fail-closed 默认开）**对携带 X-Operator-Id/X-User-Id 但缺合法签名的请求一律 401 "invalid identity signature"**（subject 优先 X-Operator-Id，时间窗 ±300s）。校验端=common `ServletRequestUtil.isTrusted`，签发端=网关 `AuthFilter.signIdentity`。

**暴雷案例（26 生产 BI 看板全挂）**：data-bi `DataWarehouseClient` 是唯一出站转发身份头的服务（10-28 等保审计拦截器转发 X-User-Id/X-Username/X-Operator-Id/X-Operator-Name），10-30 守卫上线后未同步补签 → data-warehouse 守卫 401 → 包装成 `{"code":500,"message":"数据查询服务不可用"}`。warehouse `/api/warehouse/chart/data` 强依赖 X-User-Id（行级权限 CURRENT_USER_* 注入），不能删头只能补签。

**修复（11-04，40/40 单测过，发布 26 = tag 20261104-3）**：`DataWarehouseClient` 抽包内静态 `identityInterceptor` + `signIdentityHeaders`：转发身份头后按守卫同构规则补签；internal-token 缺失时剥离身份头降级匿名（守卫放行）；测试桩=`RestClient.builder().requestInterceptor(identityInterceptor).requestFactory(捕获桩)`（RestClient 不可变，无法事后换 factory，须抽拦截器注入）。三端 internal-token 一致性已验证。**发布链坑：29 的基础镜像 `ai-demo/kylin-jre25:25.0.4` 在 11-04 清理中被误删且重建材料不在 → 以现存服务镜像为底分层覆盖 jar（ENV/ENTRYPOINT 继承）应急出 tag**（最后验证 2026-11-04）。

## 根因

守卫是 fail-closed 设计（缺签名即拒），而"转发身份头"的服务在守卫上线时没有同步纳入补签改造——安全机制的加严与存量调用方的适配是两个变更，缺一个就断链。

## 结论

- 新增任何服务间出站调用（RestClient/WebClient）携带身份头转发时，必须同时补 `X-User-Ts/X-User-Sig`（用 `InternalAuthToken.get()` 签），或者干脆不带身份头改用 body userContext（monitor-service 模式）。
- **排障速查：下游日志 401 "invalid identity signature" = 调用方身份头没签名，不是 JWT_SECRET 漂移。**
- 安全守卫类变更上线前，全仓扫"转发身份头"的调用方清单，逐个确认补签或降级路径。

## 复用条件

- 任何采用"网关签发 + 下游校验"身份头机制的微服务架构（v2 common 模块含同构守卫设计时直接适用）；最后验证 2026-11-04，v2 落地时以 v2 当前实现为准。
