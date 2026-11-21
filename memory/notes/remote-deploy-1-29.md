---
topic: 远程 Docker 环境（1.29）部署与排障 runbook
conclusion: bind mount 绑 inode（绝不能 mv/rm 重建目录）；SM4 响应加密是网关 OOM 根因（阈值透传已止血）；堆内存三处同步（仓库 compose/远端 compose/docker update）；Nacos 推送与验证码/TOTP 取 token 法
source: remote-deploy-1-29.md
last_verified: 2026-10-26
class: mixed
---

## 现状

v1 完整运行环境在远程 192.168.1.29（openEuler 22.03，全 docker 容器，/opt/ai-demo）。这是 v1 最高密度的运维经验源；环境实态（IP、密码、凭据、端口政策）2026-10-26 后未验证，使用前必须重核。

## 根因

高频故障模式：bind mount inode 陷阱、JVM 堆配置三处不同步导致重建回退、SM4 响应加密对大 JSON 的 5~7 倍内存放大打穿网关堆、compose 全量 recreate 的依赖竞态、Nacos 注册空窗期 503。

## 结论

**部署模式**
- 前端：dist 已 COPY 进 njet 镜像 → 更新=本地 build → scp dist → 远端重建 ai-demo-ai-admin 镜像 + compose up -d --force-recreate；旧「cp 进挂载目录」流程失效。
- **bind mount 铁律**：绝不能 mv/rm 重建目录本身——容器仍挂旧 inode，失败模式是静默的「磁盘上新的、服务出来旧的」；诊断=容器内 cat index.html 与宿主机对比；tar 包名必须带日期唯一名防解出残留旧文件。
- 后端：本地 mvn package -pl <svc> -am → scp jar → 远端 docker build（FROM 本地基础镜像必须在远端 build）→ compose up；compose-update.json 只管 4 个服务，其余在 compose-migrate.json——改配置先确认服务在哪个文件，且两个文件同名服务段要同步改。

**JVM 内存三处同步**
- compose 的 per-service JAVA_OPTS 会覆盖 Dockerfile ENV；改堆要改 compose env 而非 Dockerfile；任何内存/重启策略改动必须三处同步（仓库 compose、远端 compose、运行容器 docker update）否则重建回退。
- **mem_limit 必须 > Xmx + 非堆**：顶格判据 docker stats MemPerc；触顶后内核内存回收造成所有接口间歇秒级卡死（普通毫秒级接口也超时）。
- Doris FE 堆只认 fe.conf（compose JAVA_OPTS 是死配置被 init 脚本覆盖）；FE RSS 顶格 ≠ 堆需求，先看 capped heap 真实占用再决定加内存；宿主机 /tmp tmpfs 吃物理内存要定期清。

**网关 OOM 根因链（SM4 响应加密）**
- 病灶：filter 全量缓冲 + String(中文≈2×) + hex 输出(2×) + Base64(+1.33×) ≈ 原始 JSON 5~7 倍堆内瞬时占用，且删 Accept-Encoding 禁 gzip；dashboard 并发大 JSON 直接打穿堆。
- 故障形态：死前 GC 假死期在途请求挂起（axios 超时曲线 20ms→4s），进程死期 3000 端口 502——凡 3000 端口 502 先查网关容器是否 Exited。
- **轮询接口在网关死窗口必现 502/超时，是受害者不是病灶**（健康时恒 20ms，勿查它的 SQL）。
- 止血：响应体大小阈值（超限明文透传，前端零改动按 X-Encrypt-Type 头自适应）；根治=密文改原始字节替代 hex（需前端同步）；大响应瘦身（砍长文本列）。
- 诊断方法：docker logs -t | grep 'Terminating due' 对齐 nginx 502 时间戳；ACCESS 日志看耗时基线与空洞；容器内日志是 /dev/stdout 软链，grep/tail 会 hang，必须宿主机 docker logs。

**SM4 链路运维**
- 网关对 POST/PUT 强制 SM4+BASE64（login 已移出白名单）；CLI 加密登录用 curl --data-binary @file（Node fetch 自动加 charset 会被拒）；响应同样加密（按 x-encrypt-type 头解密），「乱码」实为密文非故障。
- 加密开关改 Nacos 后必须 docker restart 网关（@ConfigurationProperties 不随 RefreshEvent rebind）；Nacos 推送：POST /nacos/v1/auth/login 拿 accessToken → POST /nacos/v1/cs/configs，回读有几秒异步延迟。
- 免登录拿 token 正解：JWT=HS512、签名密钥=SHA-512(JWT_SECRET 原始字节)，claims {userId,username,sub:String(userId),iat,exp} 本地签发即可过网关（权限仍查 Redis）。e2e 验证码明文在 Redis captcha:login:<key>（TTL 120s）。

**环境实态与凭据（全部已轮换/抹除，用前重核）**
- MySQL/Doris root 密码=.env（容器 env MYSQL_ROOT_PASSWORD 是旧的，docker exec 里读会 Access denied——宿主机 source /opt/ai-demo/.env 后再 exec）；SM4 传输密钥已轮换（旧 hex 值作废）；Redis 已设 requirepass；admin 密码未知勿盲试防锁号；sysadmin 无 TOTP。
- 端口政策（10-25）：定位开发服务器，端口全 0.0.0.0，认证已就位；业务服务直连可伪造网关身份头绕过——开发可接受，上线前必须恢复收敛。ES/Milvus/MinIO/etcd 无认证，等保测评前必须处理。

**前端与浏览器坑**
- 剪贴板：navigator.clipboard 在 http 非 secure context 是 undefined → 统一 copyText() 降级封装。
- 全局字号：style.css :root 18px 是模板残留，「某处字太大」先查漏设 font-size。
- 分辨率自适应：媒体组件尺寸一律 calc(Npx * var(--comp-adj))；perl 批量替换 px 的 lookbehind 陷阱（150px→1calc(50px)）要用 (*SKIP)(*F)；setViewportSize 不触发 resize 事件要手动 dispatch。
- dashboard 请求量治理：dataset 元数据 sessionStorage TTL + in-flight 合并扛 F5；浏览器性能计数用 performance.getEntriesByType('resource')。
- **njet 瞬态无 worker**：compose force-recreate 后偶发 worker=0、3000 端口全 hang、logs 全空；处理顺序 restart → kill+force-recreate → rm -f + up；前端更新后必须验 worker 数。

**compose 运维**
- 全量 --force-recreate 会把 mysql/nacos/redis 重建为 Created 不启动（依赖竞态）→ 分两步：先中间件等 healthy 再业务服务；容器 recreate 后 Nacos 注册空窗几十秒 503 属正常。
- auth:permissions:<userId> 缓存 TTL 固定且只在登录时写入，过期/丢失后全接口 403（日志特征 apiPaths=[]），重新登录即重建。
- 大屏保存 5s 默认超时不够（300KB body 1~4.6s）→ panel/save 单独 60s 档；XSS 过滤对大 base64 误报 → panel 路径 bypass + 前端上传白名单双保险；sm-crypto 纯 JS 加密 ~8s/1.5MB 属正常勿误判超时。
- mvn -T 1C 全量编译需 MAVEN_OPTS=-Xmx2g，挂了用 -pl 多模块补建。

## 复用条件

- v2 部署到远程 docker 环境时按此 runbook 对照：bind mount inode 铁律、三处同步、OOM 诊断链、Nacos 推送方法、compose 竞态两步起。环境值（IP/凭据/端口）一律重核当前实态。
