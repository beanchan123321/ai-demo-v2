---
topic: sca-boot4-nacos-prefix-migration
conclusion: SCA 2025.1.0.0 在 Boot 4 配置数据模式下 config 侧 Nacos 凭据前缀迁移为 spring.nacos.*，discovery 侧仍用 spring.cloud.nacos.discovery.*；NACOS_USERNAME/PASSWORD 环境变量不生效
source: LOCAL-ADV-BOOT42 Boot 4.2 升级冒烟实测（ADV-104）
last_verified: 2026-11-22
class: pattern
---

# SCA + Boot 4 的 Nacos 前缀迁移（config 与 discovery 不对称）

## 现状

SCA 2025.1.0.0 接入 Boot 4.x 时，Nacos 相关配置前缀分裂：config 侧（NacosConfigDataLocationResolver）经 NacosPropertiesPrefixer 默认绑定 spring.nacos.*，discovery 侧属性类仍绑定 spring.cloud.nacos.discovery.*。NACOS_USERNAME / NACOS_PASSWORD 环境变量在新版不生效，需按上述前缀显式注入。

## 根因

SCA 尚未发布 Boot 4.2 官方适配声明（Central 最新 2025.1.0.0），config 加载走 Boot 4 config data 机制后前缀处理源码已改，discovery 绑定类未同步迁移，两侧不对称。

## 结论

Boot 4 + SCA 项目运行时注入凭据必须同时提供 spring.nacos.username/password 与 spring.cloud.nacos.discovery.username/password；NACOS_* 环境变量路径已失效。compose / K8s 部署文件中旧前缀与新环境变量口径都要按新前缀修正，改动后必须冒烟验证注册与配置加载双向可用。

## 复用条件

任何 SCA 2025.1.x + Spring Boot 4.x 的服务启动、部署配置编写或排障（启动后 Nacos 注册失败 / 配置拉不到，先查前缀分裂再查网络与凭据）。
