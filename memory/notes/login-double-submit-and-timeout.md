---
topic: 登录排障（双重提交 / 客户端超时假象）
conclusion: "弹两次"=回车双重提交+拦截器与 store 双 toast 叠加；"服务端成功日志+客户端超时"=成功日志之前的慢 SQL，重放密文证明不了真实路径健康。
source: login-enter-double-submit.md + login-timeout-26-cdc-window.md
last_verified: 2026-11-05
class: mixed
---

## 现状
两类登录排障复盘：① 登录后弹两次"验证码已过期"（2026-10-26 修复）；② "登录接口一直请求超时"（2026-10-27/11-05 两轮排查）。

## 根因
- 双重提交：Login.vue @submit.prevent + 按钮 native-type=submit + 输入框 @keyup.enter → 真实回车=隐式表单提交+keyup.enter 各触发一次 handleLogin，两个并发 POST 带同一 captchaKey，验证码一次性销毁后到者必败（点按钮只 1 个 POST，所以只在回车复现）。
- 双 toast：request.js 响应拦截器与 store 的 catch 各 ElMessage.error 一次。
- 衍生坑：每次回车=1 成功+1 失败，失败副本累加等保锁定计数（Redis login:fail:<username>），反复登录后账号无故锁 30 分钟。
- 超时假象：服务端全程 22s 成功签发 token（权限快照 SQL 19.8s，CDC 全量快照窗口压 MySQL 所致），前端 AUTH 15s 先到 → 用户看到超时；重放旧密文返回"验证码已过期"只能证明链路通，不能证明真实登录路径健康。

## 结论
- 修复模式：handleLogin 顶部 if (loading) return 防重入（同步置位）；失败提示只在拦截器弹一次，store catch 去重。
- 诊断套路：登录超时先看服务端登录请求的 SQL 时间戳差值（selectByUsername / TokenService 权限快照），区分发起端问题与服务端慢；分层 curl 测静态页/actuator/明文拒答速度。
- CDC 全量重导（TRUNCATE+initial snapshot）避开业务使用时段，否则走 sys_* 库的请求都可能被拖过前端超时阈值。
- 等保锁定解锁：Redis DEL login:fail:<username>（5 次锁 30 分钟，成功清零；按 SHA-256(用户名) 维度计时需核实现行实现）。

## 复用条件
- 模式复用：表单防重入、错误提示去重、慢 SQL 定位法、"服务端成功+客户端超时"判读。
- 环境锚点（2026-11-05 快照）：26 环境权限快照 SQL 与 CDC 窗口、admin 密码与 TOTP 配置状态；使用前重新核实。
