# compose-baseline-v2

## 主题
v2 基础服务 Compose 编排（ADV-125）落地模式与陷阱

## 结论
- MySQL 官方镜像只对 init 目录的 .sh 做 shell 展开，.sql 里的环境变量按字面量入库；凡需要 ${VAR} 的账号授权必须写成 04-users.sh 这类 shell 脚本。
- compose 服务引用的 Dockerfile 必须先存在，且 .dockerignore 会吞掉 target/*.jar；要么放行 target 目录，要么镜像构建改走显式 COPY 仓库根路径（ops/docker/Dockerfile.admin-* 用的就是后者）。
- 数据栈/可观测性服务挂 compose profiles（data-stack / optional-observability），默认 up 只拉基础 9 服务；profiles 服务里的 required 插值变量在全量 config 校验时仍需提供，属 compose 语义不是配置错误。
- v2 无 data-warehouse/data-bi 模块，编排不能照抄 V1 服务清单；以根 pom.xml 模块清单为准裁剪。
- Nacos 3.1.1 鉴权下，Spring Cloud 客户端凭据要显式传 SPRING_CLOUD_NACOS_{DISCOVERY,CONFIG}_{USERNAME,PASSWORD}，v2 各 application.yaml 没有占位符，靠环境变量覆盖 localhost 默认值。
- compose 文件放 ops/ 时 .env 也放 ops/（compose 从编排文件所在目录读取）；宿主端口统一 1808x/1xxxx 高位段避开本机既有栈，全部绑 127.0.0.1。
- MySQL 镜像 MYSQL_USER 只建一个业务账号；多账号（ai_user_log、nacos）要走 init 脚本显式 CREATE USER+GRANT。

## 来源
ADV-125 实现 + V1 docker-compose.yml 对照 + devops 子单元两次 429 中断后主控接管收尾的过程记录（.artifacts/agent-system/ADV-125/verification.md）

## 最后验证
2026-11-22（docker compose config --services exit=0，默认 9 服务）
