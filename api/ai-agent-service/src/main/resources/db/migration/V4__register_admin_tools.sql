-- 注册首批 admin-api 平台工具，支撑 Ontology Action 预演/审批/写回闭环
INSERT INTO ai_tool_registry (
    id, code, name, description, target_service, http_method, endpoint_path,
    input_schema_json, risk_level, required_perm, ontology_class_code, source_type, enabled
) VALUES
(
    390100000000000101,
    'admin_user_detail',
    '查询用户实时详情',
    '调用 admin-api 实时查询指定用户的基础信息、部门与角色详情',
    'admin-api',
    'POST',
    '/api/admin/user/detail',
    '{"type":"object","properties":{"id":{"type":"integer","description":"用户ID"}},"required":["id"]}',
    'READ',
    'user:view',
    'User',
    'REST',
    1
),
(
    390100000000000102,
    'admin_user_toggle_status',
    '启停用户账号状态',
    '调用 admin-api 启用(1)或禁用(0)指定用户账号，属于高危写操作',
    'admin-api',
    'POST',
    '/api/admin/user/status',
    '{"type":"object","properties":{"id":{"type":"integer","description":"用户ID"},"status":{"type":"integer","enum":[0,1],"description":"状态(0禁用,1正常)"}},"required":["id","status"]}',
    'HIGH',
    'user:status',
    'User',
    'REST',
    1
)
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    description = VALUES(description),
    target_service = VALUES(target_service),
    http_method = VALUES(http_method),
    endpoint_path = VALUES(endpoint_path),
    input_schema_json = VALUES(input_schema_json),
    risk_level = VALUES(risk_level),
    required_perm = VALUES(required_perm),
    ontology_class_code = VALUES(ontology_class_code),
    enabled = VALUES(enabled);
