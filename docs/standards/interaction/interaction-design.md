---
id: SPEC-INTERACTION-DESIGN
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: ui_ux_designer
---

# 交互规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

操作反馈、表单、弹层、异步和键盘交互。触发：新增交互或状态变化。责任单元：ui_ux_designer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：流程、状态表、组件和AC。

输出：事件状态表、反馈/焦点/恢复规则。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-INTERACTION-DESIGN-01 | MUST | 每个动作定义触发、前置、等待、成功、失败和取消 | 事件→状态→反馈可完整走查 |
| SPEC-INTERACTION-DESIGN-02 | MUST | 异步处理中防重复副作用，说明可取消性和重试行为 | 连点/慢响应/重试结果一致 |
| SPEC-INTERACTION-DESIGN-03 | MUST | 输入校验区分即时格式与提交业务校验，错误贴字段且可读 | 键盘定位首个错误 |
| SPEC-INTERACTION-DESIGN-04 | MUST | 模态框打开移动焦点，关闭回原触发点，Esc/遮罩按风险定义 | 焦点循环且背景不可操作 |
| SPEC-INTERACTION-DESIGN-05 | MUST | 状态变更用适当可访问通知，不以toast作为唯一长期错误信息 | 读屏和错误恢复检查 |
| SPEC-INTERACTION-DESIGN-06 | MUST | 破坏操作标明对象与影响，能撤销则定义时限/结果，不能假装撤销 | 取消/撤销无误作用 |
| SPEC-INTERACTION-DESIGN-07 | MUST | 路由离开、刷新和并发编辑定义草稿或丢失提示，按业务需求保留数据 | 未保存内容路径检查 |
| SPEC-INTERACTION-DESIGN-08 | MUST | 动效服从reduced-motion，不能阻断操作或制造不可停止闪烁 | 系统减弱动效时验证 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. **统一动效与焦点**：引入 `@web/shared/styles/motion.css`，使用 `--ai-motion-fast (150ms)` / `--ai-motion-base (220ms)` / `--ai-motion-slow (320ms)` 与 `--ai-ease-standard` / `--ai-ease-decelerate`，仅对 `transform` / `opacity` 做动画；使用 `<Transition name="ai-fade-slide">`、`ai-collapse`、`ai-list`、`ai-float-up`；全站生效 `prefers-reduced-motion: reduce` 与 `:focus-visible` 柔光焦点环。
3. **优雅渐进式表单校验**：表单容器加 `.ai-form`，输入中不暴力飘红（仅实时字数/格式/密码强度提示），`blur` 或提交时校验，重新输入即刻消错；错误态使用柔和光环（`box-shadow: 0 0 0 3px ...`），**禁止振动**，错误提示在文档流内流畅向下撑开，关键字段通过加 `.is-valid`；提交失败调用 `scrollToFirstFormError(formRef.value)` 滚动聚焦首个错误项。
4. **弹窗与抽屉分级**：`<= 6` 字段简短表单或强确认使用 `el-dialog`（`.ai-dialog.ai-dialog--sm` 480px / `--md` 640px / `--lg` 860px）；复杂配置、长表单或详情预览使用右侧 `el-drawer`（`.ai-drawer`）；毛玻璃遮罩 `backdrop-filter: blur(4px)` + 头部/底部 `sticky`；表单弹窗默认 `:close-on-click-modal="false"`，结合 `useFormDirtyGuard` 防误关丢稿。
5. **保存闭环与键盘效率**：使用 `useFormSubmitFlow` 与 `useKeyboardShortcuts`：未改动置灰或轻提示；提交中按钮锁宽并展示“保存中…”同时锁定表单；成功短暂展示 `✓ 已保存`（约 300ms）后优雅关闭并局部刷新；**失败严禁清空表单**；支持 `Ctrl/Cmd + S` 保存、筛选栏 `Enter` 直查、`Esc` 关闭非脏只读弹层。
6. **高频表格交互**：表格加 `.ai-table`，操作列最多外露 2~3 个 `.ai-btn-ghost` 其余收进“更多”下拉；勾选行滑入底部 `.ai-batch-bar`；筛选区配合 `.ai-filter-chips` + 一键重置 + URL 参数同步；ID/编码字段使用 `.ai-copyable` 悬浮一键复制。
7. 用键盘及失败注入走查每个分支，将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

未约定并发或取消语义不得只做视觉按钮；失败先修交互状态与真实行为差异。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例（Vue 3 + Element Plus）

```vue
<el-dialog v-model="visible" class="ai-dialog ai-dialog--md" :close-on-click-modal="false" :before-close="handleClose">
  <el-form ref="formRef" :model="form" :rules="rules" class="ai-form" label-width="96px">
    <el-form-item label="编码" prop="code" :class="{ 'is-valid': codeValid }">
      <el-input v-model="form.code" />
    </el-form-item>
  </el-form>
  <template #footer>
    <button class="ai-btn-secondary" @click="handleClose">取消</button>
    <button class="ai-btn-primary" :class="{ 'is-loading': saving }" :disabled="saving || !isDirty" @click="onSave">
      {{ submitLabel }}
    </button>
  </template>
</el-dialog>
```

保存按钮loading时禁重复提交，失败后仍显示输入与字段错误并调用 `scrollToFirstFormError(formRef.value)`；弹窗关闭把焦点送回“编辑”按钮。

### 异常或反例

- 保存失败却关闭弹窗或清空用户输入；
- 打开弹窗未设 `:close-on-click-modal="false"`，有未保存改动时误点遮罩直接丢稿；
- 输入第一个字符就全表单飘红，或使用整行粗红框导致布局剧烈跳动。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：正常/等待/失败/取消/重复/键盘路径均有预期和证据，反馈与真实数据状态一致。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/interaction/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





