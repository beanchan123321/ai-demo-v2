---
topic: 部署运维
conclusion: compose 无 build 段时 build 是静默空操作；bind mount 跟 inode 不跟路径，dist 绝不能 mv 交换
source: deploy-29-build-and-njet-traps.md
last_verified: 2026-10-30
class: mixed
---

# .29 部署链陷阱：compose 假 build、NJet worker 卡死、dist 发版

## 现状

v1 在 192.168.1.29 部署时实锤的部署链陷阱（2026-10-27 起）：

- **坑 1：compose-migrate.json 服务无 build 段** → `docker compose build <svc>` 是静默空操作（无报错无输出，镜像不更新），up --force-recreate 只会用旧镜像重启。jar/dist 传到位、build"成功"、容器跑旧代码（症状：新接口 404）。**正确流程：手动 `docker build --no-cache` + compose up --force-recreate**，并用"新字段/新接口是否存在"验证新代码真的在跑。
- **坑 2：OpenNJet 前端 worker 卡死**（3000 端口 TCP 能连但无响应，容器内零 worker）：根因 A=镜像缺 /usr/local/njet/data 目录，内置 mqtt/mdb 子系统初始化失败 worker 秒死（错误不进 docker logs）；根因 B=容器 restart 残留 data/mosquitto.sock/lock.mdb 陈旧状态。修复=Dockerfile 加 mkdir data + CMD 启动前 rm -f data/*；**force-recreate 丢可写层补丁直接回退坏镜像**（旧容器正常是因运维手补过 data 目录）。
- **ai-admin 容器**：手动 docker run 管理（compose 建的同镜像容器 worker 仍不生，根因未定位）；真实 docroot=/usr/local/njet/html（旧挂载 /usr/share/nginx/html 是无效路径陷阱，挂了 njet 不读）。
- **前端发版（10-30 实锤新坑）**：**绝不能 mv 换目录"交换" dist——bind mount 跟的是旧目录 inode**，mv dist dist.bak 后容器仍读旧 inode（改名的 bak），新 dist 完全不生效（症状：curl 3000 的 index-*.js 哈希不变）。正确做法=dist 目录本体不动，`tar xzf -C dist` 或 `cp -a new/. dist/` 原地覆盖；发版后比对 3000 返回的 asset 哈希与本地 dist/index.html，并提醒用户刷新（3000 对 index.html 发 no-cache，正常 F5 即可）。
- **验证链**：curl `/` 入口 hash → 入口 js 里 grep 路由 chunk 名 → HTTP 取 chunk grep 新代码；vite 产物是反引号字符串，grep 双引号 pattern 会假阴性。

## 根因

- compose 无 build 段 + 旧镜像偶发正常（可写层补丁）→ 表象互相矛盾。
- bind mount 语义按 inode 解析，"换目录"类操作全部失效；容器可写层不是持久层，recreate 即丢失。

## 结论

- .29 后端服务发版：jar scp 到位后必须手动 docker build + force-recreate + 新代码存在性验证。
- NJet 前端异常先查 data 目录与 worker 进程数；错误日志不在 docker logs 里，要去 /proc/net/tcp 看 LISTEN 队列。
- 前端发版=本地 build → tar dist → scp → 原地覆盖内容（不 mv 不换目录）；旧 hashed assets 保留时缓存旧入口的页签仍能跑旧代码，排查"改了没生效"先问是否刷新。
- Redis 读验证码做 CLI 登录：`docker exec ai-redis redis-cli --no-auth-warning -a REDACTED GET captcha:login:<key>`（真实凭据在容器 env，等保轮换过，值已抹除）。

## 复用条件

- compose 部署 + bind mount 发版的任何服务器；NJet/OpenNJet 前端容器。v1 特定：IP、容器名、镜像 tag、路径绑定当时环境（最后验证 2026-10-30）。
