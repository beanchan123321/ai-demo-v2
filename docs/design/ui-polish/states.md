# UI 收口 · 状态与令牌（ADV-122）

## StatusTag 全状态

| 状态 | tone | 文字 | 背景 | 描边 | 高度 | 内边距 | 圆角 | 字号 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 启用/正常/成功 | success | var(--success-strong) #047857 | var(--success-soft) #ecfdf5 | var(--border-default) #e2e8f0 | 24 | 0 9px | 4px | 12px/400 |
| 停用/离线/中性 | neutral | var(--ink-500) #64748b | var(--neutral-soft) #f1f5f9 | #e2e8f0 | 24 | 0 9px | 4px | 12px/400 |
| 失败 | danger | var(--danger-strong) #b91c1c | var(--danger-soft) #fef2f2 | #e2e8f0 | 24 | 0 9px | 4px | 12px/400 |
| 运行中 | info | var(--info-strong) #1d4ed8 | var(--info-soft) #eff6ff | #e2e8f0 | 24 | 0 9px | 4px | 12px/400 |
| 待执行 | warning | var(--warning-strong) #b45309 | var(--warning-soft) #fffbeb | #e2e8f0 | 24 | 0 9px | 4px | 12px/400 |
| 紧凑变体（size="sm"） | 任意 | 同上 | 同上 | 同上 | 20 | 0 7px | 4px | 12px/400 |

异常/边界：未知 value 回退 `String(value ?? '-')` + neutral；自定义 map 支持字符串或 {label, tone}。圆点已移除（Figma 47:460 无圆点），各页旧 `.dot` 覆盖一并清理。

## 首页缩略图状态

- 数据态：/overview 返回 kpis → 4 根迷你柱 + 趋势线；柱高 = 10 + round(62 × log10(v+1)/log10(max+1))，实测 72/44/60/35 对应 1286/48/326/17。
- 空态：kpis 为空显示「暂无指标」；接口异常 kpis=[] 同空态，无 console error。
- 容器：210×112（Figma 35:136）；390 视口下网格拉伸为 250×112。

## 内容区 padding 状态

| 路由族 | shell 默认 | 覆盖 | 依据 |
| --- | --- | --- | --- |
| /system、/log、/bi、/monitor | 24px 32px 32px | — | Figma 47:192（x=32, y=24） |
| /warehouse | — | 24px（.is-warehouse） | Figma 60:174（x=24, y=24） |
| /home | — | 24px（.is-home） | Figma 35:6 |
| ≤900px 全部 | — | 16px | 响应式基线 |

弹层/焦点：本次不新增弹层；StatusTag 无交互焦点语义。
