# ai-demo-v2 运行镜像（构建上下文 = 仓库根目录）
# 构建：docker build -f ops/docker/Dockerfile -t ai-demo-v2:local .
FROM eclipse-temurin:25-jre

LABEL org.opencontainers.image.title="ai-demo-v2" \
      org.opencontainers.image.description="ai-demo-v2 企业级 AI 原生知识管理平台"

WORKDIR /app
# 微服务镜像默认打包 admin-api（2026-11-21 ADV-13 多模块）；其余服务构建时
# 用 --build-arg / 自定义 Dockerfile 指向各自模块 target/*.jar
COPY api/admin-api/target/*.jar /app/app.jar

EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -Dfile.encoding=UTF-8"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
