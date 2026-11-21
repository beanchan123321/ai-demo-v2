---
topic: 安全合规
conclusion: 断网审计要区分"应用外呼"与"浏览器自身流量"；断网后唯一隐性依赖是时钟（TOTP ±30s）
source: air-gap-audit.md
last_verified: 2026-10-24
class: mixed
---

# 断网外网依赖审计方法与结论

## 现状

v1 2026-10-24 服务器物理断网前的完整审计（报告入库 `docs/断网运行外网依赖审计.md`，commit 55c307d）：

- **前端零外网依赖（实测）**：9 个页面 PerformanceObserver 逐页巡检 0 外网请求；dist 静态扫描无真实外链（`dashscope`=AI 模型中心下拉选项值、`smtp.qq.com`=邮件通道表单 placeholder，均非请求；字体全 data-URI/系统字体；geo 数据本地）。**用户在 DevTools 看到的"前端很多请求外网"实际是浏览器自身后台流量**（Chrome 更新/安全浏览/扩展）。
- **后端**：已部署 10 服务运行时无外呼（data-warehouse 的 dashscope 是 AI 配置生成，AI_API_KEY=disabled 自动降级；无启用 SMTP 通道）。knowledge-base/ai-agent/rag-engine 未部署（其 dashscope/opensearch 配置不生效；部署时无 key 自动降级 Mock）。
- **断网后唯一隐性依赖 = 时钟**：TOTP 双因素要求服务器与验证器 ±30s 内一致 → 断网后需内网 NTP（chronyd）或定期人工校时。
- **条件性依赖（仅运维期）**：镜像重建需 Kylin yum/OpenNJet RPM/Dragonwell/基础镜像（本地已缓存，新拉需外网或内网 registry）；ZeroTier 部署通道依赖外网根服务器（断网后跨网段部署改直连/物理拷贝）；HTTPS 自签证书本地生成无外依。

## 根因

浏览器自身的更新/安全浏览/扩展流量与页面请求混在同一 DevTools 面板里，不做"请求发起者"分组就会被误判为应用外呼；时钟是唯一没有"依赖清单"心智的隐性依赖，TOTP 校验窗口让它从无感变成登录阻断。

## 结论

- 遇"前端很多请求外网"的报告，先让用户按 Domain 分组看请求发起者（Initiator），区分浏览器后台流量与页面请求。
- 断网部署前审计清单：前端 dist 静态扫外链 + 页面 PerformanceObserver 实测 + 后端配置外呼项（AI/SMTP/registry）+ 时钟同步方案（内网 NTP）+ 运维期条件依赖（镜像源、部署通道）。
- TOTP 登录报"动态码错误"先查时钟偏差（>30s 即失效），再查验证器与服务器 NTP。

## 复用条件

- 内网/信创/物理隔离环境的上线审计；TOTP 双因素系统的离线运维。
- v1 特定事实：9 页面清单、已部署服务清单、ZeroTier 通道细节绑定当时环境，复用前重新核实。
