---
topic: 26 环境运维 · Doris/SeaTunnel/MySQL
conclusion: Doris hostNetwork 只需 firewalld 放行口；SeaTunnel REST v1 在 5801 一直活着，REST"不可达"多为 pod churn；CPU requests 满仓是排障总根因。
source: k26-doris-seatunnel-ops-20261105.md
last_verified: 2026-11-05
class: mixed
---

## 现状
26 环境（192.168.1.26）三项运维处置（2026-11-05）：Doris 端口放行、MySQL max_connections、SeaTunnel REST"不可达"排查。

## 根因
- Doris 是 hostNetwork：FE(9030/8030/9010)、BE(8040/9050) 直接绑宿主机，不需要 NodePort，只需 firewalld 放行；原 public zone 末尾 REJECT 导致外部不可达。
- SeaTunnel REST v1（/hazelcast/rest/maps/*）在 5801 一直活着；NodePort 31851 实测 200。"REST 死了"的假象来源：pod 反复被删重建（CPU 饥饿下 JVM 130s 才起，readiness 反复 Unhealthy → endpoints 抖动）；Terminating pod 上 curl 自身 IP 会 No route to host；hazelcast 对非集群协议返回 Empty reply。2.3.13 还并跑 REST v2 Jetty（8080，bootlog 提示 enable-http），dw 不用它，勿被误导改端口。
- MySQL max_connections=151 实际打满（Threads_connected=143、Max_used=152），消耗方为业务 pod 连接池基线。
- 总根因：节点 CPU requests 31800m/32000m=99% 满仓，limits 超卖 346%；负载尖峰时调度失败+一切变慢（Nacos gRPC 间歇不可达、CDC 快照、etcd lease 同族问题）。

## 结论
- 排障顺序：先看节点 load 与 kubectl describe node 的 Allocated resources，再逐服务排障。
- SET PERSIST max_connections=400 立即生效+重启存活；验证用 performance_schema.persisted_variables（@@persisted_* 变量不存在）。
- Doris 调试：本地开发直连宿主机三口；集群内走 ExternalName 别名。

## 复用条件
- 模式可复用：hostNetwork 服务的外部可达性=firewalld 放行而非 NodePort；REST 探测要先排除 pod churn/端点抖动。
- 环境锚点（2026-11-05）：26 节点 32 核、K8s 单节点、Doris/SeaTunnel/MySQL 版本与布局；Doris root 口令见 Nacos data-warehouse.yaml k26 覆盖段（原文凭据已在导入时抹除，见 memory/archive/v1/k26-connections-and-secrets.md 说明）。
