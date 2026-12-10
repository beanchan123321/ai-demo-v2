import { test, expect } from '@playwright/test';

/**
 * 等保三权分立角色（业务操作员）创建 + 4 角色独立工作守则文档创建与全流程 E2E 测试
 *
 * 运行前置（因登录页启用图形验证码，不绕过或查缓存求解验证码）：
 *   $env:E2E_BASE_URL="http://localhost:3000"
 *   $env:E2E_TOKEN="<已登录浏览器的BearerToken>"
 *   npx playwright test --config=quality/playwright/playwright.config.js role-and-kb-lifecycle.spec.js
 */

if (process.env.E2E_STORAGE_STATE) {
  test.use({ storageState: process.env.E2E_STORAGE_STATE });
}

const EXCLUDED_ROOT_MENUS = ['系统管理', '日志管理'];
const EXCLUDED_PERM_MODULES = new Set([
  '系统管理', '用户管理', '角色管理', '菜单管理', '权限管理',
  '组织管理', '角色组管理', '系统消息', '系统配置', '微服务管理',
  '日志管理', '操作日志', '异常日志', '访问审计'
]);
const BUSINESS_ROOT_MENUS = [
  '数据仓库',
  'BI看板',
  '监控管理',
  '知识库',
  'AI 设置',
  '智能体中心',
  '企业本体中枢'
];

const ROLE_DOCS = [
  {
    title: '超级管理员（SUPER_ADMIN）工作守则',
    content: `# 超级管理员（SUPER_ADMIN）工作守则

## 一、定位与职责边界
超级管理员作为企业智能中枢（Enterprise Intelligence Hub）最高治理角色，承担全平台安全兜底、高危变更复核、全局策略仲裁与跨部门授权审批监督职责。依据等保 2.0 三权分立原则，超级管理员不直接替代系统管理员执行日常账号与菜单运维，不替代业务操作员进行数据加工或知识库内容生产，更不得越权篡改、屏蔽或删除安全审计日志。

## 二、周期登录与巡检要求
1. **巡检频次**：每周至少登录平台复核 **2 天**（自然周内累计有效登录并完成复核 ≥ 2 天），低于 2 天记为周期巡检不达标。
2. **核心巡检项**：核查「审批中心」积压的高危工单、跨单位知识空间授权申请、AI 网关配额与护栏策略变更、以及系统管理员与数据审计员上报的异常闭环情况。
3. **全局基线核验**：每月初检查各子系统默认安全策略（口令复杂度、会话超时、SM4 传输加密与图形验证码开关），确认未被人为弱化。

## 三、高危操作与审批规范
1. 涉及全站级角色权限调整、租户级密钥或大模型供应商切换、微应用上下线、以及批量数据归档与清理时，必须先核对书面业务工单与影响面评估报告，严禁口头授权直接执行。
2. 严禁将超级管理员账号多人共用、转借或写入自动化脚本长期托管；临时应急接管操作完成后，须在当日形成完整复核说明并通知数据审计员留痕归档。
3. 定期每月复盘一次「调用审计与成本」及「访问审计」汇总报表，对长期闲置的高权限账号或异常调用趋势提出收敛建议，确保高危权限最小化与三权分立持续有效。

## 四、违规处置与考核问责
1. 若因超级管理员未按期复核审批、违规转借账号或绕过审批流导致安全事件，须由安全委员会启动问责复盘，并在 24 小时内完成权限回收、凭据轮换与影响面清查。
2. 每季度须组织一次三权分立交叉演练与权限盘点，输出《超级管理员季度合规自查记录》留档备查，确保平台治理规则长期有效落地。`
  },
  {
    title: '系统管理员（SYS_ADMIN）工作守则',
    content: `# 系统管理员（SYS_ADMIN）工作守则

## 一、定位与职责边界
系统管理员负责企业智能中枢平台基础设施、组织账号体系、角色菜单授权、系统参数配置及微服务运行态治理。依据等保 2.0 三权分立要求，系统管理员专注于“管系统、管配置、管授权”，严禁擅自查阅业务明细数据或知识库私有文档正文，严禁以任何方式清除、屏蔽或修改「日志管理」下的操作日志、异常日志与访问审计记录。

## 二、周期登录与巡检要求
1. **巡检频次**：每周至少登录系统检查 **4 天**（即每周登录天数 >= 4 天）；若周/周期登录天数少于 4 天，则判定为**不合格**。
2. **日常巡检项**：
   - 登录「微服务管理」与「系统配置」，核对核心服务健康状态、Nacos 注册实例与运行配置一致性；
   - 核查「用户管理」「角色管理」「组织管理」，及时禁用离职、调岗或长期未登录的僵尸账号；
   - 跟进「系统消息」与网关异常告警，核对 Redis、MySQL、RocketMQ 等中间件连接池与磁盘水位，确保平台可用性满足业务连续性要求。

## 三、变更与故障处置规范
1. 新增或调整角色菜单与按钮权限时，必须严格遵守三权分立互斥清单，禁止为业务操作员授予「系统管理」「日志管理」权限，禁止为数据审计员授予业务写权限或系统配置修改权限。
2. 任何生产配置或路由策略变更前须完成备份与回滚预案登记，变更窗口优先避开业务高峰期。
3. 发现服务宕机、认证异常或中间件连接波动时，须在 30 分钟内响应定位，留存处置记录并同步相关业务方与数据审计员。

## 四、账号安全与考核要求
1. 系统管理员本人账号须启用强口令与定期轮换机制，不得使用弱口令或明文保存凭据；离岗或休假超过 3 个工作日须提前完成系统管理员 AB 角交接。
2. 周巡检天数不足 4 天、未及时清理离职账号或未按规范留存变更记录的，周期考核记为不合格并限期整改，连续两次不合格暂停系统授权操作权限。`
  },
  {
    title: '数据审计员（DATA_AUDITOR）工作守则',
    content: `# 数据审计员（DATA_AUDITOR）工作守则

## 一、定位与职责边界
数据审计员是企业智能中枢平台独立的合规监督与安全审计角色，负责对系统运行、用户访问、数据流转及 AI 调用全链路进行事中监督与事后追溯。依据等保 2.0 三权分立原则，数据审计员仅保留「日志管理」（操作日志、异常日志、访问审计）与「系统消息」相关审计查看权限，不参与系统参数修改、账号授权及业务数据生产。

## 二、周期登录与审计要求
1. **审计频次**：每周至少登录平台开展独立审计 **2 天**，并保存周期审计核查结论，作为等保合规检查留痕依据。
2. **重点审计项**：
   - 「操作日志」：核查角色创建、权限变更、文档删除与归档、数据同步任务启停等敏感操作是否具备合法工单依据；
   - 「异常日志」：排查高频 401/403 越权探测、接口异常堆栈、SM4 加解密校验失败及网关限流拦截事件；
   - 「访问审计」：识别非工作时间批量导出、跨部门越权读取、异常 IP 登录及高频接口探测行为。

## 三、违规通报与闭环规范
1. 审计过程中发现越权操作、权限互斥失效、异常导出或日志断流风险时，须在当日内通过「系统消息」及正式工单通报系统管理员与超级管理员，严禁知情不报或私下抹平。
2. 对重大安全事件或整改项须建立独立跟踪台账，明确责任人、整改时限与验证标准；复核整改结果并确认风险清零后方可关闭审计跟踪项，确保全过程客观、独立、可追责。

## 四、审计独立性与保密义务
1. 数据审计员在调阅日志过程中接触到的脱敏前上下文或业务元数据仅限合规核查使用，严禁私自下载留存、截屏外传或向无关人员传播，确保审计工作本身符合最小必要与数据保密原则。
2. 每月末须输出《月度安全审计与越权核查简报》，汇总本月操作异常、高危拦截、权限变更核验、敏感数据访问统计与整改闭环率，经复核签字后提交超级管理员归档备查。`
  },
  {
    title: '业务操作员（BIZ_OPERATOR）工作守则',
    content: `# 业务操作员（BIZ_OPERATOR）工作守则

## 一、定位与职责边界
业务操作员负责企业智能中枢日常业务运营与智能化能力使用，覆盖「数据仓库」「BI看板」「监控管理」「知识库」「AI 设置」「智能体中心」「企业本体中枢」七大业务域。依据等保 2.0 三权分立原则，业务操作员不持有「系统管理」与「日志管理」菜单及权限，不得尝试越权访问账号授权、系统配置或审计日志接口。

## 二、周期登录与业务巡检要求
1. **作业频次**：每周至少登录平台开展业务巡检与操作 **3 天**，保障数据同步、看板指标与知识库内容持续有效。
2. **核心作业项**：
   - 数据与监控：巡检数据源连通性、SeaTunnel 同步状态、Doris 物化视图与监控告警事件，及时响应业务规则告警；
   - 知识与智能体：维护知识空间、分类目录与文档生命周期，配合验证 RAG 检索命中效果、评测集指标与智能体工作台问答质量。

## 三、知识库文档与操作合规规范
1. 上传、编辑或替换知识库规范文档时，须确保标题明确、结构完整、权限归属单位准确；现行已审批文档需要修订时，应通过「上传新版」保持版本连续，禁止私自绕过审批流程发布未核验内容。
2. 提交审批后须关注「双速同步」列中的检索索引与语义加工状态，若出现失败或待加工提示应及时触发「重试语义加工」，并在「RAG 检索调试」页核验多路召回命中效果。

## 四、数据安全与日常自律
1. 严禁在知识库正文、智能体提示词或看板备注中明文粘贴密钥、Token、数据库连接串或个人敏感隐私数据；发现跨部门可见范围配置异常时，应立即撤回或下线并上报系统管理员处理。
2. 业务操作员离岗或岗位调整前，须在系统管理员协助下完成所负责知识空间、数据同步任务、BI 看板、监控规则与智能体应用的权限及交接清单核验，确保业务连续运行且不留无主资产或孤儿任务。`
  }
];

test.describe('等保三权分立角色与4角色文档全流程 E2E', () => {
  test.beforeEach(async ({ page, context }) => {
    const token = process.env.E2E_TOKEN;
    const storageStatePath = process.env.E2E_STORAGE_STATE;
    test.skip(!token && !storageStatePath, '请先通过 E2E_TOKEN 或 E2E_STORAGE_STATE 注入已认证会话');

    if (token) {
      await context.addInitScript((t) => {
        window.localStorage.setItem('token', t);
        window.localStorage.setItem('access_token', t);
      }, token);
    }
    await page.goto('/', { waitUntil: 'domcontentloaded' });
  });

  test('1. /system/role 创建业务操作员角色并分配除系统管理/日志管理外的菜单与权限', async ({ page }) => {
    await page.goto('/system/role', { waitUntil: 'networkidle' });
    await expect(page.locator('.role-list-container')).toBeVisible();

    const existingRow = page.locator('.el-table__row', { hasText: 'BIZ_OPERATOR' });
    if ((await existingRow.count()) === 0) {
      await page.getByRole('button', { name: '新增角色' }).click();
      const addDrawer = page.locator('.el-drawer', { hasText: '新增角色' });
      await expect(addDrawer).toBeVisible();
      await addDrawer.getByPlaceholder('请输入角色名称').fill('业务操作员');
      await addDrawer.getByPlaceholder('请输入角色编码').fill('BIZ_OPERATOR');
      await addDrawer.locator('textarea').fill('等保三权分立业务操作员，拥有除系统管理与日志管理外的全部业务菜单与权限');
      await addDrawer.getByRole('button', { name: '确定' }).click();
      await expect(addDrawer).toBeHidden();
    }

    const targetRow = page.locator('.el-table__row', { hasText: 'BIZ_OPERATOR' }).first();
    await expect(targetRow).toBeVisible();

    await targetRow.getByRole('button', { name: '分配菜单' }).click();
    const menuDrawer = page.locator('.el-drawer', { hasText: '分配菜单' });
    await expect(menuDrawer).toBeVisible();
    await expect(menuDrawer.locator('.el-tree-node').first()).toBeVisible();

    for (const rootName of EXCLUDED_ROOT_MENUS) {
      const node = menuDrawer.locator('.el-tree-node', { hasText: rootName }).first();
      const checkbox = node.locator('> .el-tree-node__content .el-checkbox');
      if (await checkbox.locator('.is-checked').count()) {
        await checkbox.click();
      }
    }
    for (const bizName of BUSINESS_ROOT_MENUS) {
      const node = menuDrawer.locator('.el-tree-node', { hasText: bizName }).first();
      const checkbox = node.locator('> .el-tree-node__content .el-checkbox');
      if ((await checkbox.locator('.is-checked').count()) === 0) {
        await checkbox.click();
      }
    }
    await menuDrawer.getByRole('button', { name: '确定' }).click();
    await expect(menuDrawer).toBeHidden();

    await targetRow.getByRole('button', { name: '分配权限' }).click();
    const permDrawer = page.locator('.el-drawer', { hasText: '分配权限' });
    await expect(permDrawer).toBeVisible();
    await expect(permDrawer.locator('.el-table__row').first()).toBeVisible();

    const headerCheckbox = permDrawer.locator('thead .el-checkbox');
    if ((await headerCheckbox.locator('.is-checked').count()) === 0) {
      await headerCheckbox.click();
    }

    const permRows = permDrawer.locator('tbody .el-table__row');
    const rowCount = await permRows.count();
    for (let i = 0; i < rowCount; i += 1) {
      const row = permRows.nth(i);
      const moduleName = (await row.locator('td').nth(1).innerText()).trim();
      if (EXCLUDED_PERM_MODULES.has(moduleName)) {
        const cb = row.locator('.el-checkbox');
        if (await cb.locator('.is-checked').count()) {
          await cb.click();
        }
      }
    }
    await permDrawer.getByRole('button', { name: '确定' }).click();
    await expect(permDrawer).toBeHidden();
  });

  test('2. /kb/documents 创建 4 角色独立守则文档（800-1500字）、验证全流程并归档下线旧《系统管理规范》', async ({ page }) => {
    for (const doc of ROLE_DOCS) {
      expect(doc.content.length, `${doc.title} 字数应在 800-1500`).toBeGreaterThanOrEqual(800);
      expect(doc.content.length, `${doc.title} 字数应在 800-1500`).toBeLessThanOrEqual(1500);
    }

    await page.goto('/kb/documents', { waitUntil: 'networkidle' });

    // 1) 为 4 个角色分别创建文档并走完 编辑 -> 提交审批 -> 审批记录 -> 切片 流程
    for (const doc of ROLE_DOCS) {
      const existing = page.locator('.el-table__row', { hasText: doc.title });
      if ((await existing.count()) === 0) {
        await page.getByRole('button', { name: /新建文档|新增文档/ }).click();
        const createDrawer = page.locator('.el-drawer', { hasText: /新建文档|新增文档/ });
        await expect(createDrawer).toBeVisible();
        await createDrawer.locator('input').first().fill(doc.title);
        await createDrawer.locator('textarea').first().fill(doc.content);
        await createDrawer.getByRole('button', { name: /保存|确定/ }).click();
        await expect(createDrawer).toBeHidden();
      }

      const row = page.locator('.el-table__row', { hasText: doc.title }).first();
      await expect(row).toBeVisible();

      const editBtn = row.getByRole('button', { name: '编辑' });
      if (await editBtn.count()) {
        await editBtn.click();
        const editDrawer = page.locator('.el-drawer', { hasText: /编辑文档/ });
        await expect(editDrawer).toBeVisible();
        await editDrawer.locator('textarea').first().fill(doc.content);
        await editDrawer.getByRole('button', { name: /保存|确定/ }).click();
        await expect(editDrawer).toBeHidden();
      }

      const submitBtn = row.getByRole('button', { name: '提交审批' });
      if (await submitBtn.count()) {
        await submitBtn.click();
      }

      await row.getByRole('button', { name: '审批记录' }).click();
      const historyDrawer = page.locator('.el-drawer', { hasText: /审批记录/ });
      await expect(historyDrawer).toBeVisible();
      await historyDrawer.locator('.el-drawer__close-btn').click();
      await expect(historyDrawer).toBeHidden();

      await row.getByRole('button', { name: '切片' }).click();
      const chunkDrawer = page.locator('.el-drawer', { hasText: /切片/ });
      await expect(chunkDrawer).toBeVisible();
      await chunkDrawer.locator('.el-drawer__close-btn').click();
      await expect(chunkDrawer).toBeHidden();
    }

    // 2) 下线/清理旧《系统管理规范》（已审批文档走「归档下线」，草稿态走「删除」）
    const oldSpecRow = page.locator('.el-table__row', { hasText: '系统管理规范' }).first();
    if (await oldSpecRow.count()) {
      const deleteBtn = oldSpecRow.getByRole('button', { name: '删除' });
      const archiveBtn = oldSpecRow.getByRole('button', { name: '归档下线' });
      if (await deleteBtn.count()) {
        await deleteBtn.click();
      } else if (await archiveBtn.count()) {
        await archiveBtn.click();
      }
      const confirmBox = page.locator('.el-message-box');
      if (await confirmBox.isVisible()) {
        await confirmBox.getByRole('button', { name: /确定|确认/ }).click();
      }
    }
  });
});
