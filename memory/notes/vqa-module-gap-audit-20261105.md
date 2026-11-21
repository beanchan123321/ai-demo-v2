---
topic: 新模块接线审查清单（以 video-detection 为样本）
conclusion: 新模块「接线全缺」是系统性缺口（库/Nacos/K8s/菜单/import 登记）；状态 CAS、到期自动收敛、push 鉴权三类并发/安全缺陷高频复现；模块 package 必须 -am 否则旧 common 进 jar 可致鉴权 fail-open
source: vqa-module-gap-audit-20261105.md
last_verified: 2026-11-05
class: pattern
---

## 现状

v1 于 2026-11-05 对 video-detection-service 做的缺失审查 + 当晚全量修复闭环。审查清单与缺陷模式完全可迁移到 v2 新模块验收。

## 根因

新模块代码完成 ≠ 接线完成：K8s 清单、目标库、Nacos dataId、菜单权限种子、import 脚本登记五处接线全部遗漏（前端已在接）；同时 updateStatus 无 CAS、终端占用 SELECT-then-INSERT 无并发防护、到期任务无自动收敛、push 端点无鉴权等并发/安全问题未过审。

## 结论

**新模块接线清单（验收必查）**：①K8s 清单；②独立库+init SQL+GRANT；③Nacos dataId 注册 + import-to-nacos 脚本登记；④菜单/权限种子 SQL 执行；⑤网关路由 + 白名单合并；⑥agents 文档（模块数/端口/依赖图/路由表/DB 归属）同步。K8s hostPath 注意 initContainer chown（DirectoryOrCreate 是 root 属主，appuser 写不进 AccessDenied）。

**并发/幂等模式**：状态迁移必须 CAS（UPDATE ... WHERE status=expected + requireAffected）；区间占用冲突用 per-terminal GET_LOCK 包住校验+写入；push 幂等 catch DuplicateKey 返回幂等而非 500；到期任务必须有 auto-finish 调度器或活跃判定加时间条件。

**打包陷阱（重要）**：模块 package 必须 -am（否则 common 从 .m2 拿旧快照——旧 common 打进 jar → InternalAuthFilter 不存在 → push fail-open 经网关全放行）。**GatewayMarkerFilter 语义**：网关剥离外部身份头注入可信令牌 → 下游对经网关流量恒放行，防护=网关白名单+限流；fail-closed 只拦绕网关直连——push 白名单登记不是漏洞。Nacos admin-gateway.yaml 有并发覆盖风险（管线会用旧库内容重置，合并白名单后要防被并行发布抹掉）。

**podman 构建器不可用**：0.10.1 用作构建器各种不兼容（load 误判、pull dir 不认、digest 结构不兼容）→ 过渡方案=旧机 docker 构建 → scp → ctr import，长期需离线装 buildah。

**E2E 验收口径**：CRUD→建任务占终端→auto-finish 收敛+占用回写→push 落库+截图→幂等二推→业务规则拒绝→物理删除清残留→终态 0/0/0。

## 复用条件

- v2 任何新服务上线验收直接套六项接线清单 + 并发模式 + -am 打包纪律；网关身份头语义沿用该设计澄清。
