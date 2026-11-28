# 浏览器端到端冒烟：storageState 凭据与真实登录重建

> 主题：Playwright storageState 冒烟测试的凭据构造陷阱与会话重建链路
> 来源：ADV 顶栏「未知」修复复测（2026-11-25）
> 最后验证：2026-11-25

## 雪花 ID 精度陷阱（gen-jwt 手工构造 payload）

- bean2 等真实账号的 userId 是 19 位雪花 ID（如 378852044603129856），超过 JS Number 安全整数（2^53-1）。
- `JSON.stringify({ userId: 378852044603129856 })` 会静默舍入为 ...860，JWT 签名正确但后端按错误 ID 查权限快照 → 401。
- 正确做法：payload JSON 用字符串常量拼接，或写成字符串（后端 JwtService.getUserId 是 `(Long) claims.get(...)`，必须是数字字面量不能是字符串——所以只能字符串拼接保持精确）。
- userInfo 的 localStorage 快照 id 用字符串没问题：LoginVO 的 Long id 经 Jackson3 ToStringSerializer 序列化后本来就是字符串，前端所有地方都按字符串处理。

## 修改密码冒烟的副作用管理

- `POST /admin/user/password` 是真实写库接口，冒烟测试提交后：
  1. MySQL password 哈希变更（pwd_reset_time 更新）；
  2. admin-auth 成功改密后主动删除该 userId 的 `auth:permissions:{userId}` 快照 + 拉黑 token（`token:blacklist:{jwt}`）。
- 后果：测试用的 storageState 立即失效，同批次后续依赖该会话的测试全部 401。
- 防范：冒烟脚本只验证「请求发出」（page.waitForRequest 捕获 URL）或「表单可填」，**不点提交按钮**；若必须完整走提交，先备份 sys_user.password 列并准备恢复 SQL。

## 会话重建：真实登录链路（不能只靠手工注入 Redis）

- permissions 快照被删后，手工 SET Redis 不够：快照内容来自登录时序（角色→权限→菜单→mustChangePwd 聚合），手工构造易漏字段。
- 真实登录链路（脚本见 .tmp-shots/login-refresh.cjs，2026-11-25 实测可用）：
  1. `GET /api/admin/user/captcha` → 响应是 SM4 加密 base64（网关响应加密在本环境**实际开启**，与 Sm4ResponseEncryptFilter 注释「默认关闭」不符——Nacos 开关已打开）；
  2. 解密拿 captchaKey → `docker exec ai-v2-redis redis-cli GET captcha:login:{key}` 读答案（TTL 120s，一次性销毁）；
  3. `POST /api/admin/user/login`：请求体 SM4 加密（`Base64(ivHex + cipherHex + macHex)`，EtM HMAC-SM3，macKey = sm3(SM4_KEY + 'aidemo-sm4-mac')），Content-Type: text/plain + X-Encrypt-Type: SM4+BASE64；
  4. 响应同样 SM4 加密，需解密后解析 Result<LoginVO>；
  5. 成功后 Redis 自动重建 `auth:permissions:{userId}`、`auth:last-active:{userId}`（Lua 原子续期）、`auth:refresh:{uuid}`。
- 登录失败 IP 维度限速（SEC-027）：连续失败会锁 IP，重建脚本失败后别狂试。

## 环境路径备忘

- sm-crypto 包在 `web/node_modules/sm-crypto`，仓库根 cwd 的 Node require 解析不到——用绝对路径 require。
- Playwright chromium 在 `C:/Users/Administrator/AppData/Local/ms-playwright/chromium-1255/chrome-win64/chrome.exe`（launch 不指定 executablePath 时用默认下载版本也行，见 smoke-round3.cjs）。
- SM4_KEY / JWT_SECRET / REDIS_PASSWORD / MYSQL 密码都在 `ops/.env`，脚本直接读该文件而不是硬编码。
- 冒烟产物统一落 `.tmp-shots/`（仓库已忽略），不进 git。
