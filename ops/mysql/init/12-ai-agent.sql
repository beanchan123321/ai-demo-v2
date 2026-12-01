-- =====================================================================
-- 12-ai-agent.sql
-- ai_agent 微服务专用库空库初始化脚本（与 Flyway V1 保持一致）
-- 账号授权见 ops/mysql/init/04-users.sh（ai_agent_user）
-- =====================================================================
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS ai_agent DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE ai_agent;
