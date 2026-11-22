@echo off
cd /d %~dp0
"C:\Program Files\Java\jdk-25\bin\java.exe" -jar target\admin-gateway-1.0-SNAPSHOT.jar --server.port=8080 > C:\Users\Administrator\gateway.log 2>&1
