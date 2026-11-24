//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩
//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB - 写请求 data 传体与后端 @RequestBody 契约对齐：updateDatasource 的 id 并入 body（DatasourceRequest.id）、copyField 改 body{tableId,fieldId}，POST 不再走 params
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID - 读端点翻转对接：含 ID 类参数的 GET 全部改 POST + data 传体（SM4 上行自动覆盖），
//  函数签名不变、调用点零改动；validateDatasourceById 因既有 POST /validate 占用同路径改径 /validate/saved；
//  后端无前端调用方的 chart/user-context、sync/status、ai/datasets/fields 三端点无对应函数，跳过
import request, { TIMEOUT_CONFIG } from '@/utils/request';

/**
 * 数据仓库 API
 * 后端 Controller: /api/warehouse/*
 * 前端 baseURL 已设为 /api，所以路径省略 /api 前缀
 * 路径参数改造：GET 改用 params，POST 改用 data 请求体传递
 */

// ── 数据源 CRUD ──────────────────────────────────

export function getDatasourcePage(params) {
  return request({ url: '/warehouse/datasource/list', method: 'get', params });
}

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET id → POST body IdSo）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 查询豁免 processing:false（唯一调用点 dataset/index.vue 字段抽屉 fire-and-forget，抽屉已有 fieldsLoading 反馈）
export function getDatasourceById(id) {
  return request({ url: '/warehouse/datasource/base', method: 'post', data: { id }, processing: false });
}

// PRG-08 数据源表单「确定」保存按钮（DatasourceForm submitLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function createDatasource(data) {
  return request({ url: '/warehouse/datasource/add', method: 'post', data, processing: false });
}

//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB（后端契约：id 从 query 移入 body，随 DatasourceRequest 提交；签名不变，调用点无需修改）
// PRG-08 数据源表单「确定」保存按钮（DatasourceForm submitLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function updateDatasource(id, data) {
  return request({ url: '/warehouse/datasource/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 列表行「删除」按钮（deletingId 行级转圈）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function deleteDatasource(id) {
  return request({ url: '/warehouse/datasource/delete', method: 'post', data: { id }, processing: false });
}

//@AI-GEN:2026-10-16 [NEW] by [GLM] ZR（数据源详情：元信息+引用数据集清单）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET id → POST body IdSo）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 查询豁免 processing:false（唯一调用点 datasource/index.vue 引用弹窗，detailLoading 绑更新按钮+触发按钮）
export function getDatasourceDetail(id) {
  return request({ url: '/warehouse/datasource/detail', method: 'post', data: { id }, processing: false });
}

//@AI-GEN:2026-10-16 [NEW] by [GLM] ZR（数据集引用关系：被数据大屏引用清单）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET id → POST body IdSo）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 查询豁免 processing:false（唯一调用点 dataset/index.vue 引用弹窗，refsLoading 绑更新按钮+触发按钮）
export function getDatasetRefs(id) {
  return request({ url: '/warehouse/dataset/refs', method: 'post', data: { id }, processing: false });
}

//@AI-GEN:2026-10-16 [NEW] by [GLM] ZR（字段复制：引用字段）
//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB（后端契约：POST 改 @RequestBody {tableId,fieldId}，参数从 query 移入 body）
// PRG-08 字段抽屉行「复制」按钮（copyingFieldId 行级转圈）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function copyField(tableId, fieldId) {
  return request({ url: '/warehouse/dataset/fields/copy', method: 'post', data: { tableId, fieldId }, processing: false });
}

// 复制数据源（AI-GEN:2026-10-15 [NEW] by [GLM] ZR）
// PRG-08 列表行「复制」按钮（copyingId 行级转圈）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function copyDatasource(id) {
  return request({ url: '/warehouse/datasource/copy', method: 'post', data: { id }, processing: false });
}

// ── 连接测试 ─────────────────────────────────────

// PRG-08 数据源表单「测试连接」按钮（testLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function validateDatasource(data) {
  return request({ url: '/warehouse/datasource/validate', method: 'post', data, processing: false });
}

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（改径：既有 POST /validate 占用同路径，读端点改 /validate/saved，body IdSo）
// PRG-08 列表行「测试」按钮（testingId 行级转圈）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function validateDatasourceById(id) {
  return request({ url: '/warehouse/datasource/validate/saved', method: 'post', data: { id }, processing: false });
}

// ── API 数据源批量测试/结构查看（AI-GEN:2026-10-20 [NEW] by [GLM] ZR）──

// PRG-08 「测试链接（逐表验证）」按钮（testAllLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function apiTestAll(id) {
  return request({ url: '/warehouse/datasource/api-test-all', method: 'post', data: { id }, processing: false });
}

// PRG-08 「查看数据结构」按钮打开的结构弹窗自带 v-loading（structureLoading）局部反馈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function apiStructure(id, apiIndex) {
  return request({ url: '/warehouse/datasource/api-structure', method: 'post', data: { id, apiIndex }, processing: false });
}

// ── 表/字段浏览 ──────────────────────────────────

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET id → POST body IdSo）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 查询豁免 processing:false（调用点 datasource:tablesLoading✓/dataset:tableOptionsLoading✓/sync:tableOptionsLoading✓ 全覆盖）
export function getDatasourceTables(id) {
  return request({ url: '/warehouse/datasource/tables', method: 'post', data: { id }, processing: false });
}

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET id+tableName → POST body，tableName 非随 ID 一并迁 body）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 查询豁免 processing:false（调用点 datasource:fieldsLoading✓/dataset:fieldOptionsLoading✓ 全覆盖）
export function getDatasourceTableFields(id, tableName) {
  return request({ url: '/warehouse/datasource/tableFields', method: 'post', data: { id, tableName }, processing: false });
}

// ── 辅助 ─────────────────────────────────────────

// ── 数据集分组 ──────────────────────────────────

export function getDatasetGroupTree() {
  return request({ url: '/warehouse/dataset/group/tree', method: 'get' });
}

// PRG-08 分组弹窗「确定」按钮（groupSubmitLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function createDatasetGroup(data) {
  return request({ url: '/warehouse/dataset/group/save', method: 'post', data, processing: false });
}

// PRG-08 分组弹窗「确定」按钮（groupSubmitLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function updateDatasetGroup(id, data) {
  return request({ url: '/warehouse/dataset/group/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 分组树删除图标（deletingGroupId 原位 Loading 转圈）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function deleteDatasetGroup(id) {
  return request({ url: '/warehouse/dataset/group/delete', method: 'post', data: { id }, processing: false });
}

// ── 数据集 CRUD ─────────────────────────────────

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET 查询对象 → POST body 原样 JSON，字段名不变）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 查询豁免 processing:false（调用点 dataset:loading✓/RuleList:datasetOptionsLoading✓/bi Editor·meeting-board·bi-permission:datasetOptionsLoading✓ 全覆盖）
export function getDatasetPage(params) {
  return request({ url: '/warehouse/dataset/list', method: 'post', data: params, processing: false });
}

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET id → POST body IdSo）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 豁免 processing:false（调用点=FilterFormBlocks 下拉 loading 覆盖 + datasetMetaCache 后台缓存预热，媒体组件挂载自带块级 loading）
export function getDatasetById(id) {
  return request({ url: '/warehouse/dataset/detail', method: 'post', data: { id }, processing: false });
}

// PRG-08 数据集弹窗「确定」按钮（dsSubmitLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function createDataset(data) {
  return request({ url: '/warehouse/dataset/save', method: 'post', data, processing: false });
}

// PRG-08 数据集弹窗「确定」按钮（dsSubmitLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function updateDataset(id, data) {
  return request({ url: '/warehouse/dataset/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 列表行「删除」按钮（deletingDatasetId 行级转圈）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function deleteDataset(id) {
  return request({ url: '/warehouse/dataset/delete', method: 'post', data: { id }, processing: false });
}

// ── 数据预览 ─────────────────────────────────────

// 保存计算字段（extField=1，origin_name 存表达式）
//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR 计算字段
// PRG-08 计算字段弹窗「保存」按钮（calcSaving）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function saveCalcField(data) {
  return request({ url: '/warehouse/dataset/fields/calc/save', method: 'post', data, processing: false });
}

// 试算计算字段表达式
//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 查询豁免 processing:false（唯一调用点 dataset/index.vue 试算按钮 calcValidating，触发按钮级反馈）
export function validateCalcField(data) {
  return request({ url: '/warehouse/dataset/fields/calc/validate', method: 'post', data, processing: false });
}

//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 查询豁免 processing:false（调用点 dataset/index.vue previewLoading✓+previewSqlLoading✓ 全覆盖；FilterFormBlocks 为独立裸 request 不经本函数）
export function previewDataset(data) {
  return request({ url: '/warehouse/dataset/preview', method: 'post', data, processing: false });
}

// PRG-08 预览弹窗「导出 Excel」按钮（previewExporting）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function exportDatasetPreviewExcel(data) {
  return request({
    url: '/warehouse/dataset/export',
    method: 'post',
    data,
    responseType: 'blob',
    timeout: 300000,
    processing: false
  });
}

// ── 字段管理 ─────────────────────────────────────

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET tableId → POST body）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 豁免 processing:false（用户侧调用点全覆盖：dataset 字段抽屉/RuleList/Editor X轴Y轴与过滤管理/bi-permission/FilterFormBlocks 下拉 loading；仅剩 Editor compFieldOptions 与 datasetMetaCache 后台懒缓存预热，无遮罩是正确行为）
export function getDatasetFields(tableId) {
  return request({ url: '/warehouse/dataset/fields', method: 'post', data: { tableId }, processing: false });
}

// PRG-08 字段抽屉「保存字段配置」按钮（fieldsSaving）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function batchEditDatasetFields(data) {
  return request({ url: '/warehouse/dataset/fields/batchEdit', method: 'post', data, processing: false });
}

// ── 同步任务 ─────────────────────────────────────
// 后端 Controller: /api/warehouse/sync

export function getSyncTaskPage(params) {
  return request({ url: '/warehouse/sync/list', method: 'get', params });
}

// PRG-08 同步任务弹窗「创建/保存」按钮（createLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function createSyncTask(data) {
  return request({ url: '/warehouse/sync/create', method: 'post', data, processing: false });
}

// PRG-08 「启用」列开关（togglingMap 行级 loading+启动中动效）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function startSyncTask(id) {
  return request({ url: '/warehouse/sync/start', method: 'post', data: { id }, processing: false });
}

// PRG-08 「启用」列开关（togglingMap 行级 loading+停止中动效）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function stopSyncTask(id) {
  return request({ url: '/warehouse/sync/stop', method: 'post', data: { id }, processing: false });
}

// PRG-08 行「删除」按钮（deletingId 行级转圈）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function deleteSyncTask(id) {
  return request({ url: '/warehouse/sync/delete', method: 'post', data: { id }, processing: false });
}

// PRG-08 同步任务弹窗「保存」按钮（createLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function updateSyncTask(id, data) {
  return request({ url: '/warehouse/sync/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 「重启全部 CDC」按钮（restartAllLoading）自带转圈（后续批次进度轮询已在 processing.js SKIP 清单），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function restartAllCdcTasks() {
  return request({ url: '/warehouse/sync/restart-all-cdc', method: 'post', processing: false });
}

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET batchId → POST body CdcRestartBatchSo）
// 后台轮询：重启全部 CDC 的批次进度 3s 轮询，已在 processing.js PROCESSING_SKIP_URLS 登记，无需 api 层豁免
export function getCdcRestartBatch(batchId) {
  return request({ url: '/warehouse/sync/restart-all-cdc/status', method: 'post', data: { batchId } });
}

// ── Excel 导入 ───────────────────────────────────

//@AI-GEN:2026-10-28 [NEW] by [GLM] ZR Excel 导入模板下载
export function downloadImportTemplate() {
  return request({
    url: '/warehouse/datasource/import-template',
    method: 'get',
    responseType: 'blob'
  });
}

// PRG-08 Excel 导入弹窗「导入」按钮（excelImporting）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function importExcel(file, name, groupId) {
  const formData = new FormData();
  formData.append('file', file);
  formData.append('name', name);
  if (groupId) formData.append('groupId', groupId);
  return request({
    url: '/warehouse/datasource/import-excel',
    method: 'post',
    data: formData,
    timeout: 120000,
    processing: false
  });
}

// ── 物化表刷新 ─────────────────────────────────────
// sync 页面已删除此功能，但 materialized 管理页仍需保留

// PRG-08 「刷新全部」按钮（refreshLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function refreshAllMaterialized() {
  return request({ url: '/warehouse/materialized/refresh-all', method: 'post', processing: false });
}

// PRG-08 行「刷新」按钮（row._refreshing 行级转圈）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function refreshOneMaterialized(tableName) {
  // 物化表刷新需执行 Doris 查询与数据重算，单表刷新实测可能超过 5 秒默认超时。
  return request({
    url: '/warehouse/materialized/refresh',
    method: 'post',
    data: { tableName },
    timeout: 120000,
    processing: false
  });
}

// ── SeaTunnel 作业 ───────────────────────────────
// 后端 Controller: /api/warehouse/seatunnel

export function getSeaTunnelJobs(params) {
  return request({ url: '/warehouse/seatunnel/jobs', method: 'get', params });
}

// PRG-08 停止/重启按钮自带行级转圈（index.vue stopLoading/restartLoading），豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function stopSeaTunnelJob(jobId) {
  return request({ url: '/warehouse/seatunnel/jobs/stop', method: 'post', data: { jobId }, processing: false });
}

// 重启作业（CDC 任务会重新执行全量快照，重启耗时可达数十秒） //@AI-GEN:2026-11-17 [NEW] by [GLM] CHB
// PRG-08 同 stop：重启按钮自带行级转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function restartSeaTunnelJob(jobId) {
  return request({
    url: '/warehouse/seatunnel/jobs/restart',
    method: 'post',
    data: { jobId },
    processing: false,
    timeout: 120000
  });
}

// ── 物化表配置 CRUD ─────────────────────────────

export function getMaterializedConfigList() {
  return request({ url: '/warehouse/materialized/config/list', method: 'get' });
}

// PRG-08 物化表弹窗「创建」按钮（submitLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function addMaterializedConfig(data) {
  return request({ url: '/warehouse/materialized/config/add', method: 'post', data, processing: false });
}

// PRG-08 物化表弹窗「保存」按钮（submitLoading）与「启用」列开关（togglingMap 行级 loading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function updateMaterializedConfig(data) {
  return request({ url: '/warehouse/materialized/config/update', method: 'post', data, processing: false });
}

// PRG-08 行「删除」按钮（deletingId 行级转圈）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function deleteMaterializedConfig(id) {
  return request({ url: '/warehouse/materialized/config/delete', method: 'post', data: { id }, processing: false });
}

// ── AI 数据智能（Digest / Schema / Recommend） ──────────────

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET datasetId → POST body DatasetIdSo）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 查询豁免 processing:false（唯一调用点 dataset/index.vue AI 抽屉摘要段 aiDigestLoading 容器反馈）
export function getDatasetDigest(datasetId) {
  return request({ url: '/warehouse/ai/digest', method: 'post', data: { datasetId }, processing: false });
}

// PRG-08 AI 抽屉「保存摘要」按钮（aiDigestSaving）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function saveDatasetDigest(data) {
  return request({ url: '/warehouse/ai/digest/save', method: 'post', data, processing: false });
}

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET datasetId → POST body DatasetIdSo）
//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB - PRG-07 查询豁免 processing:false（AI 抽屉字段元数据表自带 v-loading；SKIP 登记 ai/schema 会子串误伤 schema/save 写接口）
export function getDatasetSchemaMeta(datasetId) {
  return request({ url: '/warehouse/ai/schema', method: 'post', data: { datasetId }, processing: false });
}

// PRG-08 AI 抽屉「保存字段元数据」按钮（aiSchemaSaving）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function saveDatasetSchemaMeta(data) {
  return request({ url: '/warehouse/ai/schema/save', method: 'post', data, processing: false });
}

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET datasetId → POST body DatasetIdSo）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 查询豁免 processing:false（唯一调用点 dataset/index.vue AI 抽屉推荐段 aiRecommendLoading 容器反馈）
export function getDatasetRecommend(datasetId) {
  return request({ url: '/warehouse/ai/recommend', method: 'post', data: { datasetId }, processing: false });
}

// PRG-08 AI 抽屉「保存推荐配置」按钮（aiRecommendSaving）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function saveDatasetRecommend(data) {
  return request({ url: '/warehouse/ai/recommend/save', method: 'post', data, processing: false });
}

// ── AI 配置生成 ─────────────────────────────────

export function generateAiConfig(data) {
  // 该接口需为大模型的全部字段（含 LEFT JOIN 关联表字段）逐个生成元数据，
  // 单个数据集可达 30+ 字段、耗时数分钟，且服务端含最多 3 次重试，故超时放宽到 600s。
  // 该接口需为大模型的全部字段（含 LEFT JOIN 关联表字段）逐个生成元数据，
  // 单个数据集可达 30+ 字段、耗时数分钟，且服务端含最多 3 次重试，故超时放宽到 600s。
  // PRG-08 「开始生成」弹窗按钮（generateConfigLoading）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
  return request({
    url: '/warehouse/ai/generate-config',
    method: 'post',
    data,
    timeout: TIMEOUT_CONFIG.AI_GENERATE,
    processing: false
  });
}

// ── 数据集 JOIN 关联 (已删除) ────────────────────────
// [DEPRECATED] Join functionality has been removed（后端无对应接口，前端封装一并删除）

// ── 数据集发布接口（AI-GEN:2026-10-15 [NEW] by [GLM] ZR）──

// PRG-08 发布接口弹窗「发布」按钮（apiPublishing）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function publishDatasetApi(data) {
  return request({ url: '/warehouse/publish-api', method: 'post', data, processing: false });
}

//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID（GET datasetId → POST body DatasetIdSo）
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 查询豁免 processing:false（唯一调用点 dataset/index.vue 接口弹窗 apiDialogLoading 内容区反馈）
export function getPublishedApiByDataset(datasetId) {
  return request({ url: '/warehouse/publish-api/by-dataset', method: 'post', data: { datasetId }, processing: false });
}

// PRG-08 发布接口弹窗「启用」开关（apiStatusUpdating）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function updatePublishedApi(id, data) {
  return request({ url: '/warehouse/publish-api/update', method: 'post', data: { ...data, id }, processing: false });
}

// PRG-08 Token「刷新」按钮（refreshingToken）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function refreshApiToken(id) {
  return request({ url: '/warehouse/publish-api/refresh-token', method: 'post', data: { id }, processing: false });
}

// PRG-08 「删除接口」按钮（deletingApi）自带转圈，豁免全局遮罩 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
export function deletePublishedApi(id) {
  return request({ url: '/warehouse/publish-api/delete', method: 'post', data: { id }, processing: false });
}
