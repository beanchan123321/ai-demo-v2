# B11-5 全站 ESLint 零错误收口与 standalone 入口配置化（2026-12-05）

任务：ADV-227 / Story ADV-215 / Epic ADV-78
上游：`B11-4f-ontology-20261205.md`

## 1. 本批范围

B11-4a~4f 每批收尾时都留了「本域 lint 已降到 N error，剩余为已知配置缺口」的尾巴。本批把这条尾巴一次性收掉：

- 8 个微应用的 ESLint error 清零（`npx eslint . --quiet` 全仓 0 error）。
- standalone 开发入口的路由前缀改由构建配置注入，消除未定义变量与写死前缀。
- 删除 5 处未使用变量。

**不改导航结构、不改视觉、不改后端契约、不改业务行为。**

写域：`web/apps/**`、`web/packages/shared/**`、`web/eslint.config.js`、`web/build/**`、`docs/**`、`agents/tasks/**`。

## 2. 排查结论

| 范围 | 收口前 | 收口后 |
| --- | --- | --- |
| `npx eslint apps --quiet` | 11 error | 0 |
| `npx eslint packages build tests --quiet` | 8 error | 0 |
| `npx eslint . --quiet` | 19 error | 0 |

## 3. standalone 入口：从「未定义变量/写死前缀」到构建配置注入

| 应用 | 收口前 | 问题 |
| --- | --- | --- |
| admin-api / admin-log / data-bi / data-warehouse / monitor | `createWebHistory('/micro/' + appCode + '/')` | `appCode` 从未定义，standalone 启动即 `ReferenceError` |
| agent / kb / ontology | `createWebHistory('/micro/agent/')` 等 | 前缀写死在代码里，与 vite `base` 重复，改前缀要改 8 处 |

统一改为：

```js
app.use(createRouter({ history: createWebHistory(import.meta.env.BASE_URL), routes }));
```

`BASE_URL` 由 `web/build/remote-config.js` 的 `base: '/micro/<appCode>/'` 在构建期注入，`<appCode>` 只在各应用 `vite.config.js` 声明一次。前缀从此是配置事实，不是代码字面量。

## 4. ESLint 配置与死代码

| 文件 | 处理 | 原因 |
| --- | --- | --- |
| `web/eslint.config.js` | 声明 `__BUILD_TIME__: 'readonly'` | vite `define` 注入的构建时间，属合法全局，构建契约不变 |
| `agent/AgentManage.vue` | 删除 `resetFilters()` | 无调用点 |
| `agent/SkillManage.vue` | 删除 `resetFilters()` | 无调用点 |
| `shell/AdminLayout.vue` | `catch (e)` → `catch` | 异常被拦截器统一处理，变量未使用 |
| `shell/Dashboard.vue` | 删除未使用的 `useRouter` 导入 | 无调用点 |
| `shell/Login.vue` | 删除未使用的 `notifyError` 导入 | 无调用点 |
| `shared/ShareDialog.vue`、`editorChartOption.js`×3、`biDashboardLayout.js` | 空 `catch` 补说明注释 | 行为不变（原本就是静默兜底），补注释后语义自解释 |
| `shared/datasetMetaCache.js` | `catch (e)` → `catch` | 异常变量未使用 |
| `shared/processing.js` | 删除未使用的 `SHOW_DELAY_MS` | 延迟显示逻辑已不在本模块，常量无引用 |
| `shared/tableActions.js` | `/[^\x00-\xff]/` → `codePointAt(0) > 0xff` | 等价的全角判断，去掉控制字符正则 |

## 5. 验证证据

| 项 | 命令 | 结果 |
| --- | --- | --- |
| 全仓 ESLint | `npx eslint . --quiet` | 0 error（收口前 19） |
| 单测 | `npm run test:unit` | 38 例通过，0 失败 |
| 全量构建 | `npm run build`（9 个 workspace） | 全部通过，`dist/remoteEntry.js` 8 个应用 + shell 均重新产出 |
| 残留硬编码 | `rg "appCode|/micro/(agent|kb|ontology)/" web/apps -g main-standalone.js` | 0 命中 |
| `git diff --check` | — | 通过（仅 CRLF 换行提示） |
| GitNexus | `scripts/gitnexus.ps1 detect-changes -Scope all` | 21 files / 7 symbols / affected 0 / risk low |

## 6. 遗留

- `npm run lint`（`--max-warnings 0`）仍会被存量模板风格 warning 挡住，本批只保证 error 归零；warning 批量格式化不在 B11 范围。
- GitNexus 索引未覆盖 `web/apps/ontology` 页面，需单独 `analyze` 补索引。
