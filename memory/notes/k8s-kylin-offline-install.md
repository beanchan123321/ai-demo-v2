---
topic: K8s 麒麟 V10 离线安装
conclusion: kubeadm 麒麟离线安装十条实测坑，最致命：cri-containerd-cni 自带 conflist 劫持 Flannel CNI、CNI 切换后旧 pod 是僵尸沙箱。
source: k8s-kylin-offline-install.md
last_verified: 2026-10-26
class: mixed
---

## 现状
K8s（kubeadm）在麒麟 V10 上离线安装全流程实装（v1.37.1 + containerd 1.7.36 + runc 1.2.9 + Flannel v0.28.10），安装阶段严格离线（镜像仅 tar 导入+回导验证）；文档与可复用脚本在 v1 仓库 docs/k8s-offline/（README、download-phase.sh、install-phase.sh、kubeadm-init.yaml）。

## 根因（十条实测坑）
1. cri-containerd-cni 包自带 /etc/cni/net.d/10-containerd-net.conflist（10.88.0.0/16）按字典序劫持 Flannel CNI → Pod 全进 10.88 网段；必须删配置 + ip link del cni0。
2. CNI 切换后旧 Pod 是僵尸沙箱：重启不重建沙箱，coredns 挂旧网报 no route to host → 必须删 Pod 让 Deployment 重建。
3. cgroup v1：kubelet v1.35+ 默认 fatal，麒麟 4.19 内核须 KubeletConfiguration failCgroupV1: false + --ignore-preflight-errors=SystemVerification。
4. 麒麟 /etc/sysctl.conf 默认 net.ipv4.ip_forward=0，优先级压过 sysctl.d，要一并 sed。
5. containerd config default 生成 config_path=""（空值），追加式脚本判重跳过 → certs.d 镜像加速静默失效，必须 sed 替换。
6. aliyun kubernetes-new 顶层 repodata 只索引 aarch64，x86_64 RPM 按精确文件名从 rpm/x86_64/ 子目录取。
7. daocloud 镜像路径 k8s.m.daocloud.io/<镜像>（不带 registry.k8s.io/ 前缀）；拉完必须回打原名再导出 tar。
8. GitHub release CDN 在 .26 仅 ~30KB/s，大文件走"本机下载→scp"通道。
9. update.k3s.io 被劫持返回 HTML，版本探测要校验内容。
10. conntrack-tools 需要 3 个 libnetfilter 库，离线包要带上。

## 结论
单节点 control-plane（NoSchedule 污点，测试 Pod 需 toleration）安装可复现；断电自愈已实测。镜像加速/源劫持/CNI 劫持三类是跨项目通用坑。

## 复用条件
- 模式复用：任何麒麟/信创环境离线装 K8s；离线包清单与脚本结构可参考。
- 环境锚点（2026-10-26 快照）：192.168.1.26、麒麟 V10 SP3 x86_64、firewalld 端口集、kubeconfig 位置；重装前全部重新核实。
