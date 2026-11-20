# JMeter 性能测试（ai-demo-v2）

计划文件 `ai-demo-v2-loadtest.jmx` 从 v1（`IdeaProjects4/ai-demo`，只读参考）拷来，目标地址与并发通过 `-J` 注入，不改计划本体。

## 运行

```powershell
pwsh scripts\run-jmeter.ps1 -TargetHost localhost -Port 8080 -Duration 60 -Threads 5
# 需要登录态时才传 token
pwsh scripts\run-jmeter.ps1 -Threads 20 -Duration 300 -Token "<jwt>"
```

- 默认 JMeter 目录 `D:\data\tools\apache-jmeter-5.6.3`，可用 `-JmeterHome` 指定。
- 脚本直接用 `java -jar ApacheJMeter.jar`，绕开 PATH 上失效的旧 JRE；`JAVA_HOME` 指向 JDK 25。
- 产物落在 `.artifacts/jmeter/results/`（`.jtl` + HTML 报告），不进仓库。

## 注意

- 不要压登录/验证码提交接口，失败多次会锁账号。
- 匿名线程组已置 0 线程，先跑匿名冒烟再逐步加并发。
- 报告入口：`.artifacts/jmeter/results/report-<时间戳>/index.html`。
