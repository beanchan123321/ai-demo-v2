# ai-demo-26 全链路 JMeter 性能测试

生成：2026-11-07（ZCode）。采样器路径取自 `ai-admin/src/api/*` 真实调用，经网关 ${HOST}:30080 回放；前端静态页组直打 njet 30000。

## 文件
- `ai-demo-26-loadtest.jmx`：主测试计划（3 线程组：认证读混合 20 采样器 / 匿名白名单 / 前端静态页）
- `run-smoke.sh`：冒烟（每线程组 1 线程 30s，校验 token 与路径有效性）
- `run-load.sh`：正式压测（参数可覆盖）

## 运行前必读
1. **TOKEN 必填**：浏览器登录 https://192.168.1.26:30443 后 F12 → Application → Local Storage → `token` 复制，命令行 `-JTOKEN=<token>` 注入。JWT 有效期见 payload.exp（约 3.5h），过期后重新登录获取。
2. **勿压登录/验证码提交**：失败 5 次锁 15 分钟；验证码一次性。匿名组的 captcha 是"生成"接口（无害），绝不能 POST login。
3. 26 为开发服务器，建议窗口：工作日下班后或周末；SM4 下行加密对大响应（日志/审计列表）CPU 开销大，TARGET_RPS 从 20 起步观察再上调。
4. 结果文件 `-JRESULT_FILE=run1.jtl` 每轮独立，JMeter GUI 打开 Aggregate Report 可视化。

## 运行（本机装 JMeter 5.6+）
```bash
# 冒烟（校验 token/路径，1 线程 × 30s）
./run-smoke.sh <TOKEN>
# 正式（默认 20 线程 / 300s / 目标 50 RPS）
./run-load.sh <TOKEN> [THREADS] [DURATION] [TARGET_RPS]
# 例：50 线程 10 分钟 80 RPS
./run-load.sh <TOKEN> 50 600 80
```

## 观察对照
- 11-06 在 1.29 的基线：全功能 20.6 RPS、p50=39ms、p95≈200ms、日志分页 50 并发崩 —— 26（48 核）预期显著更优；
- 压测期间另开 `kubectl top pods -n ai-demo` 与 `doris-be/fe`、`ai-mysql` CPU 观测；网关限流 100 RPS/IP，超过将出现 429。
- 已知勿惊：/metric/alarm-record 前端偶发错误边界（后端接口 200，前端竞态）；MQ broker busy 偶发丢操作日志。
