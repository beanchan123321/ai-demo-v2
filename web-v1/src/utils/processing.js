//@AI-GEN:2026-11-17 [FIX] by [GLM] CHB - OCR：SKIP 清单与 URL 均去前导斜杠归一化匹配（两种书写形态不再拼死条目），条目风格统一
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH 查询类 POST 局部反馈豁免批次（PRG-07 全量审计 32 端点）：SKIP 清单扩容
// + 修正 monitor/alert-event/read 死条目（api 层 url 无前导斜杠，带斜杠登记永不命中）；configHistory 与
// ai/schema 因子串会误伤 rollback/schema/save 写接口，改走 api 层 processing:false 单点豁免
import { ElLoading } from 'element-plus';

// 触发特效的 HTTP 方法。注意：URL去ID 改造后大量查询也走 POST，故 POST 不代表"写"——
// 周期轮询/自动触发的 POST 必须登记进 PROCESSING_SKIP_URLS，否则页面会被周期性冻住
const PROCESSING_METHODS = new Set(['post', 'put', 'delete', 'patch']);

// 自动触发/周期轮询的 POST 豁免清单（子串匹配）+ 查询类局部反馈豁免（PRG-07）
const PROCESSING_SKIP_URLS = [
  // ── 周期轮询/自动触发（PRG-02）──
  // BI 图表取数：编辑器图表自动刷新与看板渲染周期触发，弹遮罩会周期性冻住画布
  '/bi/chart/data',
  '/bi/chart/drill',
  '/bi/panel/published/chart-data',
  '/bi/panel/published/chart-data/drill',
  '/bi/panel/view/chart-data',
  '/bi/panel/view/chart-data/drill',
  // 终端实时状态：30s/10s 串行轮询，后端等设备响应最长 25s
  '/terminal-monitoring/terminalMonitored/physicsInfo',
  '/terminal-monitoring/terminalMonitored/terminalMediaInfo',
  // 站内信自动已读：弹窗展示时自动触发，非用户主动动作（read 子串同时覆盖 read-all）
  '/admin/message/read',
  // 告警自动已读（无前导斜杠：monitor 域 api 层 url 本就无斜杠，带斜杠登记是死条目，2026-11-17 修正）
  '/monitor/alert-event/read',
  // 批量 CDC 重启进度轮询（5s）
  '/warehouse/sync/restart-all-cdc/status',
  // 终端告警弹窗 rebootPending 后台 10s 轮询校验：后台静默检查，无反馈是正确行为
  '/terminal-monitoring/terminalControls/rebootPending',
  // 视频检测告警列表自动轮询：页面自带表格 loading
  '/video-detection/alarms/page',

  // ── 查询类 POST：页面已有局部反馈，豁免防双层转圈（PRG-07，2026-11-17 全量审计）──
  // 终端监控：列表/详情/历史表格自带 loading（credential=编辑弹窗内触发按钮自带 loading 回填）
  '/terminal-monitoring/terminalInfo/queryPage',
  '/terminal-monitoring/terminalInfo/credential',
  '/terminal-monitoring/terminalInfo/alarmInfo/recordPage',
  '/terminal-monitoring/terminalInfo/alarmInfo/detail',
  '/terminal-monitoring/backupTerminal/queryPage',
  '/terminal-monitoring/backupConference/queryPage',
  '/terminal-monitoring/deviceBrand/model/page',
  '/terminal-monitoring/metricAlarmConfig/page',
  '/terminal-monitoring/metricAlarmConfig/terminalPage',
  '/terminal-monitoring/qualityScoreRecord/overview',
  // devicePage 两路径均有反馈：表格 v-loading + 导出报告按钮 loading（最长 60 轮循环不冻结整页）
  '/terminal-monitoring/qualityScoreRecord/devicePage',
  '/terminal-monitoring/qualityScoreRecord/device/detail',
  '/terminal-monitoring/qualityScoreRecord/abnormalPage',
  '/terminal-monitoring/alarmAnalysis/overview',
  // BI：会议看板容器/详情弹窗/模板引用表自带 loading
  '/bi/meeting-board/month',
  '/bi/meeting-board/day',
  '/bi/meeting-board/day-detail',
  '/bi/template/usages',
  // 日志：详情描述块自带 loading
  '/log/operation/detail',
  '/log/exception/detail',
  // 系统管理：分配用户弹窗表格/按钮权限表/角色组表格自带 loading
  '/admin/role/users/query',
  '/admin/permission/menu',
  '/admin/role-group/page',
  // 监控告警：规则/历史表格、事件详情表自带 loading（无前导斜杠，同 monitor 域 url 形态）
  '/monitor/rule/page',
  '/monitor/history/page',
  '/monitor/alert-event/detail',
  // 视频检测：终端选择器/任务告警列表/推送消息表自带 loading
  '/video-detection/analysis-tasks/terminal-options',
  '/video-detection/task-alarms/page',
  '/video-detection/analysis-tasks/push-messages/page',
  // 任务详情页 onMounted 自动拉详情（无触发点）；AnalysisTask 行内「编辑/算法调整」预取已补行级转圈（PRG-08）
  '/video-detection/analysis-tasks/detail'
];

// 300ms 内完成的请求不显示遮罩，避免快请求闪烁
const SHOW_DELAY_MS = 300;

/** 是否需要全局处理中特效（导出供单测与拦截器共用） */
export function shouldShowProcessing(method, url, config = {}) {
  // 单请求豁免开关：request({ url, method: 'post', processing: false })
  if (config.processing === false) return false;
  if (!PROCESSING_METHODS.has(String(method || '').toLowerCase())) return false;
  // 条目与请求 URL 都去掉前导斜杠再做子串匹配：api 层 url 有无前导斜杠两种写法并存，
  // 不归一化会拼出永不命中的死条目（monitor 域无斜杠形态 vs 其它带斜杠形态，OCR medium）
  const normalizedUrl = String(url || '').replace(/^\/+/, '');
  return !PROCESSING_SKIP_URLS.some(fragment =>
    normalizedUrl.includes(String(fragment).replace(/^\/+/, ''))
  );
}

/** 按操作语义给遮罩文案（导出供单测） */
export function resolveProcessingText(url = '') {
  const u = String(url);
  if (u.includes('/delete') || u.includes('/clear') || u.includes('/remove')) return '删除中，请稍候…';
  if (u.includes('/export')) return '导出中，请稍候…';
  if (u.includes('/import') || u.includes('/upload')) return '上传导入中，请稍候…';
  if (u.includes('/test')) return '连接测试中，请稍候…';
  return '处理中，请稍候…';
}

let pendingCount = 0;
let showTimer = null;
let loadingInstance = null;

/** 请求发出：计数 +1，超过 SHOW_DELAY_MS 仍有未完成请求才真正弹遮罩 */
export function beginProcessing(text) {
  pendingCount += 1;
  if (showTimer) return;
  showTimer = setTimeout(() => {
    showTimer = null;
    if (pendingCount > 0 && !loadingInstance) {
      loadingInstance = ElLoading.service({
        lock: true,
        text: text || '处理中，请稍候…',
        background: 'rgba(0, 0, 0, 0.35)'
      });
    }
  }, SHOW_DELAY_MS);
}

/** 请求结束：计数 -1，归零即关遮罩（未到延迟期的直接取消定时器，不闪） */
export function endProcessing() {
  pendingCount = Math.max(0, pendingCount - 1);
  if (pendingCount > 0) return;
  if (showTimer) {
    clearTimeout(showTimer);
    showTimer = null;
  }
  if (loadingInstance) {
    const inst = loadingInstance;
    loadingInstance = null;
    inst.close();
  }
}

/** 仅供单测复位内部状态 */
export function resetProcessingStateForTest() {
  if (showTimer) {
    clearTimeout(showTimer);
    showTimer = null;
  }
  loadingInstance = null;
  pendingCount = 0;
}
