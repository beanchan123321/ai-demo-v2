@echo off
cd C:\Users\Administrator\IdeaProjects4\ai-demo\gateway\admin-gateway
"C:\Program Files\Java\jdk-25\bin\java.exe" -jar target\admin-gateway-0.0.1-SNAPSHOT.jar --server.port=8080 > C:\Users\Administrator\gateway.log 2>&1
