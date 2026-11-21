---
topic: MQ 死信风暴复盘与告警节流
conclusion: MQ 契约改动必须两端同步；框架层类型转换失败绕过业务兜底直进死信；告警要同源节流。
source: log-mq-format-mismatch.md
last_verified: 2026-10-24
class: pattern
---

## 现状
并行会话分别改 MQ 生产端与消费端导致死信风暴：365 条死信告警刷屏（已修复）。

## 根因
生产端发单个 JSON 对象（asyncSend(payload=String)），消费端批量消费改造只改成 RocketMQListener<List<String>> → rocketmq-spring 框架层 doConvertMessage 对单对象直接抛"cannot convert to List<String>"（到不了 onMessage 里的 poison 处理）→ 重试耗尽进死信 → 每条死信触发告警落库刷屏。教训：并行会话改 MQ 契约必须两端同步；框架层类型转换失败会绕过业务层兜底。

## 结论
- 修法（String 监听双格式分流）：消费端统一 RocketMQListener<String> + splitMessages() 分流（[ 开头按数组 readValue，{ 开头包装单元素批），poison/死信路径不变——只需重传消费端服务，避免生产端大范围重发。
- 防复发：告警同源节流——source+alertType+topic 为 key，5 分钟窗口内重复告警丢弃（进程重启重置可接受）。
- 排查信号：死信表 fail_reason="重试耗尽(reconsumeTimes=3)"；消费端日志特征 "cannot convert message to java.util.List<java.lang.String>"。
- 传输坑：scp 批量推送前目录必须在远端先建（目标目录不存在时新版 SFTP scp 报 Exit status 0 但只传 3KB 协议开销，静默假成功）。

## 复用条件
- 纯模式知识；MQ 契约演进、死信告警设计、运维传输手法均适用。
