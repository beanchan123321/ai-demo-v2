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

## 补充（第四批：占位符边距 + 行高归一）

- **占位符边距根因**：空单元格原本是空白，补 "-" 时直接放在 x=0，没复用同列文本的单元格内边距，于是整列占位符贴左边缘、像「突出来」。修法：`cell.paddingLeft/Right=8`（与文本一致）+ `lineHeight=23` + `textAutoResize='NONE'` + `resize(cellW-16, 23)`，对齐方式跟同列文本（LEFT/CENTER）。校验用绝对坐标比对：占位符与同列普通文本的 `absoluteBoundingBox.x` 必须完全相等（用户页各列 471/591/721/981/1141/1281/1401/1611）。
- **GRID 行高的真相是 `gridRowSizes`，不是子节点 y**：`gridItemsPositioning='MANUAL'` 时，`layoutPositioning='AUTO'` 的子节点仍由网格轨道定位，直接写 `cell.y` 无效（只有 `ABSOLUTE` 子节点认 x/y）。踩坑：以为改 y 能重排，结果只有操作列那组 ABSOLUTE 单元格动了，其余列原地不动。正确做法：`table.gridRowSizes = Array(n).fill({type:'FIXED', value:40})`，再把 `table` 高度设为 `n*40`。
- **别用「读子节点求和」推父容器高度**：AUTO 父节点在写入瞬间读回的还是旧值，会把高度越算越大（本次被放大到 1412/2824，正确值是 560/562）。按结构公式手写：表体=`行数×40`；表容器=`header 40 + 表体`；卡片=`16 + 32 + (12 + 表容器) + 44(分页) + 16`；外壳=卡片+2。
- **空占位覆盖层会把网格挤歪**：用户页 x=1646 有 10 个 0 子节点的 `Sticky placeholder – Table Cell`，和操作列重叠且不可见，却作为流内子节点把 14 列×10 行挤成隐式行。把它们 `layoutPositioning='ABSOLUTE'` 摘出流即可，不必删除。
- **像素回归口径**：行分隔线 y 间隔恒为 40、每条 x 范围恒为内容宽 1574（页面坐标 297..1870）；占位符与普通文本的首个深色像素 inset 都是 9px（8px 内边距 + 抗锯齿）。
## 补充（第五批：日志管理整页骨架统一 + 规范 1.2.2）

- **整页骨架口径落规范**：页面布局模式规范升 1.2.0 新增 SPEC-UI-PAGE-PATTERNS-11（侧栏 248=Logo 80+菜单 320+弹性留白+AI 96；Header 64；主区 pad 24/32；内容列 1608 gap20：标题 68+AI 栏 72+提示 18+工具栏 68+表格卡片 562=操作栏 32+12+表容器 440+分页 44；表宽 1574、行高 40），弹窗背景必须复用当页列表最新设计；数据表格规范升 1.2.2（TABLE-06：行高 40 统一、紧凑 32 需显式声明、单行省略不撑高、弹窗克隆层同批归一）。
- **日志管理三页（57:2/58:2/59:2）全部按系统管理骨架重建**：侧栏 Logo+留白+AI 工作空间拼齐 1080、Main pad 32、Container 1608 gap20 AUTO；工具栏表单字段带 1px #CBD5E1 描边圆角 4；表格重排列宽至合计 1574、时间表头换 145:990 排序实例；操作日志删多余「导出」第三按钮并加 layoutGrow 弹性留白右对齐；异常日志补 10 条真实报错文案并删 10 个 Sticky placeholder。
- **详情弹窗背景**：89:16/90:14 旧 Body 删除后换成当页列表克隆（150:133/150:843）；克隆跨页要手动 x=0（90:2 曾残留 x=1960）。
- **分页器残留坑**：克隆分页器会带着旧数据态的页码按钮（异常日志曾出现「1-6 … 第1006页'4'」配「共 36 条」），克隆后必须按 total/10 页数裁剪 List 项并同步缩 List 宽；操作日志（13页）与访问审计（17330页）的 1-6…尾页形态为正确终态。
- **批准链轮换实操**：validate_design 规则总数常量 648→649；ADV-12-approved.json 六资产 sha 轮换（STANDARD/table/page-patterns/catalog/index/validate_design.py），catalog 与 approval 的 previous_sha256 各只保留一份（防止 apply_patch 追加造成重复键）；verify PASS 1754/0。
