//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID - 读端点翻转对接：rule/channel/history/alert-event 的 page/detail/export 改 POST + data 传体
//  （SM4 上行自动覆盖），函数签名不变、调用点零改动；alert-event/page 与 /unread 无 ID 类参数保持 GET 豁免；
//  log/page、refs/by-dataset 前端无本文件封装（log/page 直调见 views/monitor/LogList.vue）
//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩
import request from '@/utils/request';

// 监控模块统一 API 入口：规则、渠道、历史、看板均从此文件导出。
// 页面禁止直接依赖分散的 monitor/*.js，避免接口路径和返回处理不一致。

/**
 * 监控规则相关接口
 */

// 分页查询规则列表
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET 查询对象 → POST body 原样 JSON，字段名不变）
export function getRulePage(params) {
  return request({
    url: 'monitor/rule/page',
    method: 'post',
    data: params
  });
}

// PRG-08 规则新建/编辑弹窗「保存」按钮自带 submitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 创建规则
export function createRule(data) {
  return request({
    url: 'monitor/rule',
    method: 'post',
    data,
    processing: false
  });
}

// PRG-08 规则新建/编辑弹窗「保存」按钮自带 submitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 更新规则
export function updateRule(id, data) {
  return request({
    url: 'monitor/rule/update',
    method: 'post',
    data: { ...data, id },
    processing: false
  });
}

// PRG-08 行内「删除」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 删除规则
export function deleteRule(id) {
  return request({
    url: 'monitor/rule/delete',
    method: 'post',
    data: { id },
    processing: false
  });
}

// PRG-08 行内「立即执行」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 立即执行规则
export function executeRule(id) {
  return request({ url: 'monitor/rule/execute', method: 'post', data: { id }, processing: false });
}

// PRG-08 状态 el-switch 自带 :loading 行级转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 启用/禁用规则
export function toggleRule(id, enabled) {
  return request({
    url: 'monitor/rule/toggle',
    method: 'post',
    data: { id, enabled },
    processing: false
  });
}

// PRG-08 行内「重置通知次数」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function resetRuleNotificationCount(id) {
  return request({
    url: 'monitor/rule/reset-notification-count',
    method: 'post',
    data: { id },
    processing: false
  });
}

/**
 * 通知渠道相关接口
 */

// PRG-08 渠道列表查询豁免：ChannelList 表格自带 v-loading；RuleList 渠道下拉自带 channelOptionsLoading //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 分页查询渠道列表
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET 查询对象 → POST body 原样 JSON，字段名不变）
export function getChannelPage(params) {
  return request({
    url: 'monitor/channel/page',
    method: 'post',
    data: params,
    processing: false
  });
}

// PRG-08 渠道新建/编辑弹窗「保存」按钮自带 submitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 创建渠道
export function createChannel(data) {
  return request({
    url: 'monitor/channel',
    method: 'post',
    data,
    processing: false
  });
}

// PRG-08 渠道新建/编辑弹窗「保存」按钮自带 submitLoading 转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 更新渠道
export function updateChannel(id, data) {
  return request({
    url: 'monitor/channel/update',
    method: 'post',
    data: { ...data, id },
    processing: false
  });
}

// PRG-08 行内「删除」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 删除渠道
export function deleteChannel(id) {
  return request({
    url: 'monitor/channel/delete',
    method: 'post',
    data: { id },
    processing: false
  });
}

// PRG-08 状态 el-switch 自带 :loading 行级转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 启用/禁用渠道
export function toggleChannel(id, enabled) {
  return request({
    url: 'monitor/channel/toggle',
    method: 'post',
    data: { id, enabled },
    processing: false
  });
}

// PRG-08 行内「测试连接」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 测试渠道连接
export function testChannelConnection(id) {
  return request({
    url: 'monitor/channel/test',
    method: 'post',
    data: { id },
    processing: false
  });
}

/**
 * 通知历史相关接口
 */

// 分页查询历史记录
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET 查询对象（ruleId 等）→ POST body 原样 JSON，字段名不变）
export function getHistoryPage(params) {
  return request({
    url: 'monitor/history/page',
    method: 'post',
    data: params
  });
}

// ============================================================
// 告警管理相关接口（需求 5.9 告警管理）AI-GEN:2026-10-14 [NEW] by [GLM] ZR
// ============================================================

// 分页查询告警事件
export function getAlertEventPage(params) {
  return request({
    url: 'monitor/alert-event/page',
    method: 'get',
    params
  });
}

// 告警详情（含关联通知历史）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET id → POST body IdRequest）
export function getAlertEventDetail(id) {
  return request({
    url: 'monitor/alert-event/detail',
    method: 'post',
    data: { id }
  });
}

// PRG-08 行内「删除」按钮自带行级转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 删除单条告警
export function deleteAlertEvent(id) {
  return request({
    url: 'monitor/alert-event/delete',
    method: 'post',
    data: { id },
    processing: false
  });
}

// PRG-08 工具栏「删除（N）」批量按钮自带 batchDeleting 转圈（确认弹窗关闭后转圈），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 批量删除告警
export function batchDeleteAlertEvents(ids) {
  return request({
    url: 'monitor/alert-event/batch-delete',
    method: 'post',
    data: ids,
    processing: false
  });
}

// PRG-08 工具栏「导出」按钮自带 exporting 转圈（导出耗时可达秒级），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
// 导出告警 Excel（blob）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET ids+筛选 query → POST body AlertEventExportSo，字段名不变；blob 下载同样 POST 传体）
export function exportAlertEvents(params) {
  return request({
    url: 'monitor/alert-event/export',
    method: 'post',
    data: params,
    processing: false,
    responseType: 'blob'
  });
}

// 站内未读告警（轮询）
export function getUnreadAlertEvents(limit = 20) {
  return request({
    url: 'monitor/alert-event/unread',
    silent: true,
    method: 'get',
    params: { limit }
  });
}

// 标记单条已读
export function markAlertEventRead(id) {
  return request({
    url: 'monitor/alert-event/read',
    silent: true,
    method: 'post',
    data: { id }
  });
}
