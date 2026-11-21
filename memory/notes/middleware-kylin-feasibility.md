---
topic: 中间件麒麟化（glibc 2.28 兼容）评估方法
conclusion: 麒麟 V10 锁 glibc 2.28 与 RHEL8/Rocky8 同代 → glibc≤2.28 构建的二进制可直接复用；Milvus 用官方 rockylinux8 变体 COPY bin/lib 可行；MySQL 升级版本不解决 glibc 问题
source: middleware-kylin-feasibility.md
last_verified: 2026-10-24
class: mixed
---

## 现状

v1 对 19 个非应用镜像做过麒麟化可行性评估（2026-10-24）。评估方法与结论模式适用于 v2 的信创部署；具体镜像版本以 v2 根 POM/ops 为准。

## 根因

麒麟 V10 与 RHEL8/Rocky8 同为 glibc 2.28 代际，静态二进制与「glibc≤2.28 构建」的动态二进制可直接运行；镜像栈里真正的风险是构建底座代际与 JVM 类依赖。

## 结论

- **Milvus**：官方仓库 build/docker/milvus/rockylinux8/Dockerfile（v2.4.17/v2.5.0 存在）= rockylinux:8 + dnf 依赖 + COPY 官方 bin/lib → 麒麟方案 FROM kylin:v10-sp3 + COPY --from=milvusdb/milvus:<tag> /milvus/{bin,lib,configs}。注意 master 分支已换 rockylinux9（glibc 2.34）——升级大版本需重验；libstdc++/GLIBCXX 偏老时从官方镜像一起拷。
- **MySQL**：8.4 LTS 与 9.x 通用包都是 glibc2.28，版本升级不解决任何问题；真实决策点=自维护 docker-entrypoint.sh 与等保产品层风险（自建镜像 vs openGauss/达梦替换）。
- **分级**：静态二进制类（etcd/minio/prometheus/grafana/exporters/zipkin/rocketmq-exporter）低风险直接拷；JVM 类（nacos/rocketmq/seatunnel/doris-fe）需造 kylin-jre17 底座；Redis 源码编译；ES/BE/Doris 需实测。
- 抓取通道（v1 实态）：api.github.com 直连可用、raw.githubusercontent 走 ghfast.top、hub.docker.com 走 dockerproxy.net。

## 复用条件

- v2 触及信创/国产化部署时按此分级方法重验镜像代际；Milvus 方案先核当前版本是否仍是 glibc 2.28 构建。
