-- SEC-018/N5：三张日志表补 request_id varchar(64)（与 init.sql 生产 DDL 对齐）
-- Test schema for admin-log integration tests
CREATE DATABASE IF NOT EXISTS sys_user_log DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE sys_user_log;

CREATE TABLE IF NOT EXISTS user_operation_log (
  id bigint(20) NOT NULL COMMENT '主键ID',
  message_id varchar(40) DEFAULT NULL COMMENT 'RocketMQ消息ID (消费幂等去重键)',
  module varchar(50) NOT NULL,
  operation varchar(50) NOT NULL,
  description varchar(255) DEFAULT NULL,
  http_method varchar(10) DEFAULT NULL,
  request_uri varchar(255) DEFAULT NULL,
  request_params text DEFAULT NULL,
  execution_time bigint(20) DEFAULT NULL,
  status tinyint(1) DEFAULT 1,
  error_msg text DEFAULT NULL,
  operator_id bigint(20) DEFAULT NULL,
  operator_name varchar(50) DEFAULT NULL,
  ip varchar(50) DEFAULT NULL,
  request_id varchar(64) DEFAULT NULL COMMENT '网关请求ID',
  is_audit tinyint(1) NOT NULL DEFAULT 0 COMMENT '是否属于等保审计事件(0:否,1:是)',
  risk_level varchar(16) NOT NULL DEFAULT 'LOW' COMMENT '风险等级(LOW/MEDIUM/HIGH)',
  resource_type varchar(64) DEFAULT NULL COMMENT '操作对象类型',
  resource_id varchar(64) DEFAULT NULL COMMENT '操作对象主键或业务标识',
  before_value text DEFAULT NULL COMMENT '变更前关键快照(已脱敏)',
  after_value text DEFAULT NULL COMMENT '变更后关键快照(已脱敏)',
  trace_id varchar(64) DEFAULT NULL COMMENT '全链路追踪ID',
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_message_id (message_id),
  KEY idx_request_id (request_id),
  KEY idx_is_audit_create_time (is_audit, create_time),
  KEY idx_trace_id (trace_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS access_audit_log (
  id bigint(20) NOT NULL,
  message_id varchar(40) DEFAULT NULL COMMENT 'RocketMQ消息ID (消费幂等去重键)',
  user_id bigint(20) DEFAULT NULL,
  username varchar(50) DEFAULT NULL,
  access_uri varchar(500) NOT NULL,
  http_method varchar(10) DEFAULT NULL,
  required_perm varchar(100) DEFAULT NULL,
  ip varchar(50) DEFAULT NULL,
  user_agent varchar(500) DEFAULT NULL,
  status_code int DEFAULT NULL,
  execution_time bigint DEFAULT NULL,
  success tinyint(1) DEFAULT NULL,
  log_type varchar(32) DEFAULT 'ACCESS',
  service_name varchar(100) DEFAULT NULL,
  request_id varchar(64) DEFAULT NULL COMMENT '网关请求ID',
  query_string text DEFAULT NULL,
  error_message text DEFAULT NULL,
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_message_id (message_id),
  KEY idx_request_id (request_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS operation_exception_log (
  id bigint(20) NOT NULL,
  message_id varchar(40) DEFAULT NULL COMMENT 'RocketMQ消息ID (消费幂等去重键)',
  module varchar(50) DEFAULT NULL,
  operation varchar(50) DEFAULT NULL,
  description varchar(255) DEFAULT NULL,
  http_method varchar(10) DEFAULT NULL,
  request_uri varchar(255) DEFAULT NULL,
  request_params text DEFAULT NULL,
  exception_type varchar(255) DEFAULT NULL,
  exception_message text DEFAULT NULL,
  stack_trace longtext DEFAULT NULL,
  operator_id bigint(20) DEFAULT NULL,
  operator_name varchar(50) DEFAULT NULL,
  ip varchar(50) DEFAULT NULL,
  request_id varchar(64) DEFAULT NULL COMMENT '网关请求ID',
  is_audit tinyint(1) NOT NULL DEFAULT 0 COMMENT '是否属于等保审计事件(0:否,1:是)',
  risk_level varchar(16) NOT NULL DEFAULT 'LOW' COMMENT '风险等级(LOW/MEDIUM/HIGH)',
  resource_type varchar(64) DEFAULT NULL COMMENT '操作对象类型',
  resource_id varchar(64) DEFAULT NULL COMMENT '操作对象主键或业务标识',
  before_value text DEFAULT NULL COMMENT '变更前关键快照(已脱敏)',
  after_value text DEFAULT NULL COMMENT '变更后关键快照(已脱敏)',
  trace_id varchar(64) DEFAULT NULL COMMENT '全链路追踪ID',
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_message_id (message_id),
  KEY idx_request_id (request_id),
  KEY idx_is_audit_create_time (is_audit, create_time),
  KEY idx_trace_id (trace_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Note: admin_audit_log 已于 2026-12-03 下线清理。

CREATE TABLE IF NOT EXISTS log_dead_letter (
  id bigint(20) NOT NULL,
  topic varchar(100) NOT NULL,
  consumer_group varchar(100) DEFAULT NULL,
  message_body text,
  fail_reason varchar(1000) DEFAULT NULL,
  create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  -- 对齐生产 DDL（mysql/init/init.sql）：死信重放链路 LogDeadLetterMapper 依赖 replay_time/replay_result
  replay_time datetime DEFAULT NULL COMMENT '重放完成时间（NULL=待重放）',
  replay_result varchar(200) DEFAULT NULL COMMENT '重放结果摘要（含MQ msgId）',
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
