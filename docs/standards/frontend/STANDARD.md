---
id: STD-FRONTEND
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: vue_developer
---

# Vue 前端领域总则

## 1. 目的和适用范围

Vue3 / TypeScript / Vite / Element Plus / Pinia。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| Vue 组件开发 | `docs/standards/frontend/vue-development.md` | 组合式API与web/apps入口 |
| TypeScript 使用 | `docs/standards/frontend/typescript.md` | 显式建模与禁止any |
| 组件封装 | `docs/standards/frontend/frontend-components.md` | props/emit 契约与复用 |
| CSS 与令牌 | `docs/standards/frontend/css.md` | 设计令牌与Stylelint |
| API 请求 | `docs/standards/frontend/api-requests.md` | 统一客户端与状态码语义 |
| 移动端适配 | `docs/standards/frontend/mobile-development.md` | viewport触控目标与safe-area |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-VUE-DEVELOPMENT-01 | 先定位实际Vue应用入口（web/apps/* 微前端工作区），新应用搭建单独批准范围 | 不得编造build/typecheck/test脚本 |
| SPEC-VUE-DEVELOPMENT-02 | 优先Vue3组合式与现有写法，组件保持单职责，复用Element Plus | 组件依赖与复用理由 |
| SPEC-TYPESCRIPT-01 | 沿用现有tsconfig；新增strict或编译策略须说明兼容影响 | 配置变化有范围评估 |
| SPEC-TYPESCRIPT-02 | API响应/异常/组件输入显式建模，未知外部数据先用unknown并校验 | 坏响应不能靠断言伪装有效 |
| SPEC-FRONTEND-COMPONENTS-01 | 优先复用既有组件和Element Plus，业务封装只补需求差异 | 使用处与复用评估 |
| SPEC-FRONTEND-COMPONENTS-02 | props/emit/slot定义类型、默认、校验及受控约定 | 父子状态一致性测试 |
| SPEC-CSS-01 | 颜色/间距/字号等设计值使用批准令牌，例外记录来源 | TOK-01映射与硬编码审查 |
| SPEC-CSS-02 | Stylelint使用现有配置，不恢复已决定关闭的误报规则 | docs/quality/DECISIONS逐条核对 |
| SPEC-API-REQUESTS-01 | 统一复用客户端和baseURL配置，不在组件散写环境域名 | 环境切换与路径拼接检查 |
| SPEC-API-REQUESTS-02 | 认证凭证按现有安全机制管理，不写日志/URL或不安全持久化 | 请求、存储和日志样本检查 |
| SPEC-MOBILE-DEVELOPMENT-01 | viewport与CSSpx正确，禁止禁用缩放以掩盖布局 | 真机/模拟器缩放检查 |
| SPEC-MOBILE-DEVELOPMENT-02 | 小屏保持核心动作可达，固定底栏处理safe-area和键盘遮挡 | 输入聚焦后底部操作仍可用 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [Vue 开发规范](vue-development.md)：8条规则，vue_developer，feature-development
- [TypeScript 规范](typescript.md)：8条规则，vue_developer，feature-development
- [组件规范](frontend-components.md)：8条规则，vue_developer，feature-development
- [CSS 规范](css.md)：8条规则，vue_developer，feature-development
- [API 请求规范](api-requests.md)：8条规则，vue_developer，feature-development
- [移动端开发规范](mobile-development.md)：8条规则，vue_developer，feature-development

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：当前无 Vue 页面；新建页面先在任务包定目录，状态矩阵映射 Figma 节点。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

### 高频正反例（组合式 API / 竞态 / 状态）

```vue
<!-- ✅ 推荐：<script setup> + computed + 卸载清理 + 加载/空/错/数据四态 -->
<script setup>
const loading = ref(true), error = ref(null), list = ref([]);
const total = computed(() => list.value.length);

onMounted(async () => {
  const ctrl = new AbortController();
  onUnmounted(() => ctrl.abort());
  try {
    list.value = await api.list(ctrl.signal);
  } catch (e) {
    if (!ctrl.signal.aborted) error.value = e;
  } finally {
    if (!ctrl.signal.aborted) loading.value = false;
  }
});
</script>
```

```ts
// ❌ 禁止：异步竞态不取消、卸载不清理
watch(keyword, async (kw) => {
  const r = await api.search(kw); // 快速输入时旧响应覆盖新响应
  list.value = r;
});
```

## 8. 工具、验证和证据

lint-js/lint-css，真实 scripts 存在后执行类型、组件和构建，再独立 UI 验收。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


