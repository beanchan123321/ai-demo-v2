---
topic: 集成测试环境（Testcontainers）
conclusion: Testcontainers ≥1.21.4 + 本地 mysql:8.4 镜像 + 禁 ryuk + surefire 注入 JWT/SM4 测试密钥；tinyint(1) 要关 tinyInt1isBit。
source: integration-test-env.md
last_verified: 2026-10-23
class: mixed
---

## 现状
Windows 开发机跑 Testcontainers 集成测试（如 admin-log OperationLogIntegrationTest）的环境要点。

## 根因
- Docker Desktop 默认未运行，需先启动。
- testcontainers 1.20.4 的 docker-java 连 Docker Desktop 29.x 的 npipe 时 /info 返回 400 空体（"Could not find a valid Docker environment"），必须 ≥1.21.4。
- Docker Hub 拉不动 → TESTCONTAINERS_RYUK_DISABLED=true 跳过 ryuk 容器；镜像用本地已有 mysql:8.4（生产同版本，勿用 8.0）。
- SecurityProperties 静态块只读 System.getenv("JWT_SECRET"/"SM4_KEY")，yaml 无效 → 靠模块 pom 的 surefire environmentVariables 注入测试值，直接 mvn test 即可。
- MySQL tinyint(1) 默认映射 Boolean：测试容器 jdbcUrl 必须带 tinyInt1isBit=false，否则 ((Number) record.get("status")) 强转炸。

## 结论
完整命令：TESTCONTAINERS_RYUK_DISABLED=true mvn test -pl api/admin-log（模块按需替换）。

## 复用条件
- 环境锚点：Windows 开发机 Docker Desktop；v2 延续同栈（Spring Boot + MyBatis + MySQL 8.4），约定直接适用。
