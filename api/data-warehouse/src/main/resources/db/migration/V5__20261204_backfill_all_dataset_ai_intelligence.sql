-- ============================================================================
-- V5: 补全全量活跃数据集的 AI 智能元数据（ADV-182）
-- 确保所有 22 个数据集均具备 dw_dataset_digest / dw_dataset_field_meta / dw_dataset_recommend，
-- 使 AI Agent 与 Ontology 可直接获知每个数据集的分组维度、条件搜索字段、枚举值与指标口径。
-- 幂等：WHERE NOT EXISTS。
-- ============================================================================

-- 1) 补齐缺失的 dw_dataset_digest（4 个数据集）
INSERT INTO `dw_dataset_digest` (`id`, `dataset_id`, `summary`, `row_count_estimate`, `time_range`, `update_frequency`, `data_domain`)
SELECT 2026120400000005001, 386105124314939392, '角色组主数据（ads_ont_role_group），包含启用状态、所属部门（NULL表示全局通用角色组）与排序，供权限治理与角色组按部门/状态分组统计。', 0, '全量', '300s', 'rbac'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_digest` WHERE `dataset_id` = 386105124314939392);
INSERT INTO `dw_dataset_digest` (`id`, `dataset_id`, `summary`, `row_count_estimate`, `time_range`, `update_frequency`, `data_domain`)
SELECT 2026120400000005002, 386149550366130176, '平台操作日志（ads_ont_operation_log），记录各业务模块请求操作、耗时、结果状态与操作人，支持按模块/操作类型/状态分组与时间窗口排查。', 0, '近90天', '300s', 'log'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_digest` WHERE `dataset_id` = 386149550366130176);
INSERT INTO `dw_dataset_digest` (`id`, `dataset_id`, `summary`, `row_count_estimate`, `time_range`, `update_frequency`, `data_domain`)
SELECT 2026120400000005003, 386149559488741376, '平台异常日志（ads_ont_exception_log），记录接口异常类型、错误消息、请求URI与操作人，支持按异常类型/模块/URI分组统计。', 0, '近90天', '300s', 'log'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_digest` WHERE `dataset_id` = 386149559488741376);
INSERT INTO `dw_dataset_digest` (`id`, `dataset_id`, `summary`, `row_count_estimate`, `time_range`, `update_frequency`, `data_domain`)
SELECT 2026120400000005004, 386149562730938368, '网关与接口访问审计日志（ads_ont_access_log），记录访问URI、HTTP方法、所需权限码、状态码与耗时，支持按服务/状态码/成功与否分组分析。', 0, '近90天', '300s', 'log'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_digest` WHERE `dataset_id` = 386149562730938368);

-- 2) 补齐缺失的 dw_dataset_field_meta（按 (dataset_id, field_name) 幂等补齐）
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005101, 386149550366130176, 'id', '日志ID', NULL, NULL, 0, 1, '操作日志主键ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005102, 386149550366130176, 'module', '业务模块', NULL, NULL, 0, 1, '所属业务模块名称'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'module');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005103, 386149550366130176, 'operation', '操作类型', NULL, NULL, 0, 1, '操作名称或动作类型'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'operation');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005104, 386149550366130176, 'description', '操作描述', NULL, NULL, 0, 0, '操作详情说明'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'description');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005105, 386149550366130176, 'http_method', 'HTTP方法', NULL, '["GET","POST","PUT","DELETE"]', 0, 1, 'HTTP请求方法'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'http_method');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005106, 386149550366130176, 'request_uri', '请求URI', NULL, NULL, 0, 1, '接口请求路径'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'request_uri');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005107, 386149550366130176, 'execution_time', '执行耗时(ms)', NULL, NULL, 0, 0, '接口处理耗时（毫秒）'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'execution_time');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005108, 386149550366130176, 'status', '执行状态', NULL, '{"1":"成功","0":"失败"}', 0, 1, '操作结果状态'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'status');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005109, 386149550366130176, 'error_msg', '错误信息', NULL, NULL, 0, 0, '失败时的错误摘要'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'error_msg');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005110, 386149550366130176, 'operator_id', '操作人ID', NULL, NULL, 0, 1, '操作人用户ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'operator_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005111, 386149550366130176, 'operator_name', '操作人', NULL, NULL, 0, 1, '操作人用户名'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'operator_name');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005112, 386149550366130176, 'ip', '客户端IP', NULL, NULL, 1, 0, '请求来源IP地址'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'ip');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005113, 386149550366130176, 'request_id', '请求TraceId', NULL, NULL, 0, 1, '全链路请求追踪ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'request_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005114, 386149550366130176, 'create_time', '操作时间', NULL, NULL, 0, 1, '日志记录创建时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149550366130176 AND `field_name` = 'create_time');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005115, 386149559488741376, 'id', '异常日志ID', NULL, NULL, 0, 1, '异常日志主键ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005116, 386149559488741376, 'module', '业务模块', NULL, NULL, 0, 1, '所属业务模块名称'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'module');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005117, 386149559488741376, 'operation', '操作类型', NULL, NULL, 0, 1, '触发异常的操作名称'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'operation');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005118, 386149559488741376, 'description', '操作描述', NULL, NULL, 0, 0, '操作说明'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'description');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005119, 386149559488741376, 'http_method', 'HTTP方法', NULL, '["GET","POST","PUT","DELETE"]', 0, 1, 'HTTP请求方法'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'http_method');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005120, 386149559488741376, 'request_uri', '请求URI', NULL, NULL, 0, 1, '异常接口路径'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'request_uri');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005121, 386149559488741376, 'exception_type', '异常类型', NULL, NULL, 0, 1, 'Java异常类名或错误分类'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'exception_type');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005122, 386149559488741376, 'exception_message', '异常消息', NULL, NULL, 0, 0, '异常摘要信息'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'exception_message');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005123, 386149559488741376, 'operator_id', '操作人ID', NULL, NULL, 0, 1, '触发异常的操作人ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'operator_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005124, 386149559488741376, 'operator_name', '操作人', NULL, NULL, 0, 1, '操作人用户名'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'operator_name');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005125, 386149559488741376, 'ip', '客户端IP', NULL, NULL, 1, 0, '请求来源IP地址'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'ip');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005126, 386149559488741376, 'request_id', '请求TraceId', NULL, NULL, 0, 1, '全链路请求追踪ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'request_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005127, 386149559488741376, 'create_time', '发生时间', NULL, NULL, 0, 1, '异常发生时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149559488741376 AND `field_name` = 'create_time');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005128, 386149562730938368, 'id', '审计日志ID', NULL, NULL, 0, 1, '访问审计主键ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005129, 386149562730938368, 'user_id', '用户ID', NULL, NULL, 0, 1, '访问用户ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'user_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005130, 386149562730938368, 'username', '用户名', NULL, NULL, 0, 1, '访问用户名'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'username');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005131, 386149562730938368, 'access_uri', '访问URI', NULL, NULL, 0, 1, '被访问接口路径'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'access_uri');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005132, 386149562730938368, 'http_method', 'HTTP方法', NULL, '["GET","POST","PUT","DELETE"]', 0, 1, 'HTTP请求方法'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'http_method');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005133, 386149562730938368, 'required_perm', '所需权限码', NULL, NULL, 0, 1, '接口要求的权限编码'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'required_perm');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005134, 386149562730938368, 'ip', '客户端IP', NULL, NULL, 1, 0, '请求来源IP地址'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'ip');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005135, 386149562730938368, 'status_code', 'HTTP状态码', NULL, NULL, 0, 1, '响应HTTP状态码'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'status_code');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005136, 386149562730938368, 'execution_time', '耗时(ms)', NULL, NULL, 0, 0, '请求响应耗时（毫秒）'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'execution_time');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005137, 386149562730938368, 'success', '是否成功', NULL, '{"1":"成功","0":"失败","true":"成功","false":"失败"}', 0, 1, '访问校验是否通过'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'success');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005138, 386149562730938368, 'log_type', '日志类型', NULL, NULL, 0, 1, '审计日志分类'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'log_type');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005139, 386149562730938368, 'service_name', '目标服务', NULL, NULL, 0, 1, '被调用微服务名称'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'service_name');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005140, 386149562730938368, 'request_id', '请求TraceId', NULL, NULL, 0, 1, '全链路请求追踪ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'request_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005141, 386149562730938368, 'error_message', '错误信息', NULL, NULL, 0, 0, '拦截或失败原因'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'error_message');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005142, 386149562730938368, 'create_time', '访问时间', NULL, NULL, 0, 1, '访问审计记录时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386149562730938368 AND `field_name` = 'create_time');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005143, 386172453023383552, 'tenant_id', '租户ID', NULL, NULL, 0, 1, '所属租户ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172453023383552 AND `field_name` = 'tenant_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005144, 386172453023383552, 'description', '空间描述', NULL, NULL, 0, 0, '知识空间用途描述'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172453023383552 AND `field_name` = 'description');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005145, 386172453023383552, 'rag_chunk_size', '切片大小', NULL, NULL, 0, 0, 'RAG文档切分块大小'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172453023383552 AND `field_name` = 'rag_chunk_size');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005146, 386172453023383552, 'rag_chunk_overlap', '切片重叠', NULL, NULL, 0, 0, 'RAG文档切分重叠字数'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172453023383552 AND `field_name` = 'rag_chunk_overlap');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005147, 386172453023383552, 'rag_top_k', '召回TopK', NULL, NULL, 0, 0, '检索召回TopK数量'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172453023383552 AND `field_name` = 'rag_top_k');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005148, 386172453023383552, 'created_by', '创建人ID', NULL, NULL, 0, 1, '空间创建人用户ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172453023383552 AND `field_name` = 'created_by');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005149, 386172453023383552, 'updated_at', '更新时间', NULL, NULL, 0, 1, '最后更新时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172453023383552 AND `field_name` = 'updated_at');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005150, 386172465421746176, 'tenant_id', '租户ID', NULL, NULL, 0, 1, '所属租户ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172465421746176 AND `field_name` = 'tenant_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005151, 386172465421746176, 'category_id', '分类ID', NULL, NULL, 0, 1, '文档分类ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172465421746176 AND `field_name` = 'category_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005152, 386172465421746176, 'category_name', '分类名称', NULL, NULL, 0, 1, '文档分类名称'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172465421746176 AND `field_name` = 'category_name');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005153, 386172465421746176, 'title', '文档标题', NULL, NULL, 0, 1, '知识文档标题'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172465421746176 AND `field_name` = 'title');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005154, 386172465421746176, 'file_type', '文件类型', NULL, NULL, 0, 1, '文档格式(pdf/md/docx等)'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172465421746176 AND `field_name` = 'file_type');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005155, 386172465421746176, 'doc_version', '文档版本', NULL, NULL, 0, 0, '文档版本号'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172465421746176 AND `field_name` = 'doc_version');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005156, 386172465421746176, 'effective_until', '有效期至', NULL, NULL, 0, 1, '文档有效截止时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172465421746176 AND `field_name` = 'effective_until');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005157, 386172465421746176, 'created_by', '创建人ID', NULL, NULL, 0, 1, '文档上传人用户ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172465421746176 AND `field_name` = 'created_by');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005158, 386172465421746176, 'updated_at', '更新时间', NULL, NULL, 0, 1, '最后更新时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172465421746176 AND `field_name` = 'updated_at');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005159, 386172477685891072, 'tenant_id', '租户ID', NULL, NULL, 0, 1, '所属租户ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172477685891072 AND `field_name` = 'tenant_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005160, 386172477685891072, 'category_id', '分类ID', NULL, NULL, 0, 1, '词条分类ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172477685891072 AND `field_name` = 'category_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005161, 386172477685891072, 'category_name', '分类名称', NULL, NULL, 0, 1, '词条分类名称'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172477685891072 AND `field_name` = 'category_name');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005162, 386172477685891072, 'title', '词条标题', NULL, NULL, 0, 1, 'Wiki词条标题'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172477685891072 AND `field_name` = 'title');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005163, 386172477685891072, 'aliases', '同义词', NULL, NULL, 0, 0, '词条别名列表'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172477685891072 AND `field_name` = 'aliases');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005164, 386172477685891072, 'version', '版本号', NULL, NULL, 0, 0, '词条修订版本号'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172477685891072 AND `field_name` = 'version');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005165, 386172477685891072, 'source_doc_ids', '来源文档ID', NULL, NULL, 0, 0, '关联源文档ID列表'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172477685891072 AND `field_name` = 'source_doc_ids');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005166, 386172477685891072, 'created_by', '创建人ID', NULL, NULL, 0, 1, '词条创建人用户ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172477685891072 AND `field_name` = 'created_by');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005167, 386172477685891072, 'updated_at', '更新时间', NULL, NULL, 0, 1, '最后更新时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386172477685891072 AND `field_name` = 'updated_at');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005168, 386178913337868288, 'user_id', '用户ID', NULL, NULL, 0, 1, '发起会话的用户ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178913337868288 AND `field_name` = 'user_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005169, 386178913337868288, 'trace_id', 'TraceId', NULL, NULL, 0, 1, '全链路追踪ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178913337868288 AND `field_name` = 'trace_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005170, 386178913337868288, 'agent_id', '智能体ID', NULL, NULL, 0, 1, '智能体主键ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178913337868288 AND `field_name` = 'agent_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005171, 386178913337868288, 'agent_name', '智能体名称', NULL, NULL, 0, 1, '智能体展示名称'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178913337868288 AND `field_name` = 'agent_name');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005172, 386178913337868288, 'last_step_no', '最后步骤号', NULL, NULL, 0, 0, '最近执行的步骤编号'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178913337868288 AND `field_name` = 'last_step_no');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005173, 386178913337868288, 'error_message', '错误信息', NULL, NULL, 0, 0, '失败时的错误摘要'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178913337868288 AND `field_name` = 'error_message');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005174, 386178913337868288, 'stat_date', '统计日期', NULL, NULL, 0, 1, '按日统计日期(yyyy-MM-dd)'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178913337868288 AND `field_name` = 'stat_date');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005175, 386178913337868288, 'created_at', '创建时间', NULL, NULL, 0, 1, '会话开始时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178913337868288 AND `field_name` = 'created_at');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005176, 386178913337868288, 'updated_at', '更新时间', NULL, NULL, 0, 1, '会话更新时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178913337868288 AND `field_name` = 'updated_at');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005177, 386178926830944256, 'run_id', '运行ID', NULL, NULL, 0, 1, '所属智能体运行ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178926830944256 AND `field_name` = 'run_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005178, 386178926830944256, 'step_no', '步骤序号', NULL, NULL, 0, 0, '运行内步骤序号'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178926830944256 AND `field_name` = 'step_no');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005179, 386178926830944256, 'skill_code', '技能编码', NULL, NULL, 0, 1, '命中的Skill编码'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178926830944256 AND `field_name` = 'skill_code');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005180, 386178926830944256, 'tool_code', '工具编码', NULL, NULL, 0, 1, '调用的Tool编码'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178926830944256 AND `field_name` = 'tool_code');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005181, 386178926830944256, 'tokens_used', '步骤Token消耗', NULL, NULL, 0, 0, '该步骤消耗Token数'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178926830944256 AND `field_name` = 'tokens_used');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005182, 386178926830944256, 'started_at', '开始时间', NULL, NULL, 0, 1, '步骤开始时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178926830944256 AND `field_name` = 'started_at');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005183, 386178926830944256, 'finished_at', '结束时间', NULL, NULL, 0, 1, '步骤结束时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178926830944256 AND `field_name` = 'finished_at');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005184, 386178926830944256, 'created_at', '创建时间', NULL, NULL, 0, 1, '记录创建时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178926830944256 AND `field_name` = 'created_at');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005185, 386178941561339904, 'total_cases', '评测用例数', NULL, NULL, 0, 0, '本轮路由评测总用例数'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178941561339904 AND `field_name` = 'total_cases');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005186, 386178941561339904, 'eval_date', '评测日期', NULL, NULL, 0, 1, '评测日期(yyyy-MM-dd)'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178941561339904 AND `field_name` = 'eval_date');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005187, 386178941561339904, 'created_at', '创建时间', NULL, NULL, 0, 1, '评测记录创建时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178941561339904 AND `field_name` = 'created_at');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005188, 386178952890155008, 'trace_id', 'TraceId', NULL, NULL, 0, 1, '全链路追踪ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178952890155008 AND `field_name` = 'trace_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005189, 386178952890155008, 'user_id', '用户ID', NULL, NULL, 0, 1, '调用用户ID'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178952890155008 AND `field_name` = 'user_id');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005190, 386178952890155008, 'call_type', '调用类型', NULL, NULL, 0, 1, '模型调用类型(CHAT/EMBEDDING/RERANK等)'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178952890155008 AND `field_name` = 'call_type');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005191, 386178952890155008, 'prompt_tokens', '输入Token', NULL, NULL, 0, 0, 'Prompt输入Token数'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178952890155008 AND `field_name` = 'prompt_tokens');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005192, 386178952890155008, 'completion_tokens', '输出Token', NULL, NULL, 0, 0, 'Completion输出Token数'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178952890155008 AND `field_name` = 'completion_tokens');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005193, 386178952890155008, 'estimated_cost', '预估费用', NULL, NULL, 0, 0, '本次调用预估成本'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178952890155008 AND `field_name` = 'estimated_cost');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005194, 386178952890155008, 'latency_ms', '耗时(ms)', NULL, NULL, 0, 0, '网关调用耗时（毫秒）'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178952890155008 AND `field_name` = 'latency_ms');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005195, 386178952890155008, 'status', '调用状态', NULL, NULL, 0, 1, '调用结果状态(SUCCESS/ERROR)'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178952890155008 AND `field_name` = 'status');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005196, 386178952890155008, 'error_code', '错误码', NULL, NULL, 0, 1, '失败错误码'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178952890155008 AND `field_name` = 'error_code');
INSERT INTO `dw_dataset_field_meta` (`id`, `dataset_id`, `field_name`, `display_name`, `alias`, `enum_values`, `is_sensitive`, `is_indexed`, `description`)
SELECT 2026120400000005197, 386178952890155008, 'created_at', '调用时间', NULL, NULL, 0, 1, '网关调用创建时间'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_field_meta` WHERE `dataset_id` = 386178952890155008 AND `field_name` = 'created_at');

-- 3) 补齐缺失的 dw_dataset_recommend（16 个数据集，含推荐过滤字段/分组维度/指标/时间字段）
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005301, 386078967024582656, '["username", "real_name", "dept_id", "gender", "post", "status"]', '["dept_id", "gender", "post", "status"]', '[]', 'update_time'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386078967024582656);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005302, 386078970417774592, '["dept_code", "dept_name", "parent_id", "dept_type", "status"]', '["parent_id", "dept_type", "status"]', '[]', 'update_time'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386078970417774592);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005303, 386078972754001920, '["role_code", "role_name", "dept_id", "status"]', '["dept_id", "status"]', '[]', 'update_time'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386078972754001920);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005304, 386078975597740032, '["permission_code", "permission_name", "type", "status"]', '["type", "status"]', '[]', 'update_time'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386078975597740032);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005305, 386078978315649024, '["username", "real_name", "dept_id", "role_code", "permission_code"]', '["dept_id", "role_code"]', '[]', 'update_time'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386078978315649024);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005306, 386105124314939392, '["group_name", "group_code", "dept_id", "status"]', '["dept_id", "status"]', '[]', 'update_time'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386105124314939392);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005307, 386149550366130176, '["module", "operation", "http_method", "status", "operator_name", "create_time"]', '["module", "operation", "http_method", "status", "operator_name"]', '["execution_time"]', 'create_time'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386149550366130176);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005308, 386149559488741376, '["module", "operation", "exception_type", "operator_name", "create_time"]', '["module", "exception_type", "http_method", "operator_name"]', '[]', 'create_time'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386149559488741376);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005309, 386149562730938368, '["service_name", "username", "http_method", "status_code", "success", "create_time"]', '["service_name", "http_method", "status_code", "success"]', '["execution_time"]', 'create_time'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386149562730938368);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005310, 386172453023383552, '["tenant_id", "name", "auto_publish_wiki", "rag_rerank_enabled", "rag_model_logic_code"]', '["auto_publish_wiki", "rag_rerank_enabled", "rag_model_logic_code"]', '["rag_chunk_size", "rag_top_k"]', 'updated_at'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386172453023383552);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005311, 386172465421746176, '["tenant_id", "kb_id", "category_name", "dept_id", "file_type", "approval_status", "sync_status", "lifecycle_status"]', '["kb_id", "category_name", "dept_id", "file_type", "approval_status", "sync_status", "lifecycle_status"]', '[]', 'updated_at'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386172465421746176);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005312, 386172477685891072, '["tenant_id", "kb_id", "category_name", "approval_status", "need_review"]', '["kb_id", "category_name", "approval_status", "need_review"]', '[]', 'updated_at'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386172477685891072);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005313, 386178913337868288, '["tenant_id", "agent_code", "agent_name", "status", "stat_date"]', '["agent_code", "agent_name", "status", "stat_date"]', '["step_count", "total_tokens", "latency_ms"]', 'created_at'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386178913337868288);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005314, 386178926830944256, '["tenant_id", "agent_code", "step_type", "skill_code", "tool_code", "approval_status", "guardrail_action"]', '["agent_code", "step_type", "skill_code", "tool_code", "approval_status", "guardrail_action"]', '["tokens_used", "latency_ms"]', 'created_at'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386178926830944256);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005315, 386178941561339904, '["tenant_id", "eval_date"]', '["eval_date"]', '["total_cases", "agent_accuracy", "skill_accuracy", "avg_latency_ms"]', 'created_at'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386178941561339904);
INSERT INTO `dw_dataset_recommend` (`id`, `dataset_id`, `recommended_filters`, `recommended_dimensions`, `recommended_metrics`, `recommended_time_field`)
SELECT 2026120400000005316, 386178952890155008, '["tenant_id", "model_alias", "call_type", "status", "guardrail_action", "created_at"]', '["model_alias", "call_type", "status", "guardrail_action"]', '["prompt_tokens", "completion_tokens", "total_tokens", "estimated_cost", "latency_ms"]', 'created_at'
WHERE NOT EXISTS (SELECT 1 FROM `dw_dataset_recommend` WHERE `dataset_id` = 386178952890155008);
