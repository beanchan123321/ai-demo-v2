<!--
来源: C:/Users/Administrator/.codex/memories/imported/zcode/projects/ai-demo-01bdbc04fb88a1b6/server-192-168-1-26-kylin.md
导入日期: 2026-11-21
分类: 环境类（原样保留）
最后验证日期: 2026-10-26
DEPRECATED 风险提示: 环境可能已过期，使用前必须重新核实。凭据值已按安全策略抹除（REDACTED），原值见 Codex 本地记忆。
-->

---
name: server-192-168-1-26-kylin
description: 192.168.1.26=麒麟V10部署目标机（原.149已改IP，静态ifcfg-ens160），root公钥免密已配；开发机经ZeroTier经.49访问1.x网段
metadata:
  node_type: memory
  type: project
---

**192.168.1.26 = ai-demo 麒麟信创部署目标机（2026-10-26 实连+调优）**。Kylin Linux Advanced Server V10 (Halberd) x86_64，VMware 虚机，root 密码 REDACTED（凭据值已按安全策略抹除，原值见 Codex 本地记忆），**本机 ed25519 公钥已装，ssh root@192.168.1.26 免密**。

**IP 变更（2026-10-26）**：装机时 DHCP 抢用的是 .149，规划 IP .26 的静态 profile（ifcfg-ens160，UUID 84070341，装机时预置）一直没激活。已 nmcli con up 激活：**现 IP=192.168.1.26/24 静态**，网关/DNS=192.168.1.1，autoconnect=yes + priority=100，DHCP 临时 profile 已自动消失。**.149 已释放回 DHCP 池，旧地址作废勿再用**。切换时用过的「4分钟无确认自动回滚看门狗」已解除。

机器实况：
- 8 核 Xeon E5-2683 v4 @2.1GHz，45G 内存；**swap 已关**（fstab 注释，K8S 要求）
- 150G 盘 LVM（卷组 klas）：已删空的 /backup LV 在线扩 root（2026-10-26）→ / = 134G，fstab 已清（备份 /etc/fstab.bak-20261026）
- **K8S 单节点 control-plane 已装（2026-10-26，见 k8s-kylin-offline-install）**：kubeadm v1.37.1 + containerd 1.7.36 + Flannel，kubeconfig 在 root ~/.kube/config，断电自愈已实测；podman 仍在但其 CNI 配置已清
- firewalld active；K8S 端口已放行（6443/10250/etcd/flannel/NodePort）；hostname=aidemo-k8s-26

**本机访问 1.x 网段的路径（重要）**：开发机不在 192.168.1.x 物理网段，**经 ZeroTier 路由进入**（本机路由表 192.168.1.0/24 via 192.168.30.1 dev zt接口，本机.30.97，网关即 .49 那台 iStoreOS，见 .49 记忆）。排障时：ping 不通先怀疑 ZeroTier 链路/中转，而不是目标机。

**本机（Windows Git Bash）密码 SSH 免交互备用方案**：无 sshpass/plink/expect，OpenSSH 10.3 用 SSH_ASKPASS——

```bash
cat > /tmp/askpass.sh <<'EOF'
#!/bin/sh
echo 'REDACTED'
EOF
chmod +x /tmp/askpass.sh
export SSH_ASKPASS=/tmp/askpass.sh SSH_ASKPASS_REQUIRE=force DISPLAY=:0
ssh -o StrictHostKeyChecking=accept-new -o PreferredAuthentications=password,keyboard-interactive -o PubkeyAuthentication=no root@IP '命令'
```

（/tmp 重启即失，每次会话重建；BatchMode 下新主机首次连接必须带 accept-new，否则 Host key verification failed。）
