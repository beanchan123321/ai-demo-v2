# 健康检查真实任务规格

任务 ADV-12-HEALTH，Workflow bug-fixing。现有 smoke 以HTTP<500判成功，将401/404误判健康；本次复用现有Playwright请求用例，改为精确200/application-json/UP。

AC见 agents/tasks/ADV-12-HEALTH.json。先以原用例与404响应复现，再在同一真实命令入口验证健康正例和6类异常响应。测试使用本地随机端口，无外部服务；随后对现有JDK25应用核实健康和Prometheus指标，不新增API/依赖。

真实用例报告与命令退出码保存.artifacts/agent-system/health-regression；构建/运行证据见最终报告。无Vue页面、无业务模块/真实中间件，不宣称完成它们的验收。

