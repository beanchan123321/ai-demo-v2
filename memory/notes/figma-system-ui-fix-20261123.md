---
topic: figma-system-ui-fix-20261123
conclusion: Figma 系统管理页视觉修正批次的方法与两个踩坑：危险按钮泛化规则会误伤表格单元格；排序指示器是「排序表头」组件实例的可覆盖子节点
source: Bean 会话（LOCAL-20261123-SYSTEM-UI-FIX，ADV-103）
last_verified: 2026-11-23
class: pattern
---

# Figma 系统管理页视觉修正（2026-11-23）

## 现状

系统管理 8 个列表页 + 6 个弹窗存在 8 类视觉问题（按钮背景/边框缺失、删除危险色不一致、radio 文案带状态色、排序框无边框、表头排序图标全列铺开、批量导入缺模板与弹窗、确认按钮带图标），已在 Figma 文件 HMQcM06vmEIs2vjctF2Hjo 逐节点修正并同步 docs/standards/ui-ux（1.1.0）。

## 根因

1. 画板多为克隆+实例组合：列表页、弹窗背景层、可复用组件三层各自持有节点副本，只改源页面不会传导到弹窗背景克隆。
2. 表头排序图标不是独立图标，而是「排序表头 · X」实例内的 Sort indicators 子树，可在实例上做 visible=false 覆盖。
3. 按「包含删除文案的按钮框」泛化上危险色时，会命中表格操作列单元格（白色填充 + 浅描边的 Table Cell/Button），造成大面积误伤。

## 结论

- 视觉泛化规则必须带强信号约束（如占位文本色 #94a3b8、明确按钮尺寸区间），并先小样本验证再全量执行；误伤后按原始状态逐节点回滚。
- 弹窗背景克隆层的同类问题用「在全部画板上跑同一泛化规则」解决，而非手改每个克隆。
- 排序指示器治理 = 保留时间列实例、对其余实例的 Sort indicators 设 visible=false，一处规则覆盖全部页面与弹窗背景。

## 复用条件

后续对同一 Figma 文件做批量视觉治理时：先 get_metadata/use_figma 盘点节点模式，小样本试跑，全量应用（含弹窗背景克隆），逐页截图回归；涉及已批准规范资产时同步轮换批准链哈希（catalog/index/STANDARD/正文四件套 + validate 常量）。

## 补充（第三批：空值占位 + 固定值列 + 溢出截断）

- 空值统一用半角 "-"，次要色 #94a3b8，随列对齐；53 个空单元格已填充（排除 checkbox 列与 Sticky 占位）。
- 固定值列（状态/菜单类型/是否可见/性别/权限类型）已确认全部居中，无需再改对齐。
- **Figma 文本截断踩坑**：只设 `textTruncation='ENDING'` 与 `maxLines` 不会收敛高度，节点仍按原 2 行（h=46）渲染。可靠做法：先 `await figma.loadFontAsync({family:'Noto Sans SC', style:'Regular'})`（未加载字体会直接报 "Cannot write to node with unloaded font"，且 `textAutoResize`/`maxLines`/`textTruncation` 全部写入失败）→ `textAutoResize='NONE'` → `resize(w, 单行行高)` → 再把承载它的 Container 同步 resize 到单行高度，才能与同行其他单元格对齐。
- 该 API 版本 `maxLines` 读回恒为 null，不能作为校验依据；校验看 `textAutoResize==='TRUNCATE'`、`textTruncation==='ENDING'` 与高度=单行行高。
