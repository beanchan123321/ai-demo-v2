---
topic: 信创镜像方案（麒麟 + Dragonwell）
conclusion: 麒麟精简 rootfs 无 wget/shadow-utils，useradd 必须 -m；njet 二进制带 file caps 要 setcap -r；SM4 响应密文不是乱码故障。
source: kylin-xinchuan-images.md
last_verified: 2026-11-04
class: mixed
---

## 现状
Java 微服务镜像切信创栈：银河麒麟 V10 (SP3) 容器底 + Dragonwell 25 tarball（麒麟源 OpenJDK 最高 17/21 不够）；前端 web 服务器切 OpenNJet。

## 根因（麒麟 rootfs 坑）
1. 无 wget → compose CMD-SHELL wget 健康检查全挂（unhealthy 但应用正常）→ 基础镜像内置 wget。
2. 无 shadow-utils → groupadd/useradd command not found。
3. useradd -r 不建 home → Nacos 客户端 logback 写 ${user.home}/logs/nacos 失败 → Logback configuration error 是致命错；useradd 必须 -m。
4. 获取通道：麒麟镜像社区事实标准 macrosan/kylin:v10-sp3 走 dockerproxy.net 代理；Dragonwell 25 用 ghfast.top 代理 GitHub release；官方 yum 源 update.cs2c.com.cn 容器内可用。
5. njet：官方有麒麟 V10 RPM；二进制带 file caps（NET_ADMIN 等 6 项）→ 容器内 exec 直接 EPERM，构建期 setcap -r 清除免 privileged；RPM 布局 /usr/local/njet/{conf,html,logs,modules}，主 conf 是 helper ctrl/broker 特有结构；njet 基线 nginx 1.23，HTTPS 语法用 listen 443 ssl http2（不是 1.25+ 的 http2 on;）。
6. curl 调试 /api/ 的"乱码"=SM4 响应加密密文（X-Encrypt-Type: SM4+BASE64），非故障；浏览器拦截器自动解密。

## 结论
基础镜像 ai-demo/kylin-jre25:25.0.4（FROM kylin:v10-sp3 + yum 依赖 + Dragonwell tarball 带 sha256 校验）；服务镜像模板 useradd -r -m；dist COPY 进镜像后 bind mount 失效，更新前端=重建镜像+force-recreate。基础镜像 tag 不可清理（层靠缓存复现不可靠，误删曾致 6 服务各多一层死 jar）。

## 复用条件
- 模式复用：信创镜像构建与 OpenNJet 配置直接适用 v2 部署。
- 环境锚点（2026-11-04 快照）：1.29/1.26 机器素材路径 /opt/ai-demo/docker-kylin/、代理通道可用性；使用前重新核实。
