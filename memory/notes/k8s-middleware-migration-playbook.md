---
topic: K8s 中间件+业务迁移操作手册
conclusion: 配置中心化三类例外必须留 manifest env；njet 反代 Service 必须 FQDN；大镜像落盘三段式；CM crash 期间 rollout 会卡住，等自愈勿重发。
source: k8s-middleware-migration-20261026.md
last_verified: 2026-11-04
class: mixed
---

## 现状
ai-demo 全栈（12 中间件 + 10 业务服务 + 前端）向 .26 K8s 迁移的完整操作知识（2026-10-26~11-04 多轮迭代，31~37 pod 终态）。

## 根因（关键坑）
- 配置中心化：Nacos 覆盖段必须用点号扁平 key（嵌套段触发 Spring YAML duplicate top-level key，整个 dataId 解析失败）；三类例外必须留 manifest env：①JWT_SECRET/SM4_KEY（SecurityProperties validateSecrets 只认 env）②monitor-service 的 SPRING_CONFIG_IMPORT（bootstrap 把 config.import 放错段）③njet resolver/upstream。
- njet/OpenNJet 反代 K8s Service 必须 FQDN：resolver 不补 search 域，裸名 NXDOMAIN→502，自定义 error_page 把 502 伪装成 HTML 极易误诊；conf 挂 ConfigMap subPath，resolver 指向 10.96.0.10。njet 无 worker 卡死=删 pod 重建即活。
- 大镜像传输铁律=落盘三段式（docker save -o → scp → ctr import <file>）；管道 save|ctr import 会静默卡死零 IO；ctr 解包 IO 会压慢盘 → set image 受理后 RS 不建，等自愈勿重发。
- etcd/慢盘：mysql 导入 4 核 7 分钟打死 etcd；etcd 压力期 CM/scheduler/KCM crash-loop（KCM=拿到 lease 15s 后续租超时），Pending 且 Events<none=scheduler 丢 leader（删静态 pod 重建清退避）；CM crash 期间 rollout restart 会缩 0 后卡住（NewReplicaSet none），勿反复操作。
- 同 tag 重复 set image 不触发滚动；修 bug 必须换新 tag。
- 前端 HTTPS：conf 加 301 后 K8s HTTP 探针跟随重定向打到不存在的端口 → liveness 循环杀容器；探针必须同步改 scheme: HTTPS。
- MQ：broker.conf 的 namesrvAddr 写宿主 IP 而 namesrv 是 ClusterIP → broker 从未注册（topicList=0）；pod 1/1 Running ≠ MQ 功能正常，必须 mqadmin clusterList 见 broker 行。mqadmin 在 broker 容器内不在 PATH，用全路径 /home/rocketmq/rocketmq-5.3.4/bin/mqadmin。
- Milvus etcd lease 续不上（慢盘 fsync 1.6s+ > TTL 30s）→ 全组件退出循环；修复=etcd compact+defrag + COMMON_ETCD_SESSIONTTL=120 + ionice。
- Secret 缺键雷：ai-app-secret 被重建只剩 4 键，任何 Pod 重建即 CreateContainerConfigError；merge patch 补齐后 canary 验证。取活值方法：MySQL=Pod printenv；Redis=deploy args；Nacos=port-forward 登录 API。
- kubectl exec 报 NotFound 但 pod 1/1 = kubelet/containerd 状态失同步，先 crictl ps 拿容器 ID 用 crictl exec 绕过。
- 重同步 nacos_config 库会覆盖回源配置 → 必须重跑 republish-nacos-after-resync.mjs，遗漏致业务全挂 UnknownHost。

## 结论
- 通用流程：manifest（手动维护，生成器已废弃）→ 镜像三段式 → set image（新 tag）→ 等 RS 自建 → clusterList/端到端验证。
- 资源红线：32 核机上中间件 requests 10.25 核；节点满仓时一切异常先查 load 与 Allocated resources。

## 复用条件
- 模式复用：任何 Spring Cloud 微服务上 K8s + Nacos 配置中心化；坑条目直接指导 v2 部署。
- 环境锚点（2026-11-04 快照）：26/29 双环境拓扑、凭据（原文已在 archive/v1/k26-connections-and-secrets.md 抹除）、端口、tag 体系；使用前重新核实。
