# ai-demo-v2 运行镜像（构建上下文 = 仓库根目录）
# 构建：docker build -f ops/docker/Dockerfile -t ai-demo-v2:local .
FROM eclipse-temurin:25-jre

LABEL org.opencontainers.image.title="ai-demo-v2" \
      org.opencontainers.image.description="ai-demo-v2 企业级 AI 原生知识管理平台"

WORKDIR /app
COPY target/*.jar /app/app.jar

EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -Dfile.encoding=UTF-8"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
