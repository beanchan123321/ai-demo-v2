# ADV-129 V1 前端切换、SM4 双向加密与 permCodes 形状坑

| 项 | 内容 |
| --- | --- |
| 来源 | Bean 会话 2026-11-24（ADV-129，五轮迭代收口） |
| 最后验证 | 2026-11-24（Playwright 全链路 + 网关真实响应探针） |

## 核心坑与结论

### 1. 登录响应 permCodes 形状不一致（本轮最大坑）

V2 有两种登录响应形状，前端消费时必须双形状兜底：

- `/admin/user/login`（SysUserController）返回 `LoginVO`：
  `{ token, refreshToken, user: { ..., permCodes, apiPaths, menuPaths }, mustChangePwd }`
  —— 权限三列表在 **data.user 里**，不在顶层。
- `/auth/*`（admin-auth AuthController，refresh 等接口）返回 Map：
  `{ token, refreshToken, userId, username, permCodes, apiPaths }` —— 在顶层。

V1 web-v1 `Login.vue#applyLogin` 原写 `permCodes: data.permCodes || []`，
对 LoginVO 形状永远拿到空数组 → 路由守卫 `meta.perm` 全拦 → 微服务管理/数据源/BI
页面全被弹回 dashboard「没有操作权限」。Redis 快照 `auth:permissions:{userId}` 完好、
后端链路完好，坑纯在前端。修复：`data.user?.permCodes ?? data.permCodes ?? stored ?? []`
三形状兜底（apiPaths/menuPaths 同理）。

### 2. SM4 双向加密配置（跑通验收的钥匙）

- 网关 SM4 key：`072826de1f5686fcc0384c4928d61e0c`（compose env `SM4_KEY`），
  前端 Vite 构建期 `VITE_SM4_KEY` 必须同值。
- 响应加密：网关 `Sm4ResponseEncryptFilter`（Nacos `aidemo.security.sm4-response-encryption`，
  改后需重启网关，不热生效）。报文 = Base64(ivHex32 + cipherHex + macHex64)。
- 请求加密：除登出白名单外所有写请求强制加密；登录请求体也是密文（Content-Type: text/plain）。
- EtM：HMAC-SM3，MAC 输入是 hex 串的 ASCII 字节，密钥 = sm3(key + "aidemo-sm4-mac")。
- 验证码 `captcha:login:{key}` 在 Redis GET 可拿到明文，无头浏览器验证可直接读取。

### 3. Playwright 无头验证（可复用模板）

脚本 `.artifacts/adv129/verify-submenus.cjs` 与 `probe-login.cjs`：

- chromium 用 `ms-playwright/chromium-1255/chrome-win64/chrome.exe`（不是 headless_shell）。
- 必须用 **.cjs 后缀**（根 package.json `"type":"module"`）。
- exec 输出会丢，一律 `fs.writeFileSync` 落文件再 Get-Content。
- 验证码解密 + Redis 取码 + localStorage dump 三件套，登录后可断言任意路由落点。

### 4. MySQL 容器中文 SQL 必须走文件，不能走命令行

`docker exec mysql -e "UPDATE ... '中文'"` 中文会双重编码写坏（如「BI看板」→「BIçœ‹æ¿」）。
正确做法：apply_patch 写 UTF-8 SQL 文件 → `docker cp` 进容器 →
`mysql --default-character-set=utf8mb4 < /tmp/xx.sql`。检查用 `HEX(menu_name)` 最可靠。

### 5. Vite 改 Login.vue 后浏览器可能仍跑旧代码

本轮 patch 落盘后 Playwright 验证仍是旧行为，重跑一次「现象一模一样」先怀疑
**dev server 没吃到新代码**：杀掉 vite 进程重启（`npm run dev`，tty 会话），
再跑验证即生效。遇到「改了没效果」时，重启 vite 一次是零成本的第一步。

### 6. 菜单/权限治理落库清单（已完成口径）

- 数据源/数据集迁到数据仓库(850)下；857 改名「BI看板」、858 改名「BI看板管理」；
  25 菜单 + 93 权限逻辑删除，角色关联物清；种子脚本 `ops/mysql/init/08-menu-governance.sql` 幂等。
- 微应用切分按「数据一致」口径：sys_micro_app 五个应用名/描述已对齐 BI 看板等新口径，
  web-v1 shell 无 Federation 代码改动。
- 收尾流程：改 SQL → 清 Redis `auth:permissions:{userId}` → 重新登录生成新快照。
