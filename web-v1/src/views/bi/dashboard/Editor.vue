<!-- @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar 整改：S3358/S3776/S4144/S7750/S7754/S7781/S7784/S7744/S7762/S9382 JS 修复 + MouseEvent 键盘可达性 + S9423/S9449/S7924 CSS 修复（行为不变）；S6819 移除 7 处冗余 role="button"（保留 tabindex/keydown）、S7744 去掉空对象展开-->
<!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：拖拽加图（画布局部 loading）/克隆/导出Excel/过滤行删除补触发点转圈（addingChart/cloningId/exportingChartId/removingFilterId），配合 api 层豁免全局遮罩-->
<!--@AI-GEN:2026-11-17 [FIX] by [GLM] CHB OCR：移除永不可见的数据集下拉 loading 绑定；过滤行字段 loading 改按数据集键+请求序号-->
<!--@AI-GEN:2026-11-17 [FIX] by [GLM] CHB Sonar S6853/InputWithoutLabelCheck：布局包装 label 改 div.layout-field（CSS 选择器同步）+ 控件 aria-label；2 个 file input 补 id/aria-label-->
<!--//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（外观：发布按钮 success→primary 跟随皮肤）-->
<!--//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（外观：编辑器外壳硬编码绿换 --ai-color-primary 令牌，画布组件默认值保持绿色域）-->
<!--AI-GEN:2026-11-13 [MOD] by [GLM] CHB 设计器内蓝色交互色统一转绿：组件库选中态/图表类型选中/画布拖拽与选中框/缩放手柄/Tab 与按钮组件默认色（图表配色预设保持不变）-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 设计器内保存/发布/存模板/重命名/画布样式补 ensurePermission 守卫（无编辑权限不允许执行；路由侧另有 meta.perm 拦截 URL 直达）-->
<!--AI-GEN:2026-10-23 [MOD] by [GLM] CHB-->
//AI-GEN:2026-11-11 [MOD] by [GLM] CHB 图表名称/标题、存为模板名、过滤标签补 maxlength128 对齐
bi_chart_view/bi_panel_template/bi_panel_filter DDL //@AI-GEN:2026-10-23 [FIX] by [GLM] CHB -
修复数据集选择弹窗中当前绑定项未反选标识
<template>
  <div class="editor-container">
    <!-- 顶部工具栏 -->
    <div class="editor-toolbar">
      <div class="toolbar-left">
        <el-button @click="$router.push('/bi/dashboard')"
          ><el-icon><ArrowLeft /></el-icon>返回</el-button>
        <!--AI-GEN:2026-10-16 [MOD] by [GLM] ZR（点击名称行内重命名）-->
        <!-- @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题16）重命名加 saving 态：保存期间输入框与确认禁用，
             成功/失败均有明确反馈，失败恢复原标题可重试 -->
        <template v-if="renamingName">
          <el-input
            ref="renameInputRef"
            v-model="renameDraft"
            size="small"
            style="width: 220px"
            maxlength="50"
            :disabled="renamingSaving"
            @keyup.enter="confirmRename"
            @keyup.esc="!renamingSaving && (renamingName = false)"
            @blur="confirmRename"
          />
          <el-button
            size="small"
            type="primary"
            :loading="renamingSaving"
            :disabled="renamingSaving"
            style="margin-left: 6px"
            @click="confirmRename"
            >确认</el-button>
        </template>
        <span
          v-else
          class="panel-title panel-title-editable"
          role="button" tabindex="0"
          title="点击重命名"
          @click="startRename"
          @keydown.enter="startRename"
        >
          {{ panelName }}
          <el-icon style="margin-left: 4px; opacity: 0.6"><EditPen /></el-icon>
        </span>
        <el-tag :type="panelStatus === 'published' ? 'success' : 'info'" size="small">
          {{ panelStatus === 'published' ? '已发布' : '草稿' }}
        </el-tag>
      </div>
      <div class="toolbar-right">
        <el-select
          v-model="canvasPreset"
          size="small"
          style="width: 180px"
          @change="applyCanvasPreset"
          title="画布预设"
        >
          <el-option label="📺 大屏监控 (1920×1080)" value="monitor-screen" />
          <el-option label="🖥️ PC 报表 (1920×800)" value="pc-report" />
          <el-option label="📺 宽屏展示 (2560×1080)" value="ultrawide" />
          <el-option label="📱 移动端 (375×667)" value="mobile" />
          <el-option :label="'自定义 (' + globalStyle.width + '×' + globalStyle.height + ')'" value="custom" />
        </el-select>
        <!-- @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题18）顶栏显式吸附开关：snapEnabled 控制拖动/缩放/拖入的
             网格吸附（与是否显示网格解耦），随 globalStyle 持久化（panelStyle）自动保存 -->
        <el-tooltip content="网格吸附：拖动/缩放/拖入按 40px 网格线取整（与是否显示网格无关）" placement="bottom">
          <div class="toolbar-snap-toggle">
            <el-icon :class="{ 'snap-active': globalStyle.snapEnabled }"><Grid /></el-icon>
            <el-switch v-model="globalStyle.snapEnabled" size="small" />
          </div>
        </el-tooltip>
        <el-button @click="openGlobalStyle"
          ><el-icon><Brush /></el-icon>画布样式</el-button>
        <!--AI-GEN:2026-11-10 [MOD] by [GLM] ZR（面板级过滤组件入口暂时隐藏：过滤能力已组件化收进小组件-过滤组件分组；
            存量已配置的面板过滤仍在顶部过滤栏渲染生效，恢复入口时移除 v-if="false" 即可）-->
        <el-button
          v-if="false"
          @click="
            showFilterDialog = true;
            loadPanelFilters();
          "
          ><el-icon><Filter /></el-icon>过滤组件</el-button>
        <el-button @click="showShareDialog = true" v-if="hasPermission('bi:panel:share')"
          ><el-icon><Share /></el-icon>分享</el-button>
        <el-button @click="handleCapture"
          ><el-icon><Camera /></el-icon>截图</el-button>
        <el-button @click="handlePreview"
          ><el-icon><View /></el-icon>预览</el-button>
        <el-button @click="handleSaveAsTemplate" v-if="hasPermission('bi:template:save')"
          ><el-icon><DocumentCopy /></el-icon>存为模板</el-button>
        <el-button type="primary" @click="handleSave" :loading="saving" v-if="hasPermission('bi:chart:save')">
          <el-icon><Check /></el-icon>保存
        </el-button>
        <!--AI-GEN:2026-10-16 [NEW] by [GLM] ZR（设计器内发布：先保存当前设计再选范围）-->
        <el-button type="primary" @click="handlePublishFromEditor" :loading="publishingFromEditor">
          <el-icon><Promotion /></el-icon>{{ panelStatus === 'published' ? '重新发布' : '发布' }}
        </el-button>
      </div>
    </div>

    <!--AI-GEN:2026-10-16 [NEW] by [GLM] ZR（发布范围弹窗：与驾驶舱管理列表共用组件）-->
    <PublishScopeDialog
      v-model="publishDialogVisible"
      :panel-id="panelId ? String(panelId) : ''"
      :current-scope="currentPublishScope"
      @published="onPublished"
    />

    <!-- 三栏布局 -->
    <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（挂载加载面板局部 loading 绑编辑器主内容容器，非全屏遮罩）-->
    <div class="editor-body" v-loading="editorLoading">
      <!-- 左侧: 组件库（AI-GEN:2026-11-09 [MOD] by [GLM] ZR：按产品文档重构为图标分类栏+7 分类面板，替代原图表/媒体/功能三分类；组件 type 值不变，存量看板零影响） -->
      <div class="palette-rail">
        <div
          v-for="cat in paletteCategories"
          :key="cat.key"
          class="rail-item"
          :class="{ active: activePaletteCategory === cat.key }"
          :title="cat.label"
          role="button" tabindex="0"
          @click="activePaletteCategory = cat.key"
          @keydown.enter="activePaletteCategory = cat.key"
        >
          <el-icon :size="18"><component :is="cat.icon" /></el-icon>
          <span class="rail-label">{{ cat.label }}</span>
        </div>
      </div>
      <div class="left-panel">
        <div class="panel-header">{{ activeCategory.label }}</div>
        <el-input
          v-model="componentSearch"
          placeholder="搜索组件名称"
          clearable
          size="small"
          style="margin: 8px 0"
          :prefix-icon="'Search'"
        />
        <!-- @AI-GEN:2026-11-12 [MOD] by [GLM] ZR 统一交互：图表与组件一律拖拽到画布添加（取消点击添加/点击选中） -->
        <div class="palette-drag-tip">拖拽到画布添加</div>

        <div v-for="group in activePaletteGroups" :key="activePaletteCategory + ':' + group.title" class="comp-group">
          <div
            v-if="group.title"
            class="comp-group-head"
            role="button" tabindex="0"
            @click="toggleGroup(activePaletteCategory + ':' + group.title)"
            @keydown.enter="toggleGroup(activePaletteCategory + ':' + group.title)"
          >
            <span class="group-title">{{ group.title }}</span>
            <el-tag size="small" type="info">{{ group.items.length }}</el-tag>
          </div>
          <div v-show="!groupCollapsed(activePaletteCategory, group)" class="chart-palette">
            <div
              v-for="item in group.items"
              :key="item.type"
              class="chart-type-item"
              draggable="true"
              :title="`拖拽「${item.label}」到画布`"
              @dragstart="onPaletteItemDragStart($event, item)"
              @dragend="onComponentDragEnd"
            >
              <el-icon :size="18"><component :is="item.icon" /></el-icon>
              <span class="ct-label">{{ item.label }}</span>
            </div>
          </div>
        </div>
        <div v-if="activePaletteGroups.length === 0" class="empty-tip">无匹配组件</div>

        <!-- 图表与组件列表（AI-GEN:2026-11-09 [NEW] by [GLM] ZR：画布组件（图片/文字/视频/按钮/概览组件等）纳入列表，
             点击选中定位（画布高亮+右侧属性面板），支持快速删除；图表行为不变） -->
        <div class="panel-header" style="margin-top: 16px">图表与组件</div>
        <div class="chart-list">
          <div
            v-for="item in leftPanelItems"
            :key="item.kind + '-' + item.key"
            class="chart-list-item"
            :class="{ active: item.kind === 'chart' ? activeChartId === item.id : activeComponentIdx === item.idx }"
            role="button" tabindex="0"
            @click="item.kind === 'chart' ? focusChartFromList(item.chart) : focusComponentFromList(item.idx)"
            @keydown.enter="item.kind === 'chart' ? focusChartFromList(item.chart) : focusComponentFromList(item.idx)"
          >
            <span class="cl-name">{{ item.name }}</span>
            <el-tag v-if="item.kind === 'component'" size="small" type="warning" class="cl-tag">组件</el-tag>
            <el-button
              link
              type="danger"
              size="small"
              @click.stop="item.kind === 'chart' ? removeChart(item.chart) : removeComponent(item.idx)"
            >
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
          <div v-if="leftPanelItems.length === 0" class="empty-tip">暂无图表或组件</div>
        </div>
      </div>

      <!-- 中间: 画布区域 -->
      <div
        ref="canvasAreaElement"
        class="canvas-area"
        @dragover.prevent="onCanvasDragOver"
        @drop="onCanvasDrop"
        @dragenter="canvasDragOver = true"
        @dragleave.self="canvasDragOver = false"
      >
        <!-- 过滤组件栏 -->
        <div class="filter-bar" v-if="panelFilters.length > 0">
          <div v-for="flt in panelFilters" :key="flt.id" class="filter-bar-item">
            <span class="filter-bar-label">{{ flt.label || flt.filterType }}</span>
            <el-select
              v-if="flt.filterType === 'select'"
              v-model="filterValues[flt.id]"
              :placeholder="flt.label || '选择'"
              size="small"
              clearable
              style="width: 160px"
              @change="onPanelFilterChange"
            >
              <el-option
                v-for="opt in parseFilterOptions(flt.optionsJson)"
                :key="opt.value"
                :label="opt.label"
                :value="opt.value"
              />
            </el-select>
            <!--@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 时间组件全站统一：占位改「开始时间/结束时间」（CTL-04）-->
            <el-date-picker
              v-else-if="flt.filterType === 'daterange'"
              v-model="filterValues[flt.id]"
              type="daterange"
              value-format="YYYY-MM-DD"
              range-separator="至"
              size="small"
              start-placeholder="开始时间"
              end-placeholder="结束时间"
              style="width: 260px"
              @change="onPanelFilterChange"
            />
            <el-input
              v-else-if="flt.filterType === 'text'"
              v-model="filterValues[flt.id]"
              :placeholder="flt.label || '输入'"
              size="small"
              clearable
              style="width: 160px"
              @change="onPanelFilterChange"
            />
            <el-input-number
              v-else
              v-model="filterValues[flt.id]"
              size="small"
              style="width: 140px"
              @change="onPanelFilterChange"
            />
          </div>
          <el-button size="small" type="primary" @click="applyPanelFilters">应用</el-button>
          <el-button size="small" @click="resetPanelFilters">重置</el-button>
        </div>

        <!-- 下钻路径面包屑 -->
        <div class="drill-breadcrumb" v-if="drillPath.length > 0 && activeChart">
          <el-button link size="small" @click="drillBack(activeChart, 0)">根层级</el-button>
          <template v-for="(dp, di) in drillPath" :key="di">
            <el-icon style="margin: 0 4px; color: #909399"><ArrowRight /></el-icon>
            <el-button link size="small" @click="drillBack(activeChart, di + 1)"
              >{{ dp.label }}: {{ dp.value }}</el-button>
          </template>
        </div>

        <div class="canvas-viewport" :style="canvasViewportStyle">
          <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（对齐辅助线）-->
          <div class="align-line align-v" v-show="alignLines.vc" :style="{ left: alignLinePos.vc + 'px' }" />
          <div class="align-line align-h" v-show="alignLines.hc" :style="{ top: alignLinePos.hc + 'px' }" />
          <div
            ref="canvasGridElement"
            class="canvas-grid"
            data-snapshot-canvas
            :class="{
              'drag-over': canvasDragOver,
              'show-grid': globalStyle.showGrid,
              'show-grid-light': globalStyle.theme !== 'dark'
            }"
            :style="canvasGridStyle"
            v-loading="addingChart"
            element-loading-text="正在添加图表…"
            @dragover.prevent="onCanvasDragOver"
            @drop.prevent.stop="onCanvasDrop"
          >
            <div
              v-for="(chart, idx) in charts"
              :key="chart.id ?? `new-${idx}`"
              class="chart-card"
              :data-chart-id="chart.id"
              :class="{
                selected: activeChartId === chart.id,
                'chart-in-container': !!(chart._layout && chart._layout.containerId)
              }"
              :style="getChartCardStyle(chart, idx)"
              role="button" tabindex="0"
              @click="selectChart(chart)"
              @keydown.enter="selectChart(chart)"
              @dragover.prevent.stop="onCardDragOver"
              @drop.stop="onCardDrop($event, idx)"
            >
              <div class="chart-card-header" :style="chartHeaderStyle" title="按住拖动移动图表" @pointerdown="startCardMove($event, chart)">
                <span
                  >{{ chart.title || chart.name }}
                  <small class="chart-layout-label"
                    >{{ Math.round(getChartLayout(chart, idx).x) }}, {{ Math.round(getChartLayout(chart, idx).y) }} ·
                    {{ Math.round(getChartLayout(chart, idx).width) }}×{{
                      Math.round(getChartLayout(chart, idx).height)
                    }}</small
                  ></span
                >
                <div class="chart-header-actions">
                  <!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 克隆/导出期间按钮转圈-->
                  <el-button
                    link
                    size="small"
                    :loading="cloningId === String(chart.id)"
                    @click.stop="cloneChart(chart)"
                    title="克隆复制"
                    ><el-icon><CopyDocument /></el-icon
                  ></el-button>
                  <el-button
                    link
                    size="small"
                    :loading="exportingChartId === String(chart.id)"
                    @click.stop="handleExportChart(chart)"
                    title="导出Excel"
                    v-if="hasPermission('bi:chart:export')"
                    ><el-icon><Download /></el-icon
                  ></el-button>
                  <el-button link size="small" type="danger" @click.stop="removeChart(chart)" title="删除"
                    ><el-icon><Delete /></el-icon
                  ></el-button>
                  <el-tag size="small" type="info">{{ getTypeLabel(chart.type) }}</el-tag>
                </div>
              </div>
              <!--AI-GEN:2026-11-10 [NEW] by [GLM] ZR（联动过滤 chip：显示联动条件并支持一键恢复原口径）-->
              <div v-if="(chart._linkageFilters || []).length" class="linkage-chip-row">
                <el-tag
                  v-for="(lf, lfIdx) in chart._linkageFilters"
                  :key="lfIdx"
                  size="small"
                  type="warning"
                  closable
                  @close="clearLinkageFilter(chart, lfIdx)"
                  >联动: {{ lf.field }}={{ lf.value }}</el-tag
                >
              </div>
              <!--AI-GEN:2026-10-23 [NEW] by [Kimi] CHB（指标卡改由 MetricCard 组件 DOM 渲染，独立 body 避免与 ECharts 实例争夺同一容器）-->
              <div v-if="chart.type === 'label'" class="chart-card-body">
                <div v-if="!chart._data" class="chart-placeholder">
                  <el-icon :size="32" color="#909399"><DataLine /></el-icon>
                  <span>选择数据集和字段</span>
                </div>
                <MetricCard v-else :chart="chart" :theme="globalStyle.theme" />
              </div>
              <div v-else class="chart-card-body" :ref="el => setChartRef(chart.id, el)">
                <div v-if="!chart._data" class="chart-placeholder">
                  <el-icon :size="32" color="#909399"><DataLine /></el-icon>
                  <span>选择数据集和字段</span>
                </div>
                <!--AI-GEN:2026-10-21 [FIX] by [GLM] ZR 画布明细表渲染缺失：补 el-table（此前仅预览/查看页有表格标记，画布上明细表永远空白）-->
                <!-- @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题26）画布明细表改用 TableChart：支持列样式配置与行轮播 -->
                <div v-else-if="chart.type === 'table-normal'" class="table-container">
                  <TableChart
                    :fields="chart._data.fields"
                    :rows="chart._data.rows"
                    :columns-config="getChartTableColumns(chart)"
                    :carousel="getChartTableCarousel(chart)"
                    :palette="chartPalette(chart)"
                  />
                </div>
              </div>
              <!-- @AI-GEN:2026-11-18 [MOD] by [GLM] ZR 手柄常驻 DOM、hover 即显（CSS 控制），让可操作区间可见 -->
              <span
                class="resize-handle resize-e"
                title="拖动调整宽度"
                @pointerdown.stop.prevent="startCardResize($event, chart, 'x', idx)"
              />
              <span
                class="resize-handle resize-s"
                title="拖动调整高度"
                @pointerdown.stop.prevent="startCardResize($event, chart, 'y', idx)"
              />
              <span
                class="resize-handle resize-se"
                title="拖动调整宽高"
                @pointerdown.stop.prevent="startCardResize($event, chart, 'xy', idx)"
              />
            </div>
            <!--AI-GEN:2026-10-15 [NEW] by [GLM] ZR（画布静态组件：文字/图片/按钮，可选中/删除/拖动位置）-->
            <div
              v-for="(comp, cidx) in panelComponents"
              :key="comp.componentId || 'comp-' + cidx"
              class="chart-card component-canvas-card"
              :data-comp-index="cidx"
              :class="{ selected: activeComponentIdx === cidx }"
              :style="componentCardStyle(comp)"
              role="button" tabindex="0"
              @click="selectComponent(cidx)"
              @keydown.enter="selectComponent(cidx)"
            >
              <!--AI-GEN:2026-10-22 [MOD] by [GLM] ZR（toolbar 标题消费 titleConfig：显隐/字号/颜色/加粗/对齐）-->
              <div
                class="component-card-toolbar"
                :style="{
                  justifyContent:
                    (comp.props?.titleConfig?.align || 'left') === 'center'
                      ? 'center'
                      : comp.props?.titleConfig?.align === 'right'
                        ? 'flex-end'
                        : 'flex-start'
                }"
                title="拖动此处移动组件"
                @pointerdown.stop.prevent="startComponentMove($event, comp)"
              >
                <span
                  v-if="(comp.props?.titleConfig || {}).show !== false"
                  :style="{
                    fontSize: (comp.props?.titleConfig?.fontSize || 11) + 'px',
                    color: comp.props?.titleConfig?.color || 'inherit',
                    fontWeight: comp.props?.titleConfig?.bold ? 'bold' : 'normal',
                    opacity: 0.85
                  }"
                  >{{ comp.props?.titleConfig?.text || comp.name }}</span
                >
                <el-button link size="small" type="danger" @click.stop="removeComponent(cidx)"
                  ><el-icon><Delete /></el-icon
                ></el-button>
              </div>
              <div style="height: calc(100% - 20px); overflow: hidden">
                <!--AI-GEN:2026-10-22 [MOD] by [GLM] ZR（表单类组件：传目标图表 + 转发过滤/下钻事件）-->
                <ComponentBlock
                  :comp="comp"
                  :panel-id="panelId"
                  :tab-active-key="tabActiveMap[comp.componentId] || ''"
                  @tab-change="
                    key => {
                      tabActiveMap[comp.componentId] = key;
                    }
                  "
                  :target-chart="
                    comp.type === 'filter-drill'
                      ? charts.find(c => String(c.id) === String(comp.props?.targetChartId))
                      : undefined
                  "
                  @filter-value="
                    e => {
                      e.comp._filterValue = e.value;
                    }
                  "
                  @filter-change="e => applyCanvasFilterChange(comp, e)"
                  @drill-trigger="e => applyCanvasDrillTrigger(comp, e)"
                />
              </div>
              <!-- @AI-GEN:2026-11-18 [MOD] by [GLM] ZR 手柄常驻 DOM、hover 即显（CSS 控制） -->
              <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（旋转手柄）-->
              <span
                class="rotate-handle"
                title="旋转"
                @pointerdown.stop.prevent="startComponentRotate($event, comp, cidx)"
                ><el-icon><RefreshRight /></el-icon
              ></span>
              <span class="resize-handle resize-e" @pointerdown.stop.prevent="startComponentResize($event, comp, 'x')" />
              <span class="resize-handle resize-s" @pointerdown.stop.prevent="startComponentResize($event, comp, 'y')" />
              <span class="resize-handle resize-se" @pointerdown.stop.prevent="startComponentResize($event, comp, 'xy')" />
            </div>
            <div v-if="charts.length === 0 && panelComponents.length === 0" class="canvas-empty">
              <el-empty description="从左侧拖入图表或组件" :image-size="80" />
            </div>
          </div>
        </div>
      </div>

      <!--AI-GEN:2026-10-15 [NEW] by [GLM] ZR（静态组件属性面板：文字/图片/按钮）-->
      <div class="right-panel" v-if="activeComponent">
        <div class="panel-header">
          <span>{{ activeComponent.name }}</span>
          <span class="chart-type-badge">{{
            {
              text: '文字',
              image: '图片',
              button: '按钮',
              'terminal-overview': '终端组件',
              'mcu-overview': 'MCU组件',
              'meeting-overview': '会议组件',
              'room-overview': '会议室组件',
              'filter-select': '下拉查询',
              'filter-daterange': '日期范围',
              'filter-drill': '数据钻取'
            }[activeComponent.type]
          }}</span>
        </div>
        <div class="component-property-content">
          <section class="component-layout-section">
            <div class="component-layout-heading">位置与尺寸 <span>画布像素</span></div>
            <div class="component-layout-grid">
              <div class="layout-field"
                ><span>X</span
                ><el-input-number aria-label="X"
                  v-model="activeComponent.layout.x"
                  :min="0"
                  :step="10"
                  :precision="0"
                  size="small"
                  controls-position="right"
              /></div>
              <div class="layout-field"
                ><span>Y</span
                ><el-input-number aria-label="Y"
                  v-model="activeComponent.layout.y"
                  :min="0"
                  :step="10"
                  :precision="0"
                  size="small"
                  controls-position="right"
              /></div>
              <div class="layout-field"
                ><span>宽</span
                ><el-input-number aria-label="宽"
                  v-model="activeComponent.layout.width"
                  :min="40"
                  :step="10"
                  :precision="0"
                  size="small"
                  controls-position="right"
              /></div>
              <div class="layout-field"
                ><span>高</span
                ><el-input-number aria-label="高"
                  v-model="activeComponent.layout.height"
                  :min="24"
                  :step="10"
                  :precision="0"
                  size="small"
                  controls-position="right"
              /></div>
              <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（旋转角度）-->
              <div class="layout-field"
                ><span>旋转</span
                ><el-input-number aria-label="旋转"
                  v-model="activeComponent.layout.rotation"
                  :min="0"
                  :max="359"
                  :step="1"
                  :precision="0"
                  size="small"
                  controls-position="right"
              /></div>
            </div>
          </section>
          <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（组件 ID 展示）-->
          <div style="font-size: 12px; color: #909399; margin: -6px 0 8px">
            组件 ID：{{ activeComponent.componentId }}
          </div>

          <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（标题样式：显隐/字号/颜色/加粗/对齐）-->
          <section class="component-layout-section">
            <div class="component-layout-heading">标题样式</div>
            <div style="display: flex; flex-wrap: wrap; gap: 8px; align-items: center; font-size: 12px; color: #909399">
              <el-checkbox
                :model-value="(activeComponent.props.titleConfig || {}).show !== false"
                @change="
                  v => {
                    activeComponent.props.titleConfig = { ...(activeComponent.props.titleConfig || {}), show: v };
                  }
                "
                >显示</el-checkbox
              >
              <el-input-number
                :model-value="(activeComponent.props.titleConfig || {}).fontSize || 14"
                :min="10"
                :max="48"
                size="small"
                controls-position="right"
                style="width: 90px"
                @change="
                  v => {
                    activeComponent.props.titleConfig = { ...(activeComponent.props.titleConfig || {}), fontSize: v };
                  }
                "
              />
              <el-color-picker
                :model-value="(activeComponent.props.titleConfig || {}).color"
                size="small"
                @change="
                  v => {
                    activeComponent.props.titleConfig = { ...(activeComponent.props.titleConfig || {}), color: v };
                  }
                "
              />
              <el-checkbox
                :model-value="!!(activeComponent.props.titleConfig || {}).bold"
                @change="
                  v => {
                    activeComponent.props.titleConfig = { ...(activeComponent.props.titleConfig || {}), bold: v };
                  }
                "
                >加粗</el-checkbox
              >
              <el-radio-group
                :model-value="(activeComponent.props.titleConfig || {}).align || 'left'"
                size="small"
                @change="
                  v => {
                    activeComponent.props.titleConfig = { ...(activeComponent.props.titleConfig || {}), align: v };
                  }
                "
              >
                <el-radio-button value="left">左</el-radio-button>
                <el-radio-button value="center">中</el-radio-button>
                <el-radio-button value="right">右</el-radio-button>
              </el-radio-group>
            </div>
          </section>

          <!-- @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器设置：页签管理 + 页签栏样式 -->
          <section class="component-layout-section" v-if="activeComponent.type === 'tab'">
            <div class="component-layout-heading">页签设置</div>
            <div style="display: flex; flex-direction: column; gap: 6px">
              <div
                v-for="(tab, ti) in activeComponent.props.tabs || []"
                :key="tab.key"
                style="display: flex; gap: 4px; align-items: center"
              >
                <el-input
                  :model-value="tab.label"
                  size="small"
                  placeholder="页签名称"
                  style="flex: 1"
                  @update:model-value="
                    v => {
                      tab.label = v;
                    }
                  "
                />
                <el-button link size="small" :disabled="ti === 0" @click="moveTab(activeComponent, ti, -1)"
                  ><el-icon><Top /></el-icon
                ></el-button>
                <el-button
                  link
                  size="small"
                  :disabled="ti === (activeComponent.props.tabs || []).length - 1"
                  @click="moveTab(activeComponent, ti, 1)"
                  ><el-icon><Bottom /></el-icon
                ></el-button>
                <el-button
                  link
                  type="danger"
                  size="small"
                  :disabled="(activeComponent.props.tabs || []).length <= 1"
                  @click="removeTab(activeComponent, ti)"
                  ><el-icon><Delete /></el-icon
                ></el-button>
              </div>
              <el-button size="small" plain @click="addTab(activeComponent)"
                ><el-icon><Plus /></el-icon>添加页签</el-button>
              <div
                style="display: flex; gap: 8px; align-items: center; font-size: 12px; color: #909399; margin-top: 4px"
              >
                <span>默认页签</span>
                <el-select
                  :model-value="activeComponent.props.defaultTab"
                  size="small"
                  style="flex: 1"
                  @change="
                    v => {
                      activeComponent.props.defaultTab = v;
                    }
                  "
                >
                  <el-option
                    v-for="tab in activeComponent.props.tabs || []"
                    :key="tab.key"
                    :label="tab.label || tab.key"
                    :value="tab.key"
                  />
                </el-select>
              </div>
              <div
                style="
                  display: flex;
                  flex-wrap: wrap;
                  gap: 8px;
                  align-items: center;
                  font-size: 12px;
                  color: #909399;
                  margin-top: 4px;
                "
              >
                <span>容器背景</span>
                <el-color-picker
                  :model-value="(activeComponent.props.style || {}).bgColor"
                  size="small"
                  show-alpha
                  @change="
                    v => {
                      activeComponent.props.style = { ...(activeComponent.props.style || {}), bgColor: v };
                    }
                  "
                />
                <span>边框色</span>
                <el-color-picker
                  :model-value="(activeComponent.props.style || {}).borderColor"
                  size="small"
                  show-alpha
                  @change="
                    v => {
                      activeComponent.props.style = { ...(activeComponent.props.style || {}), borderColor: v };
                    }
                  "
                />
                <span>圆角</span>
                <el-input-number
                  :model-value="(activeComponent.props.style || {}).borderRadius ?? 6"
                  :min="0"
                  :max="40"
                  size="small"
                  controls-position="right"
                  style="width: 80px"
                  @change="
                    v => {
                      activeComponent.props.style = { ...(activeComponent.props.style || {}), borderRadius: v };
                    }
                  "
                />
              </div>
              <div
                style="display: flex; flex-wrap: wrap; gap: 8px; align-items: center; font-size: 12px; color: #909399"
              >
                <span>页签文字</span>
                <el-color-picker
                  :model-value="(activeComponent.props.style || {}).tabColor"
                  size="small"
                  @change="
                    v => {
                      activeComponent.props.style = { ...(activeComponent.props.style || {}), tabColor: v };
                    }
                  "
                />
                <span>激活色</span>
                <el-color-picker
                  :model-value="(activeComponent.props.style || {}).tabActiveColor"
                  size="small"
                  @change="
                    v => {
                      activeComponent.props.style = { ...(activeComponent.props.style || {}), tabActiveColor: v };
                    }
                  "
                />
                <span>字号</span>
                <el-input-number
                  :model-value="(activeComponent.props.style || {}).tabFontSize ?? 13"
                  :min="10"
                  :max="24"
                  size="small"
                  controls-position="right"
                  style="width: 80px"
                  @change="
                    v => {
                      activeComponent.props.style = { ...(activeComponent.props.style || {}), tabFontSize: v };
                    }
                  "
                />
              </div>
            </div>
          </section>

          <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（背景与边框：颜色/图片+透明度；线型/粗细/颜色/圆角）-->
          <section class="component-layout-section">
            <div class="component-layout-heading">背景与边框</div>
            <div style="display: flex; flex-wrap: wrap; gap: 8px; align-items: center; font-size: 12px; color: #909399">
              <span>背景色</span>
              <el-color-picker
                :model-value="(activeComponent.props.boxStyle || {}).bgColor"
                size="small"
                @active-change="
                  v => {
                    activeComponent.props.boxStyle = { ...(activeComponent.props.boxStyle || {}), bgColor: v };
                  }
                "
                @change="
                  v => {
                    activeComponent.props.boxStyle = { ...(activeComponent.props.boxStyle || {}), bgColor: v };
                  }
                "
              />
              <span>透明度</span>
              <el-slider
                :model-value="activeComponent.props.boxStyle?.bgOpacity ?? 100"
                :min="0"
                :max="100"
                style="width: 100px"
                @input="
                  v => {
                    activeComponent.props.boxStyle = { ...(activeComponent.props.boxStyle || {}), bgOpacity: v };
                  }
                "
                @change="
                  v => {
                    activeComponent.props.boxStyle = { ...(activeComponent.props.boxStyle || {}), bgOpacity: v };
                  }
                "
              />
              <span>圆角</span>
              <el-input-number
                :model-value="activeComponent.props.boxStyle?.radius || 0"
                :min="0"
                :max="100"
                size="small"
                controls-position="right"
                style="width: 90px"
                @change="
                  v => {
                    activeComponent.props.boxStyle = { ...(activeComponent.props.boxStyle || {}), radius: v };
                  }
                "
              />
            </div>
            <div
              style="
                display: flex;
                flex-wrap: wrap;
                gap: 8px;
                align-items: center;
                margin-top: 6px;
                font-size: 12px;
                color: #909399;
              "
            >
              <span>线型</span>
              <el-select
                :model-value="activeComponent.props.boxStyle?.borderStyle || 'solid'"
                size="small"
                style="width: 80px"
                @change="
                  v => {
                    activeComponent.props.boxStyle = { ...(activeComponent.props.boxStyle || {}), borderStyle: v };
                  }
                "
              >
                <el-option label="实线" value="solid" />
                <el-option label="虚线" value="dashed" />
                <el-option label="点线" value="dotted" />
              </el-select>
              <span>粗细</span>
              <el-input-number
                :model-value="activeComponent.props.boxStyle?.borderWidth || 0"
                :min="0"
                :max="10"
                size="small"
                controls-position="right"
                style="width: 80px"
                @change="
                  v => {
                    activeComponent.props.boxStyle = { ...(activeComponent.props.boxStyle || {}), borderWidth: v };
                  }
                "
              />
              <span>颜色</span>
              <el-color-picker
                :model-value="(activeComponent.props.boxStyle || {}).borderColor"
                size="small"
                @active-change="
                  v => {
                    activeComponent.props.boxStyle = { ...(activeComponent.props.boxStyle || {}), borderColor: v };
                  }
                "
                @change="
                  v => {
                    activeComponent.props.boxStyle = { ...(activeComponent.props.boxStyle || {}), borderColor: v };
                  }
                "
              />
            </div>
          </section>
          <el-form @submit.prevent label-width="86px" size="small" class="component-property-form">
            <el-form-item label="组件名称"><el-input v-model="activeComponent.name" /></el-form-item>

            <template v-if="activeComponent.type === 'text'">
              <el-form-item label="文字内容"
                ><el-input v-model="activeComponent.props.content" type="textarea" :rows="3"
              /></el-form-item>
              <el-form-item label="字号"
                ><el-input-number
                  v-model="activeComponent.props.fontSize"
                  :min="10"
                  :max="120"
                  controls-position="right"
              /></el-form-item>
              <el-form-item label="颜色"><el-color-picker v-model="activeComponent.props.color" /></el-form-item>
              <el-form-item label="样式">
                <el-checkbox v-model="activeComponent.props.bold">加粗</el-checkbox>
                <el-checkbox v-model="activeComponent.props.italic">斜体</el-checkbox>
                <el-checkbox v-model="activeComponent.props.underline">下划线</el-checkbox>
              </el-form-item>
              <el-form-item label="行高"
                ><el-input-number
                  v-model="activeComponent.props.lineHeight"
                  :min="1"
                  :max="3"
                  :step="0.1"
                  controls-position="right"
              /></el-form-item>
              <el-form-item label="对齐">
                <el-radio-group v-model="activeComponent.props.align" size="small">
                  <el-radio-button value="left">左</el-radio-button>
                  <el-radio-button value="center">中</el-radio-button>
                  <el-radio-button value="right">右</el-radio-button>
                </el-radio-group>
              </el-form-item>
              <el-form-item label="排版方向">
                <el-radio-group v-model="activeComponent.props.vertical" size="small">
                  <el-radio-button :value="false">横排</el-radio-button>
                  <el-radio-button :value="true">竖排</el-radio-button>
                </el-radio-group>
              </el-form-item>
              <div class="component-form-section-title">超链接</div>
              <el-form-item label="启用链接"><el-switch v-model="activeComponent.props.linkEnabled" /></el-form-item>
              <template v-if="activeComponent.props.linkEnabled">
                <el-form-item label="链接地址"
                  ><el-input v-model="activeComponent.props.linkUrl" placeholder="https://..."
                /></el-form-item>
                <el-form-item label="打开方式">
                  <el-radio-group v-model="activeComponent.props.linkTarget" size="small">
                    <el-radio-button value="_blank">新窗口</el-radio-button>
                    <el-radio-button value="_self">当前页</el-radio-button>
                  </el-radio-group>
                </el-form-item>
              </template>
            </template>

            <template v-if="activeComponent.type === 'image'">
              <el-form-item label="图片地址"
                ><el-input v-model="activeComponent.props.src" placeholder="https://... 或本地上传"
              /></el-form-item>
              <el-form-item label="本地上传">
                <input id="comp-image-upload" type="file" accept="image/*" aria-label="上传图片文件" style="max-width: 180px" @change="handleComponentImageUpload" />
              </el-form-item>
              <el-form-item label="填充模式">
                <el-radio-group v-model="activeComponent.props.fit" size="small">
                  <el-radio-button value="cover">裁剪填充</el-radio-button>
                  <el-radio-button value="contain">完整显示</el-radio-button>
                  <el-radio-button value="fill">拉伸</el-radio-button>
                </el-radio-group>
              </el-form-item>
              <el-form-item label="对齐">
                <el-radio-group v-model="activeComponent.props.align" size="small">
                  <el-radio-button value="left">左</el-radio-button>
                  <el-radio-button value="center">中</el-radio-button>
                  <el-radio-button value="right">右</el-radio-button>
                </el-radio-group>
              </el-form-item>
              <el-form-item label="圆角(px)"
                ><el-input-number v-model="activeComponent.props.radius" :min="0" :max="80" controls-position="right"
              /></el-form-item>
              <el-form-item label="透明度(%)"
                ><el-input-number v-model="activeComponent.props.opacity" :min="0" :max="100" controls-position="right"
              /></el-form-item>
            </template>

            <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（视频组件配置：地址/上传/播放选项）-->
            <template v-if="activeComponent.type === 'video'">
              <el-form-item label="视频地址"
                ><el-input
                  v-model="activeComponent.props.url"
                  placeholder="https://... 或本地上传（mp4/webm/ogg）"
                  clearable
              /></el-form-item>
              <el-form-item label="视频上传">
                <input
                  id="comp-video-upload"
                  type="file"
                  accept="video/mp4,video/webm,video/ogg,.mp4,.webm,.ogg"
                  aria-label="上传视频文件"
                  style="max-width: 180px"
                  @change="handleComponentVideoUpload"
                />
                <div style="font-size: 12px; color: #909399; margin-top: 4px">
                  支持 mp4/webm/ogg，最大 100MB；上传后存入组件
                </div>
              </el-form-item>
              <el-form-item label="封面图">
                <el-input v-model="activeComponent.props.poster" placeholder="https://... 或留空" clearable />
              </el-form-item>
              <el-form-item label="播放选项">
                <el-checkbox v-model="activeComponent.props.autoplay">自动播放</el-checkbox>
                <el-checkbox v-model="activeComponent.props.muted">静音</el-checkbox>
                <el-checkbox v-model="activeComponent.props.loop">循环</el-checkbox>
                <el-checkbox v-model="activeComponent.props.controls">控制条</el-checkbox>
              </el-form-item>
            </template>

            <template v-if="activeComponent.type === 'terminal-overview'">
              <el-form-item label="数据集">
                <el-button
                  style="width: 100%; justify-content: space-between"
                  @click="openDatasetPicker({ type: 'component', component: activeComponent })"
                >
                  <span>{{ getDatasetName(activeComponent.props.datasetId) || '选择数据集' }}</span><el-icon
                    ><ArrowDown
                  /></el-icon>
                </el-button>
              </el-form-item>
              <el-form-item label="标题"><el-input v-model="activeComponent.props.title" /></el-form-item>
              <div class="component-form-hint">
                组件按所选数据集读取清单，字段按名称自动识别；数据集字段不匹配时显示占位，不报错。
              </div>
            </template>

            <template v-if="activeComponent.type === 'mcu-overview'">
              <el-form-item label="数据集">
                <el-button
                  style="width: 100%; justify-content: space-between"
                  @click="openDatasetPicker({ type: 'component', component: activeComponent })"
                >
                  <span>{{ getDatasetName(activeComponent.props.datasetId) || '选择数据集' }}</span><el-icon
                    ><ArrowDown
                  /></el-icon>
                </el-button>
              </el-form-item>
              <el-form-item label="标题"><el-input v-model="activeComponent.props.title" /></el-form-item>
              <div class="component-form-hint">
                组件按所选数据集读取清单，字段按名称自动识别；数据集字段不匹配时显示占位，不报错。
              </div>
            </template>

            <template v-if="activeComponent.type === 'meeting-overview'">
              <el-form-item label="数据集">
                <el-button
                  style="width: 100%; justify-content: space-between"
                  @click="openDatasetPicker({ type: 'component', component: activeComponent })"
                >
                  <span>{{ getDatasetName(activeComponent.props.datasetId) || '选择数据集' }}</span><el-icon
                    ><ArrowDown
                  /></el-icon>
                </el-button>
              </el-form-item>
              <el-form-item label="标题"><el-input v-model="activeComponent.props.title" /></el-form-item>
              <el-form-item label="数据条数">
                <el-input-number
                  v-model="activeComponent.props.limit"
                  :min="1"
                  :max="999999"
                  :step="1000"
                  :precision="0"
                  controls-position="right"
                  style="width: 100%"
                />
              </el-form-item>
              <div class="component-form-hint">
                组件按所选数据集读取会议清单，字段按名称自动识别；数据集字段不匹配时显示占位，不报错。
              </div>
            </template>

            <template v-if="activeComponent.type === 'room-overview'">
              <el-form-item label="数据集">
                <el-button
                  style="width: 100%; justify-content: space-between"
                  @click="openDatasetPicker({ type: 'component', component: activeComponent })"
                >
                  <span>{{ getDatasetName(activeComponent.props.datasetId) || '选择数据集' }}</span><el-icon
                    ><ArrowDown
                  /></el-icon>
                </el-button>
              </el-form-item>
              <el-form-item label="标题"><el-input v-model="activeComponent.props.title" /></el-form-item>
              <div class="component-form-hint">
                组件按所选数据集读取会议室清单，字段按名称自动识别；数据集字段不匹配时显示占位，不报错。
              </div>
            </template>

            <!--AI-GEN:2026-11-10 [NEW] by [GLM] ZR（过滤组件属性面板：标签/绑定数据集/绑定字段/选项模式/多选/目标图表，过滤事件经 applyCanvasFilterChange 应用到同数据集图表）-->
            <template v-if="activeComponent.type === 'filter-select'">
              <el-form-item label="标签"><el-input v-model="activeComponent.props.label" /></el-form-item>
              <el-form-item label="绑定数据集">
                <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（挂载填数据集下拉局部 loading）-->
                <el-select
                  v-model="activeComponent.props.datasetId"
                  filterable
                  placeholder="选择数据集"
                  style="width: 100%"
                  @change="
                    v => {
                      activeComponent.props.fieldName = '';
                      loadCompFieldOptions(v);
                    }
                  "
                >
                  <el-option v-for="ds in datasets" :key="ds.id" :label="ds.name" :value="String(ds.id)" />
                </el-select>
              </el-form-item>
              <el-form-item label="绑定字段">
                <el-select
                  v-model="activeComponent.props.fieldName"
                  filterable
                  clearable
                  placeholder="选择字段"
                  style="width: 100%"
                >
                  <el-option
                    v-for="f in compFieldOptions[activeComponent.props.datasetId] || []"
                    :key="f.id"
                    :label="f.name"
                    :value="f.originName || f.name"
                  />
                </el-select>
              </el-form-item>
              <el-form-item label="选项模式">
                <el-radio-group v-model="activeComponent.props.optionsMode" size="small">
                  <el-radio-button value="manual">手动枚举</el-radio-button>
                  <el-radio-button value="distinct">字段去重</el-radio-button>
                </el-radio-group>
              </el-form-item>
              <template v-if="(activeComponent.props.optionsMode || 'manual') === 'manual'">
                <el-form-item
                  v-for="(opt, oi) in activeComponent.props.options || []"
                  :key="oi"
                  :label="'选项' + (oi + 1)"
                >
                  <div style="display: flex; gap: 4px; width: 100%">
                    <el-input v-model="opt.label" placeholder="标签" size="small" />
                    <el-input v-model="opt.value" placeholder="值" size="small" />
                    <el-button link type="danger" size="small" @click="activeComponent.props.options.splice(oi, 1)"
                      >删</el-button>
                  </div>
                </el-form-item>
                <el-form-item label=" ">
                  <el-button
                    size="small"
                    plain
                    style="width: 100%"
                    @click="
                      activeComponent.props.options.push({
                        label: '选项' + ((activeComponent.props.options || []).length + 1),
                        value: '选项' + ((activeComponent.props.options || []).length + 1)
                      })
                    "
                    >添加选项</el-button>
                </el-form-item>
              </template>
              <div v-else class="component-form-hint">选项取绑定字段去重值（渲染时自动加载，最多 1000 行）。</div>
              <el-form-item label="多选"><el-switch v-model="activeComponent.props.multiple" /></el-form-item>
              <div class="component-form-hint">选值后对绑定同数据集的图表与组件生效；清空=取消该组件过滤。</div>
            </template>

            <template v-if="activeComponent.type === 'filter-daterange'">
              <el-form-item label="标签"><el-input v-model="activeComponent.props.label" /></el-form-item>
              <el-form-item label="绑定数据集">
                <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（挂载填数据集下拉局部 loading）-->
                <el-select
                  v-model="activeComponent.props.datasetId"
                  filterable
                  placeholder="选择数据集"
                  style="width: 100%"
                  @change="
                    v => {
                      activeComponent.props.fieldName = '';
                      loadCompFieldOptions(v);
                    }
                  "
                >
                  <el-option v-for="ds in datasets" :key="ds.id" :label="ds.name" :value="String(ds.id)" />
                </el-select>
              </el-form-item>
              <el-form-item label="绑定字段">
                <el-select
                  v-model="activeComponent.props.fieldName"
                  filterable
                  clearable
                  placeholder="请绑定日期或时间字段"
                  style="width: 100%"
                >
                  <el-option
                    v-for="f in compFieldOptions[activeComponent.props.datasetId] || []"
                    :key="f.id"
                    :label="f.name"
                    :value="f.originName || f.name"
                  />
                </el-select>
              </el-form-item>
              <div class="component-form-hint">选区间后对绑定同数据集的图表与组件生效（建议绑定日期/时间字段）。</div>
            </template>

            <template v-if="activeComponent.type === 'filter-drill'">
              <el-form-item label="标签"><el-input v-model="activeComponent.props.label" /></el-form-item>
              <el-form-item label="目标图表">
                <el-select
                  v-model="activeComponent.props.targetChartId"
                  filterable
                  placeholder="选择目标图表"
                  style="width: 100%"
                >
                  <el-option v-for="c in charts" :key="c.id" :label="c.title || c.name" :value="String(c.id)" />
                </el-select>
              </el-form-item>
              <div class="component-form-hint">按目标图表的下钻层级配置填层级值，点击「应用下钻」触发。</div>
            </template>

            <template v-if="activeComponent.type === 'button'">
              <el-form-item label="按钮文本"><el-input v-model="activeComponent.props.text" /></el-form-item>
              <el-form-item label="背景色"><el-color-picker v-model="activeComponent.props.bgColor" /></el-form-item>
              <el-form-item label="文字颜色"><el-color-picker v-model="activeComponent.props.color" /></el-form-item>
              <el-form-item label="字号"
                ><el-input-number
                  v-model="activeComponent.props.fontSize"
                  :min="10"
                  :max="40"
                  controls-position="right"
              /></el-form-item>
              <el-form-item label="圆角(px)"
                ><el-input-number v-model="activeComponent.props.radius" :min="0" :max="40" controls-position="right"
              /></el-form-item>
              <div class="component-form-section-title">点击事件</div>
              <el-form-item label="行为">
                <el-radio-group v-model="activeComponent.props.event" size="small">
                  <el-radio-button value="link">打开链接</el-radio-button>
                </el-radio-group>
              </el-form-item>
              <el-form-item label="链接地址"
                ><el-input v-model="activeComponent.props.linkUrl" placeholder="https://..."
              /></el-form-item>
              <el-form-item label="打开方式">
                <el-radio-group v-model="activeComponent.props.linkTarget" size="small">
                  <el-radio-button value="_blank">新窗口</el-radio-button>
                  <el-radio-button value="_self">当前页</el-radio-button>
                </el-radio-group>
              </el-form-item>
            </template>

            <el-button
              type="danger"
              plain
              size="small"
              class="component-delete-button"
              @click="removeComponent(activeComponentIdx)"
              >删除组件</el-button>
          </el-form>
        </div>
      </div>

      <!-- 右侧: 属性面板 (Tab 切换: 数据 / 样式 / 过滤) -->
      <div class="right-panel" v-else-if="activeChart">
        <section class="component-layout-section chart-layout-section">
          <div class="component-layout-heading">
            <span>位置与尺寸</span>
            <span class="chart-type-badge">{{ getTypeLabel(activeChart.type) }}</span>
          </div>
          <div class="component-layout-subtitle">{{ activeChart.title || activeChart.name }} · 画布像素</div>
          <div class="component-layout-grid">
            <div class="layout-field"
              ><span>X</span
              ><el-input-number aria-label="X"
                v-model="activeChart._layout.x"
                :min="0"
                :max="Math.max(0, globalStyle.width - activeChart._layout.width)"
                :step="10"
                :precision="0"
                size="small"
                controls-position="right"
                @change="normalizeChartLayoutForCanvas(activeChart)"
            /></div>
            <div class="layout-field"
              ><span>Y</span
              ><el-input-number aria-label="Y"
                v-model="activeChart._layout.y"
                :min="0"
                :max="100000"
                :step="10"
                :precision="0"
                size="small"
                controls-position="right"
                @change="normalizeChartLayoutForCanvas(activeChart)"
            /></div>
            <div class="layout-field"
              ><span>宽</span
              ><el-input-number aria-label="宽"
                v-model="activeChart._layout.width"
                :min="Math.min(240, globalStyle.width)"
                :max="Math.max(Math.min(240, globalStyle.width), globalStyle.width - activeChart._layout.x)"
                :step="20"
                :precision="0"
                size="small"
                controls-position="right"
                @change="normalizeChartLayoutForCanvas(activeChart)"
            /></div>
            <div class="layout-field"
              ><span>高</span
              ><el-input-number aria-label="高"
                v-model="activeChart._layout.height"
                :min="Math.min(180, globalStyle.height)"
                :max="100000"
                :step="20"
                :precision="0"
                size="small"
                controls-position="right"
                @change="normalizeChartLayoutForCanvas(activeChart)"
            /></div>
          </div>
        </section>
        <el-tabs v-model="rightTab" class="prop-tabs">
          <!-- 数据配置 Tab -->
          <el-tab-pane label="数据" name="data">
            <!-- @AI-GEN:2026-11-12 [NEW] by [GLM] ZR 容器归属信息条（移出后恢复正常自由布局） -->
            <div v-if="activeChart._layout && activeChart._layout.containerId" class="container-member-bar">
              <el-tag size="small" type="warning">容器内·页签「{{ tabLabelOf(activeChart) }}」</el-tag>
              <el-button link size="small" type="primary" @click="detachChartFromTab(activeChart)">移出容器</el-button>
            </div>
            <div class="panel-header">
              数据配置
              <span class="chart-type-badge">{{ getTypeLabel(activeChart.type) }}</span>
            </div>
            <el-form @submit.prevent label-position="top" size="small" class="prop-form">
              <el-form-item label="数据集">
                <el-button style="width: 100%; justify-content: space-between" @click="openDatasetPicker()">
                  <span>{{ currentChartDataset?.name || '选择数据集' }}</span><el-icon><ArrowDown /></el-icon>
                </el-button>
              </el-form-item>
              <el-form-item :label="isTableChart ? '列字段' : 'X 轴 (维度)'">
                <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（图表字段加载局部 loading，轴字段下拉共用 fieldsLoading）-->
                <el-select
                  v-model="xAxisFields"
                  multiple
                  placeholder="拖入维度字段"
                  style="width: 100%"
                  :loading="fieldsLoading"
                  @change="onAxisChange"
                >
                  <el-option
                    v-for="f in availableFields"
                    :key="f.id"
                    :label="f.name"
                    :value="
                      JSON.stringify({
                        originName: f.originName,
                        name: f.name,
                        deType: f.deType,
                        groupType: f.groupType
                      })
                    "
                  >
                    <span>{{ f.name }}</span>
                    <el-tag size="small" :type="f.groupType === 'd' ? '' : 'warning'" style="margin-left: 8px">
                      {{ f.groupType === 'd' ? '维度' : '度量' }}
                    </el-tag>
                  </el-option>
                </el-select>
              </el-form-item>
              <el-form-item :label="isTableChart ? '—' : 'Y 轴 (度量)'">
                <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（同上，fieldsLoading 共用）-->
                <el-select
                  v-model="yAxisFields"
                  multiple
                  placeholder="拖入度量字段"
                  style="width: 100%"
                  :loading="fieldsLoading"
                  @change="onAxisChange"
                  :disabled="isTableChart"
                >
                  <el-option
                    v-for="f in availableFields"
                    :key="f.id"
                    :label="f.name"
                    :value="
                      JSON.stringify({
                        originName: f.originName,
                        name: f.name,
                        deType: f.deType,
                        groupType: f.groupType
                      })
                    "
                  >
                    <span>{{ f.name }}</span>
                    <el-tag size="small" :type="f.groupType === 'd' ? '' : 'warning'" style="margin-left: 8px">
                      {{ f.groupType === 'd' ? '维度' : '度量' }}
                    </el-tag>
                  </el-option>
                </el-select>
              </el-form-item>

              <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（聚合方式：指标卡等单值图表的数值口径，写入 yAxis 元素 agg）-->
              <el-form-item label="聚合方式" v-if="!isTableChart">
                <el-select v-model="yAxisAgg" style="width: 100%" @change="onYAggChange">
                  <el-option label="计数 (count)" value="count" />
                  <el-option label="求和 (sum)" value="sum" />
                  <el-option label="平均 (avg)" value="avg" />
                  <el-option label="最大 (max)" value="max" />
                  <el-option label="最小 (min)" value="min" />
                </el-select>
              </el-form-item>
              <el-form-item label="最大行数">
                <el-input-number
                  v-model="activeChart.resultCount"
                  :min="1"
                  :max="10000"
                  :step="1"
                  style="width: 100%"
                  @change="onAxisChange"
                />
              </el-form-item>

              <!-- @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题44 前端）SQL 参数：所选数据集为 SQL 类型且含 editor 作用域
                   参数时逐个填值（默认值取数据集参数定义 fixedValue），写入图表 customAttr.sqlParams，查询时透传 -->
              <template v-if="activeDatasetSqlParams.length">
                <div class="component-form-section-title">SQL 参数</div>
                <el-form-item v-for="p in activeDatasetSqlParams" :key="p.name" :label="p.name">
                  <el-input
                    :model-value="sqlParamValue(p.name, p.fixedValue)"
                    :placeholder="'类型：' + (p.type === 'numerical' ? '数值' : p.type === 'time' ? '时间' : '文本')"
                    clearable
                    @change="v => setSqlParam(p.name, v)"
                  />
                </el-form-item>
              </template>

              <el-form-item>
                <el-button
                  type="primary"
                  @click="fetchChartData"
                  :loading="loadingData"
                  style="width: 100%"
                  v-if="hasPermission('bi:chart:data')"
                >
                  <el-icon><Refresh /></el-icon>查询数据
                </el-button>
              </el-form-item>
            </el-form>
          </el-tab-pane>

          <!-- 样式配置 Tab -->
          <el-tab-pane label="样式" name="style">
            <div class="panel-header">图表样式</div>
            <el-form @submit.prevent label-position="top" size="small" class="prop-form">
              <el-form-item label="图表标题">
                <el-input v-model="activeChart.title" placeholder="输入标题" maxlength="128" @change="onStyleChange" />
              </el-form-item>
              <el-form-item label="图表名称">
                <el-input v-model="activeChart.name" placeholder="输入名称" maxlength="128" />
              </el-form-item>

              <!-- @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题26）列表组件列配置：基于查询结果字段生成可编辑行
                   （列名/显示名/宽度/对齐/文字颜色），写入 customAttr.tableColumns；高级 Tab 对表格隐藏的
                   v-if="!isTableChart" 逻辑不动，本分组放在表格可见的样式 Tab 内 -->
              <template v-if="isTableChart">
                <div class="component-form-section-title">列配置</div>
                <div v-if="!tableColumnsDraft.length" class="component-form-hint">查询数据后可按字段配置列样式</div>
                <div v-for="col in tableColumnsDraft" :key="col.name" class="table-col-config-row">
                  <span class="table-col-name" :title="col.name">{{ col.name }}</span>
                  <el-input
                    v-model="col.label"
                    size="small"
                    placeholder="显示名"
                    style="width: 88px"
                    @change="saveTableColumnsDraft"
                  />
                  <el-input-number
                    v-model="col.width"
                    :min="60"
                    :max="2000"
                    :step="20"
                    :precision="0"
                    size="small"
                    controls-position="right"
                    style="width: 84px"
                    placeholder="宽"
                    @change="saveTableColumnsDraft"
                  />
                  <el-select v-model="col.align" size="small" style="width: 64px" @change="saveTableColumnsDraft">
                    <el-option label="左" value="left" />
                    <el-option label="中" value="center" />
                    <el-option label="右" value="right" />
                  </el-select>
                  <el-color-picker v-model="col.color" size="small" @change="saveTableColumnsDraft" />
                </div>

                <div class="component-form-section-title">轮播</div>
                <el-form-item>
                  <template #label>
                    <span class="label-with-help">
                      行轮播
                      <el-tooltip
                        placement="top"
                        effect="dark"
                        content="开启后按页轮播列表数据：查询时一次性取回最多「最大行数」条（默认 1000），每页显示「每页行数」行（默认 10 行），每隔「间隔」在前端翻页并循环，翻页不会重新查询数据库；鼠标悬停时暂停，数据不足一页时不翻页。适合屏幕高度有限、需要自动轮播展示全部数据的列表。"
                      >
                        <span class="form-help-icon">?</span>
                      </el-tooltip>
                    </span>
                  </template>
                  <el-switch
                    :model-value="tableCarouselDraft.enabled"
                    @change="v => setTableCarousel({ enabled: v })"
                  />
                  <span class="map-style-hint">按页轮播：每页显示固定行数，到间隔自动翻下一页</span>
                </el-form-item>
                <el-form-item label="每页行数" v-if="tableCarouselDraft.enabled">
                  <el-input-number
                    :model-value="tableCarouselDraft.pageSize"
                    :min="1"
                    :max="200"
                    :step="1"
                    :precision="0"
                    size="small"
                    controls-position="right"
                    style="width: 100%"
                    @change="v => setTableCarousel({ pageSize: v })"
                  />
                </el-form-item>
                <el-form-item label="间隔(毫秒)" v-if="tableCarouselDraft.enabled">
                  <el-input-number
                    :model-value="tableCarouselDraft.intervalMs"
                    :min="500"
                    :max="60000"
                    :step="500"
                    :precision="0"
                    size="small"
                    controls-position="right"
                    style="width: 100%"
                    @change="v => setTableCarousel({ intervalMs: v })"
                  />
                </el-form-item>
                <el-form-item label="悬停暂停" v-if="tableCarouselDraft.enabled">
                  <el-switch
                    :model-value="tableCarouselDraft.pauseOnHover"
                    @change="v => setTableCarousel({ pauseOnHover: v })"
                  />
                </el-form-item>
              </template>

              <!-- 颜色主题（指标卡已改用数值颜色调色板，不再展示配色方案） //@AI-GEN:2026-10-22 [MOD] by [GLM] ZR -->
              <el-form-item label="配色方案" v-if="!isLabelChart">
                <div class="color-theme-picker">
                  <div
                    v-for="(theme, idx) in colorThemes"
                    :key="theme.name"
                    class="color-theme-item"
                    :class="{ active: getCustomAttr('colorTheme') === idx }"
                    role="button" tabindex="0"
                    @click="
                      setCustomAttr('colorTheme', idx);
                      onStyleChange();
                    "
                    @keydown.enter="
                      setCustomAttr('colorTheme', idx);
                      onStyleChange();
                    "
                  >
                    <div class="theme-preview">
                      <span v-for="(c, ci) in theme.colors.slice(0, 5)" :key="ci" :style="{ background: c }"></span>
                    </div>
                    <span class="theme-name">{{ theme.name }}</span>
                  </div>
                </div>
              </el-form-item>

              <!-- @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题32）地图样式分组：区域/边框/标签可视化配置，
                   读写 customAttr.mapStyle，变更经 onStyleChange 重绘；colorTheme（上方配色方案）映射为地图色带 -->
              <template v-if="activeChart.type === 'map'">
                <div class="component-form-section-title">地图样式</div>
                <el-form-item label="区域颜色">
                  <el-color-picker
                    :model-value="(getCustomAttr('mapStyle') || {}).areaColor"
                    @change="
                      v => {
                        setCustomAttr('mapStyle', { ...(getCustomAttr('mapStyle') || {}), areaColor: v || undefined });
                        onStyleChange();
                      }
                    "
                  />
                  <span class="map-style-hint">清空=默认区域色</span>
                </el-form-item>
                <el-form-item label="边框颜色">
                  <el-color-picker
                    :model-value="(getCustomAttr('mapStyle') || {}).borderColor"
                    @change="
                      v => {
                        setCustomAttr('mapStyle', {
                          ...(getCustomAttr('mapStyle') || {}),
                          borderColor: v || undefined
                        });
                        onStyleChange();
                      }
                    "
                  />
                </el-form-item>
                <el-form-item label="边框宽度">
                  <el-input-number
                    :model-value="(getCustomAttr('mapStyle') || {}).borderWidth ?? 1"
                    :min="0"
                    :max="10"
                    :step="0.5"
                    size="small"
                    controls-position="right"
                    @change="
                      v => {
                        setCustomAttr('mapStyle', { ...(getCustomAttr('mapStyle') || {}), borderWidth: v });
                        onStyleChange();
                      }
                    "
                  />
                </el-form-item>
                <el-form-item label="标签显示">
                  <el-switch
                    :model-value="(getCustomAttr('mapStyle') || {}).labelShow !== false"
                    @change="
                      v => {
                        setCustomAttr('mapStyle', { ...(getCustomAttr('mapStyle') || {}), labelShow: v });
                        onStyleChange();
                      }
                    "
                  />
                </el-form-item>
                <el-form-item label="标签颜色">
                  <el-color-picker
                    :model-value="(getCustomAttr('mapStyle') || {}).labelColor"
                    @change="
                      v => {
                        setCustomAttr('mapStyle', { ...(getCustomAttr('mapStyle') || {}), labelColor: v || undefined });
                        onStyleChange();
                      }
                    "
                  />
                </el-form-item>
              </template>

              <!-- 图例 -->
              <el-form-item label="图例位置" v-if="!isTableChart && !isLabelChart">
                <el-radio-group
                  :model-value="getCustomAttr('legendPos') || 'bottom'"
                  @change="
                    v => {
                      setCustomAttr('legendPos', v);
                      onStyleChange();
                    }
                  "
                >
                  <el-radio-button value="top">上</el-radio-button>
                  <el-radio-button value="bottom">下</el-radio-button>
                  <el-radio-button value="left">左</el-radio-button>
                  <el-radio-button value="right">右</el-radio-button>
                  <el-radio-button value="none">隐藏</el-radio-button>
                </el-radio-group>
              </el-form-item>

              <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（图例文字样式 + 坐标轴细配）-->
              <el-form-item label="图例文字" v-if="!isTableChart && !isLabelChart">
                <el-color-picker
                  :model-value="(getCustomAttr('legendText') || {}).color"
                  @change="
                    v => {
                      setCustomAttr('legendText', { ...(getCustomAttr('legendText') || {}), color: v });
                      onStyleChange();
                    }
                  "
                />
                <el-input-number
                  :model-value="(getCustomAttr('legendText') || {}).fontSize || 12"
                  :min="8"
                  :max="28"
                  size="small"
                  controls-position="right"
                  style="margin-left: 8px; width: 90px"
                  @change="
                    v => {
                      setCustomAttr('legendText', { ...(getCustomAttr('legendText') || {}), fontSize: v });
                      onStyleChange();
                    }
                  "
                />
              </el-form-item>

              <el-form-item label="X 轴显示" v-if="!isTableChart && !isLabelChart">
                <el-switch
                  :model-value="(getCustomAttr('xAxisConfig') || {}).show !== false"
                  @change="
                    v => {
                      setCustomAttr('xAxisConfig', { ...(getCustomAttr('xAxisConfig') || {}), show: v });
                      onStyleChange();
                    }
                  "
                />
              </el-form-item>
              <el-form-item label="轴线颜色" v-if="!isTableChart && !isLabelChart">
                <el-color-picker
                  :model-value="(getCustomAttr('xAxisConfig') || {}).axisLineColor"
                  @change="
                    v => {
                      setCustomAttr('xAxisConfig', { ...(getCustomAttr('xAxisConfig') || {}), axisLineColor: v });
                      onStyleChange();
                    }
                  "
                />
              </el-form-item>
              <el-form-item label="Y 轴显示" v-if="!isTableChart && !isLabelChart">
                <el-switch
                  :model-value="(getCustomAttr('yAxisConfig') || {}).show !== false"
                  @change="
                    v => {
                      setCustomAttr('yAxisConfig', { ...(getCustomAttr('yAxisConfig') || {}), show: v });
                      onStyleChange();
                    }
                  "
                />
              </el-form-item>
              <el-form-item label="网格线" v-if="!isTableChart && !isLabelChart">
                <el-switch
                  :model-value="(getCustomAttr('yAxisConfig') || {}).splitLineShow !== false"
                  @change="
                    v => {
                      setCustomAttr('yAxisConfig', { ...(getCustomAttr('yAxisConfig') || {}), splitLineShow: v });
                      onStyleChange();
                    }
                  "
                />
                <el-color-picker
                  :model-value="(getCustomAttr('yAxisConfig') || {}).splitLineColor"
                  size="small"
                  style="margin-left: 8px"
                  @change="
                    v => {
                      setCustomAttr('yAxisConfig', { ...(getCustomAttr('yAxisConfig') || {}), splitLineColor: v });
                      onStyleChange();
                    }
                  "
                />
              </el-form-item>
              <el-form-item label="单位后缀" v-if="!isTableChart && !isLabelChart">
                <el-input
                  :model-value="(getCustomAttr('yAxisConfig') || {}).unitSuffix"
                  placeholder="如：万元"
                  style="width: 120px"
                  @change="
                    v => {
                      setCustomAttr('yAxisConfig', { ...(getCustomAttr('yAxisConfig') || {}), unitSuffix: v });
                      onStyleChange();
                    }
                  "
                />
              </el-form-item>

              <!-- 数据标签 -->
              <el-form-item label="数据标签" v-if="!isTableChart">
                <el-switch
                  :model-value="getCustomAttr('showLabel') !== false"
                  @change="
                    v => {
                      setCustomAttr('showLabel', v);
                      onStyleChange();
                    }
                  "
                />
              </el-form-item>

              <!-- 指标卡专属：统计单位 + 指标说明 + 背景颜色 + 背景图片 -->
              <!--AI-GEN:2026-10-23 [MOD] by [Kimi] CHB（对齐设计图：补指标说明?提示与背景颜色；背景图片改为右侧装饰图，支持移除）-->
              <template v-if="isLabelChart">
                <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（字段映射组合展示：标签/数值/单位字段 + 文字位置；手动单位优先于单位字段）-->
                <el-form-item label="标签字段">
                  <el-select
                    :model-value="(getCustomAttr('labelConfig') || {}).labelField || ''"
                    clearable
                    placeholder="与数值拼接为「标签：值」"
                    @change="
                      v => {
                        setCustomAttr('labelConfig', { ...(getCustomAttr('labelConfig') || {}), labelField: v || '' });
                        onStyleChange();
                      }
                    "
                  >
                    <el-option
                      v-for="f in availableFields"
                      :key="f.id"
                      :label="f.name"
                      :value="f.originName || f.name"
                    />
                  </el-select>
                </el-form-item>
                <el-form-item label="数值字段">
                  <el-select
                    :model-value="(getCustomAttr('labelConfig') || {}).valueField || ''"
                    clearable
                    placeholder="缺省取 Y 轴第一度量"
                    @change="
                      v => {
                        setCustomAttr('labelConfig', { ...(getCustomAttr('labelConfig') || {}), valueField: v || '' });
                        onStyleChange();
                      }
                    "
                  >
                    <el-option
                      v-for="f in availableFields"
                      :key="f.id"
                      :label="f.name"
                      :value="f.originName || f.name"
                    />
                  </el-select>
                </el-form-item>
                <el-form-item label="单位字段">
                  <el-select
                    :model-value="(getCustomAttr('labelConfig') || {}).unitField || ''"
                    clearable
                    placeholder="可从数据列取单位（如 stat_unit）"
                    @change="
                      v => {
                        setCustomAttr('labelConfig', { ...(getCustomAttr('labelConfig') || {}), unitField: v || '' });
                        onStyleChange();
                      }
                    "
                  >
                    <el-option
                      v-for="f in availableFields"
                      :key="f.id"
                      :label="f.name"
                      :value="f.originName || f.name"
                    />
                  </el-select>
                </el-form-item>
                <!--AI-GEN:2026-10-22 [MOD] by [GLM] ZR（@input 即时保存，修复输入内容消失）-->
                <el-form-item label="数值单位">
                  <el-input
                    :model-value="getCustomAttr('unit') || ''"
                    placeholder="如：场、次、个（填写后优先于单位字段）"
                    @input="
                      v => {
                        setCustomAttr('unit', v);
                      }
                    "
                    @change="onStyleChange"
                    clearable
                  />
                </el-form-item>
                <el-form-item label="数值颜色">
                  <el-color-picker
                    :model-value="(getCustomAttr('labelConfig') || {}).valueColor"
                    @change="
                      v => {
                        setCustomAttr('labelConfig', { ...(getCustomAttr('labelConfig') || {}), valueColor: v });
                        onStyleChange();
                      }
                    "
                  />
                </el-form-item>
                <el-form-item label="数值字号">
                  <el-input-number
                    :model-value="(getCustomAttr('labelConfig') || {}).fontSize || 34"
                    :min="12"
                    :max="120"
                    size="small"
                    controls-position="right"
                    style="width: 100%"
                    @change="
                      v => {
                        setCustomAttr('labelConfig', { ...(getCustomAttr('labelConfig') || {}), fontSize: v });
                        onStyleChange();
                      }
                    "
                  />
                </el-form-item>
                <el-form-item label="文字位置">
                  <div style="display: flex; flex-wrap: wrap; gap: 8px; align-items: center">
                    <el-radio-group
                      :model-value="(getCustomAttr('labelConfig') || {}).hAlign || 'left'"
                      size="small"
                      @change="
                        v => {
                          setCustomAttr('labelConfig', { ...(getCustomAttr('labelConfig') || {}), hAlign: v });
                          onStyleChange();
                        }
                      "
                    >
                      <el-radio-button value="left">居左</el-radio-button>
                      <el-radio-button value="center">居中</el-radio-button>
                      <el-radio-button value="right">居右</el-radio-button>
                    </el-radio-group>
                    <el-radio-group
                      :model-value="(getCustomAttr('labelConfig') || {}).vAlign || 'top'"
                      size="small"
                      @change="
                        v => {
                          setCustomAttr('labelConfig', { ...(getCustomAttr('labelConfig') || {}), vAlign: v });
                          onStyleChange();
                        }
                      "
                    >
                      <el-radio-button value="top">上</el-radio-button>
                      <el-radio-button value="middle">中</el-radio-button>
                      <el-radio-button value="bottom">下</el-radio-button>
                    </el-radio-group>
                  </div>
                </el-form-item>
                <!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（X/Y 偏移像素级微调，el-input-number 自带方向键步进）-->
                <el-form-item label="位置微调">
                  <div style="display: flex; gap: 8px; align-items: center">
                    <span style="font-size: 12px; color: #909399">X</span>
                    <el-input-number
                      :model-value="getCustomAttr('labelConfig')?.offsetX ?? 12"
                      :min="0"
                      :max="2000"
                      size="small"
                      controls-position="right"
                      style="width: 100px"
                      @change="
                        v => {
                          setCustomAttr('labelConfig', { ...(getCustomAttr('labelConfig') || {}), offsetX: v ?? 12 });
                          onStyleChange();
                        }
                      "
                    />
                    <span style="font-size: 12px; color: #909399">Y</span>
                    <el-input-number
                      :model-value="getCustomAttr('labelConfig')?.offsetY ?? 0"
                      :min="0"
                      :max="2000"
                      size="small"
                      controls-position="right"
                      style="width: 100px"
                      @change="
                        v => {
                          setCustomAttr('labelConfig', { ...(getCustomAttr('labelConfig') || {}), offsetY: v ?? 0 });
                          onStyleChange();
                        }
                      "
                    />
                  </div>
                </el-form-item>
                <el-form-item label="背景图片">
                  <div style="display: flex; align-items: center; gap: 8px">
                    <el-upload
                      accept=".png,.jpg,.jpeg,.gif,.bmp,.webp,.ico"
                      :show-file-list="false"
                      :on-change="handleLabelBgUpload"
                    >
                      <el-button size="small" type="primary">选择背景图片</el-button>
                    </el-upload>
                    <el-button
                      v-if="getCustomAttr('bgImage')"
                      size="small"
                      link
                      type="danger"
                      @click="
                        setCustomAttr('bgImage', '');
                        onStyleChange();
                      "
                      >移除</el-button>
                  </div>
                </el-form-item>
                <div v-if="getCustomAttr('bgImage')" class="label-bg-preview">
                  <img :src="getCustomAttr('bgImage')" alt="背景预览" />
                </div>
              </template>

              <!-- X 轴旋转 -->
              <el-form-item label="X轴标签旋转" v-if="isAxisChart">
                <el-slider
                  :model-value="getCustomAttr('xAxisRotate') || 0"
                  :min="0"
                  :max="90"
                  :step="15"
                  @change="
                    v => {
                      setCustomAttr('xAxisRotate', v);
                      onStyleChange();
                    }
                  "
                  show-input
                  size="small"
                />
              </el-form-item>

              <!-- 自动刷新 -->
              <el-form-item>
                <template #label>
                  <span class="label-with-help">
                    自动刷新
                    <el-tooltip
                      placement="top"
                      effect="dark"
                      content="开启后，设计器画布会按设定间隔自动重新查询该图表的数据（发布后的查看页暂不自动刷新），适合在线率、告警数等实时指标。静态报表建议关闭，避免频繁查询数据库。需先选择数据集才生效。"
                    >
                      <span class="form-help-icon">?</span>
                    </el-tooltip>
                  </span>
                </template>
                <el-switch
                  :model-value="activeChart.refreshEnable === 1"
                  @change="v => (activeChart.refreshEnable = v ? 1 : 0)"
                />
              </el-form-item>
              <el-form-item v-if="activeChart.refreshEnable === 1">
                <template #label>
                  <span class="label-with-help">
                    刷新间隔(秒)
                    <el-tooltip
                      placement="top"
                      effect="dark"
                      content="两次自动查询之间的间隔，最小 5 秒、最大 3600 秒。间隔越短数据越实时，但对数据库和接口的压力越大，建议按数据更新频率设置（如 30 秒或 60 秒）。"
                    >
                      <span class="form-help-icon">?</span>
                    </el-tooltip>
                  </span>
                </template>
                <el-input-number v-model="activeChart.refreshTime" :min="5" :max="3600" :step="5" style="width: 100%" />
              </el-form-item>
            </el-form>
          </el-tab-pane>

          <!-- 过滤条件 Tab -->
          <el-tab-pane label="过滤" name="filter">
            <div class="panel-header">过滤条件</div>
            <div class="filter-editor">
              <div v-for="(cond, idx) in filterConditions" :key="idx" class="filter-row">
                <el-select v-model="cond.field" placeholder="字段" size="small" style="width: 35%">
                  <el-option v-for="f in availableFields" :key="f.id" :label="f.name" :value="f.originName || f.name" />
                </el-select>
                <el-select v-model="cond.op" placeholder="条件" size="small" style="width: 25%">
                  <el-option label="=" value="=" />
                  <el-option label="!=" value="!=" />
                  <el-option label=">" value=">" />
                  <el-option label="<" value="<" />
                  <el-option label=">=" value=">=" />
                  <el-option label="<=" value="<=" />
                  <el-option label="LIKE" value="LIKE" />
                  <el-option label="IN" value="IN" />
                </el-select>
                <el-input v-model="cond.value" placeholder="值" size="small" style="width: 30%" />
                <el-button link type="danger" size="small" @click="filterConditions.splice(idx, 1)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </div>
              <el-button size="small" plain @click="filterConditions.push({ field: '', op: '=', value: '' })">
                <el-icon><Plus /></el-icon>添加条件
              </el-button>
              <el-button size="small" type="primary" plain @click="applyFilters" style="margin-top: 8px; width: 100%">
                应用过滤
              </el-button>
            </div>
          </el-tab-pane>

          <!-- 交互配置 Tab -->
          <el-tab-pane label="交互" name="interaction">
            <div class="panel-header">交互配置</div>
            <!--AI-GEN:2026-11-10 [NEW] by [GLM] ZR（交互生效范围说明）-->
            <!--AI-GEN:2026-11-10 [FIX] by [GLM] ZR（原 text-xs/bg-blue-50 等 Tailwind 类项目未接入不生效，提示文字以默认字号裸显突兀，改用 scoped 样式类）-->
            <div class="interaction-tip">
              💡 单击图表数据项触发；同屏联动 / 跳转 / 下钻在编辑器与发布、分享页均生效，词云与表格图表不响应点击交互。
            </div>
            <el-collapse v-model="interactionCollapse" class="interaction-collapse">
              <!-- 联动配置 -->
              <!--AI-GEN:2026-11-10 [MOD] by [GLM] ZR（折叠标题加悬浮问号使用说明）-->
              <el-collapse-item name="linkage">
                <template #title>
                  <span>联动配置</span>
                  <el-tooltip
                    content="单击图表数据项触发。同屏：勾选本面板内目标图表，点击后按「目标字段=点击值」立即过滤刷新目标图表，目标图标题旁可点 ✕ 恢复；跨面板：填目标面板 ID/链接，点击后过滤条件暂存（5 分钟内有效），打开目标面板时自动应用到含该维度字段的图表，需配合跳转或手动打开目标面板"
                    placement="top"
                    effect="dark"
                  >
                    <el-icon style="margin-left: 6px; color: #909399; cursor: help; vertical-align: -2px" @click.stop
                      ><QuestionFilled
                    /></el-icon>
                  </el-tooltip>
                </template>
                <div class="interaction-tip" style="margin-bottom: 10px">
                  💡 支持同屏图表联动 & 跨面板跳转后自动过滤
                </div>
                <div v-for="(lk, idx) in linkageConfigs" :key="idx" class="interaction-row">
                  <el-form @submit.prevent label-width="70px" size="small">
                    <el-form-item label="源字段">
                      <el-select v-model="lk.sourceField" placeholder="选择字段" size="small" style="width: 100%">
                        <el-option
                          v-for="f in availableFields"
                          :key="f.id"
                          :label="f.name"
                          :value="f.originName || f.name"
                        />
                      </el-select>
                    </el-form-item>
                    <el-form-item label="联动范围">
                      <el-radio-group v-model="lk.scope">
                        <el-radio-button label="same-panel">同屏</el-radio-button>
                        <el-radio-button label="cross-panel">跨面板</el-radio-button>
                      </el-radio-group>
                    </el-form-item>
                    <el-form-item label="目标图表" v-if="lk.scope === 'same-panel'">
                      <el-select
                        multiple
                        v-model="lk.targetChartIds"
                        placeholder="选中图表"
                        size="small"
                        style="width: 100%"
                      >
                        <el-option
                          v-for="c in charts.filter(cc => cc.id !== activeChartId)"
                          :key="c.id"
                          :label="c.name"
                          :value="c.id"
                        />
                      </el-select>
                    </el-form-item>
                    <el-form-item label="目标面板" v-if="lk.scope === 'cross-panel'">
                      <el-input v-model="lk.targetPanelId" placeholder="目标面板 ID 或 URL 路径" size="small">
                        <template #append>
                          <el-button @click="copyCurrentUrl">复制链接</el-button>
                        </template>
                      </el-input>
                      <div class="interaction-tip" style="padding: 4px 6px; margin: 4px 0 0; background: transparent">
                        📋 示例：http://localhost:3000/bi/dashboard/editor/337625177334480896
                      </div>
                    </el-form-item>
                    <el-form-item label="目标字段">
                      <el-select v-model="lk.targetField" placeholder="选择字段" size="small" style="width: 100%">
                        <el-option
                          v-for="f in availableFields"
                          :key="f.id"
                          :label="f.name"
                          :value="f.originName || f.name"
                        />
                      </el-select>
                    </el-form-item>
                  </el-form>
                  <el-button
                    link
                    type="danger"
                    size="small"
                    @click="linkageConfigs.splice(idx, 1)"
                    style="position: absolute; top: 8px; right: 8px"
                  >
                    <el-icon><Delete /></el-icon>
                  </el-button>
                </div>
                <el-button
                  size="small"
                  plain
                  @click="
                    linkageConfigs.push({ sourceField: '', targetChartIds: [], targetField: '', scope: 'same-panel' })
                  "
                >
                  <el-icon><Plus /></el-icon>添加联动规则
                </el-button>
              </el-collapse-item>

              <!-- 跳转配置 -->
              <!--AI-GEN:2026-11-10 [MOD] by [GLM] ZR（折叠标题加悬浮问号使用说明）-->
              <el-collapse-item name="jump">
                <template #title>
                  <span>跳转配置</span>
                  <el-tooltip
                    content="单击图表数据项后跳转。URL：目标链接支持 {name}/{value} 占位符替换为点击值，「传参字段」填 JSON 数组 [{field, param}] 把点击数据拼为查询参数，新窗口打开；大屏：填目标大屏 ID（或完整地址的末段 ID），配合跨面板联动时跳转自动携带过滤条件"
                    placement="top"
                    effect="dark"
                  >
                    <el-icon style="margin-left: 6px; color: #909399; cursor: help; vertical-align: -2px" @click.stop
                      ><QuestionFilled
                    /></el-icon>
                  </el-tooltip>
                </template>
                <el-form @submit.prevent label-position="top" size="small" class="prop-form">
                  <el-form-item label="启用跳转">
                    <el-switch v-model="jumpConfig.enabled" />
                  </el-form-item>
                  <template v-if="jumpConfig.enabled">
                    <el-form-item label="跳转类型">
                      <el-radio-group v-model="jumpConfig.type">
                        <el-radio-button value="panel">大屏</el-radio-button>
                        <el-radio-button value="url">URL</el-radio-button>
                      </el-radio-group>
                    </el-form-item>
                    <el-form-item label="目标" v-if="jumpConfig.type === 'url'">
                      <el-input v-model="jumpConfig.target" placeholder="https://..." />
                    </el-form-item>
                    <el-form-item label="目标大屏" v-else>
                      <el-input v-model="jumpConfig.target" placeholder="大屏ID或路径" />
                    </el-form-item>
                    <el-form-item label="传参字段">
                      <el-input
                        v-model="jumpConfig.params"
                        placeholder="JSON: [{field, param}]"
                        type="textarea"
                        :rows="2"
                      />
                    </el-form-item>
                  </template>
                </el-form>
              </el-collapse-item>

              <!-- 下钻配置 -->
              <!--AI-GEN:2026-11-10 [MOD] by [GLM] ZR（折叠标题加悬浮问号使用说明）-->
              <el-collapse-item name="drill">
                <template #title>
                  <span>下钻配置</span>
                  <el-tooltip
                    content="按顺序逐层下钻：点击数据项后 X 轴切换为下一层字段，过滤条件逐层 AND 累积；下钻后标题旁出现面包屑，点任意层级可回跳。表格/词云/地图图表不响应下钻点击"
                    placement="top"
                    effect="dark"
                  >
                    <el-icon style="margin-left: 6px; color: #909399; cursor: help; vertical-align: -2px" @click.stop
                      ><QuestionFilled
                    /></el-icon>
                  </el-tooltip>
                </template>
                <div v-for="(dr, idx) in drillConfigs" :key="idx" class="interaction-row">
                  <el-select v-model="dr.field" placeholder="下钻字段" size="small" style="width: 45%">
                    <el-option
                      v-for="f in availableFields"
                      :key="f.id"
                      :label="f.name"
                      :value="f.originName || f.name"
                    />
                  </el-select>
                  <el-input v-model="dr.label" placeholder="显示名称" size="small" style="width: 35%" />
                  <!--AI-GEN:2026-10-20 [MOD] by [GLM] ZR（右侧上下箭头并加宽：原默认左右加减号占满 60px 挡住数值）-->
                  <el-input-number
                    v-model="dr.order"
                    :min="0"
                    :max="10"
                    size="small"
                    controls-position="right"
                    style="width: 76px"
                  />
                  <el-button link type="danger" size="small" @click="drillConfigs.splice(idx, 1)"
                    ><el-icon><Delete /></el-icon
                  ></el-button>
                </div>
                <el-button
                  size="small"
                  plain
                  @click="drillConfigs.push({ field: '', label: '', order: drillConfigs.length })"
                >
                  <el-icon><Plus /></el-icon>添加下钻层级
                </el-button>
              </el-collapse-item>
            </el-collapse>
          </el-tab-pane>

          <!-- 高级配置 Tab -->
          <el-tab-pane label="高级" name="advanced" v-if="!isTableChart && !isLabelChart">
            <div class="panel-header">高级配置</div>
            <el-collapse v-model="advancedCollapse" class="interaction-collapse">
              <!-- 辅助线 -->
              <el-collapse-item title="辅助线" name="auxLine">
                <div v-for="(al, idx) in advancedConfig.auxiliaryLines" :key="idx" class="interaction-row">
                  <el-select v-model="al.type" placeholder="类型" size="small" style="width: 100%">
                    <el-option label="平均值线" value="average" />
                    <el-option label="最大值线" value="max" />
                    <el-option label="最小值线" value="min" />
                    <el-option label="自定义值" value="custom" />
                  </el-select>
                  <el-input
                    v-if="al.type === 'custom'"
                    v-model="al.value"
                    placeholder="自定义数值"
                    size="small"
                    style="width: 100%; margin-top: 4px"
                  />
                  <el-input v-model="al.label" placeholder="标签" size="small" style="width: 60%; margin-top: 4px" />
                  <el-color-picker v-model="al.color" size="small" style="margin-top: 4px" />
                  <el-select
                    v-model="al.lineStyle"
                    placeholder="线型"
                    size="small"
                    style="width: 80px; margin-top: 4px"
                  >
                    <el-option label="实线" value="solid" />
                    <el-option label="虚线" value="dashed" />
                    <el-option label="点线" value="dotted" />
                  </el-select>
                  <el-button
                    link
                    type="danger"
                    size="small"
                    @click="advancedConfig.auxiliaryLines.splice(idx, 1)"
                    style="margin-top: 2px"
                    ><el-icon><Delete /></el-icon
                  ></el-button>
                </div>
                <el-button
                  size="small"
                  plain
                  @click="
                    advancedConfig.auxiliaryLines.push({
                      type: 'average',
                      label: '',
                      color: '#f56c6c',
                      lineStyle: 'dashed',
                      value: ''
                    })
                  "
                >
                  <el-icon><Plus /></el-icon>添加辅助线
                </el-button>
              </el-collapse-item>

              <!-- 阈值配置 -->
              <el-collapse-item title="阈值配色" name="threshold">
                <div v-for="(th, idx) in advancedConfig.thresholds" :key="idx" class="interaction-row">
                  <el-select v-model="th.op" placeholder="条件" size="small" style="width: 80px">
                    <el-option label=">" value=">" />
                    <el-option label="<" value="<" />
                    <el-option label=">=" value=">=" />
                    <el-option label="<=" value="<=" />
                    <el-option label="=" value="=" />
                  </el-select>
                  <!--AI-GEN:2026-10-20 [MOD] by [GLM] ZR（同款遮挡：100px 减左右箭头后数字区仅 36px）-->
                  <el-input-number v-model="th.value" size="small" controls-position="right" style="width: 110px" />
                  <el-color-picker v-model="th.color" size="small" />
                  <el-button link type="danger" size="small" @click="advancedConfig.thresholds.splice(idx, 1)"
                    ><el-icon><Delete /></el-icon
                  ></el-button>
                </div>
                <el-button
                  size="small"
                  plain
                  @click="advancedConfig.thresholds.push({ op: '>', value: 0, color: '#f56c6c' })"
                >
                  <el-icon><Plus /></el-icon>添加阈值
                </el-button>
              </el-collapse-item>

              <!-- 趋势线 -->
              <el-collapse-item title="趋势线" name="trend">
                <el-form @submit.prevent label-position="top" size="small" class="prop-form">
                  <el-form-item label="显示趋势线">
                    <el-switch v-model="advancedConfig.trendLine.enabled" />
                  </el-form-item>
                  <template v-if="advancedConfig.trendLine.enabled">
                    <el-form-item>
                      <template #label>
                        <span
                          >拟合类型<el-tooltip
                            content="对每个度量序列做最小二乘拟合，各画一条趋势虚线；当前版本仅支持线性回归，多项式/指数选项暂按线性回归处理"
                            placement="top"
                            effect="dark"
                            ><el-icon style="margin-left: 4px; color: #909399; cursor: help; vertical-align: -2px"
                              ><QuestionFilled /></el-icon></el-tooltip
                        ></span>
                      </template>
                      <el-select v-model="advancedConfig.trendLine.type" style="width: 100%">
                        <el-option label="线性回归" value="linear" />
                        <el-option label="多项式" value="polynomial" />
                        <el-option label="指数" value="exponential" />
                      </el-select>
                    </el-form-item>
                    <el-form-item label="显示公式">
                      <el-switch v-model="advancedConfig.trendLine.showFormula" />
                    </el-form-item>
                  </template>
                </el-form>
              </el-collapse-item>

              <!-- 预测 -->
              <el-collapse-item title="数据预测" name="prediction">
                <el-form @submit.prevent label-position="top" size="small" class="prop-form">
                  <el-form-item label="启用预测">
                    <el-switch v-model="advancedConfig.prediction.enabled" />
                  </el-form-item>
                  <template v-if="advancedConfig.prediction.enabled">
                    <el-form-item label="预测期数">
                      <el-input-number
                        v-model="advancedConfig.prediction.periods"
                        :min="1"
                        :max="30"
                        style="width: 100%"
                      />
                    </el-form-item>
                    <el-form-item>
                      <template #label>
                        <span
                          >预测方法<el-tooltip
                            content="移动平均：取近 3 期均值顺延 N 期，适合平稳数据（预测为水平线）；线性外推：按最小二乘回归直线继续外推 N 期，体现升降趋势。预测值仅供参考"
                            placement="top"
                            effect="dark"
                            ><el-icon style="margin-left: 4px; color: #909399; cursor: help; vertical-align: -2px"
                              ><QuestionFilled /></el-icon></el-tooltip
                        ></span>
                      </template>
                      <el-select v-model="advancedConfig.prediction.method" style="width: 100%">
                        <el-option label="移动平均" value="movingAverage" />
                        <el-option label="线性外推" value="linearExtrapolation" />
                      </el-select>
                    </el-form-item>
                  </template>
                </el-form>
              </el-collapse-item>
            </el-collapse>
            <el-button
              size="small"
              type="primary"
              plain
              style="width: 100%; margin-top: 12px"
              @click="applyAdvancedConfig"
            >
              应用高级配置
            </el-button>
          </el-tab-pane>
        </el-tabs>
      </div>

      <!-- 无选中图表时的右侧提示 -->
      <div class="right-panel" v-else>
        <div class="panel-header">属性面板</div>
        <div class="no-selection-tip">
          <el-icon :size="48" color="#c0c4cc"><Setting /></el-icon>
          <p>点击画布上的图表<br />编辑数据配置和样式</p>
        </div>
      </div>
    </div>

    <!-- 全局样式弹窗 -->
    <el-dialog v-model="showGlobalStyle" title="画布样式" width="480px" append-to-body>
      <el-form @submit.prevent label-width="100px" size="small">
        <el-form-item label="画布宽度">
          <el-input-number v-model="globalStyle.width" :min="800" :max="3840" :step="100" />
        </el-form-item>
        <el-form-item label="画布高度">
          <el-input-number v-model="globalStyle.height" :min="600" :max="2160" :step="100" />
        </el-form-item>
        <el-form-item label="背景颜色">
          <el-color-picker v-model="globalStyle.backgroundColor" />
        </el-form-item>
        <el-form-item label="背景图片">
          <div class="background-image-setting">
            <el-input v-model="globalStyle.backgroundImage" clearable placeholder="输入图片 URL" />
            <el-upload
              class="background-image-upload"
              accept="image/*"
              :auto-upload="false"
              :show-file-list="false"
              :limit="1"
              :on-change="handleBackgroundImageUpload"
            >
              <el-button size="small" type="primary">选择背景图片</el-button>
            </el-upload>
            <span class="background-image-hint"
              >支持上传本地图片，宽度拉伸至 100%，高度按图片比例自适应；最大 15MB，大图自动压缩（最长边 1920px）</span
            >
          </div>
        </el-form-item>
        <el-form-item label="主题">
          <el-radio-group v-model="globalStyle.theme">
            <el-radio-button value="dark">深色</el-radio-button>
            <el-radio-button value="light">浅色</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <!--AI-GEN:2026-11-10 [NEW] by [GLM] ZR（画布设置补网格显示/吸附对齐开关：原先 showGrid/snapEnabled 只有状态无 UI 入口）-->
        <el-form-item label="显示网格">
          <el-switch v-model="globalStyle.showGrid" />
        </el-form-item>
        <el-form-item label="吸附对齐">
          <el-switch v-model="globalStyle.snapEnabled" />
          <!-- @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题18）说明文案随解耦更新：吸附不再依赖网格显示 -->
          <span class="snap-setting-hint">开启后拖动/缩放/拖入按 40px 网格线吸附，与「显示网格」无关</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showGlobalStyle = false">关闭</el-button>
        <el-button type="primary" @click="applyGlobalStyle">应用</el-button>
      </template>
    </el-dialog>

    <!-- 分享弹窗 -->
    <ShareDialog v-model="showShareDialog" :panel-id="panelId" />

    <!-- 存为模板弹窗 -->
    <el-dialog v-model="showTemplateDialog" title="保存为模板" width="400px" append-to-body>
      <el-form @submit.prevent label-width="80px" size="small">
        <el-form-item label="模板名称">
          <el-input v-model="templateName" placeholder="输入模板名称" maxlength="128" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showTemplateDialog = false">取消</el-button>
        <el-button type="primary" @click="confirmSaveTemplate" :loading="savingTemplate">保存</el-button>
      </template>
    </el-dialog>

    <!-- 过滤组件管理弹窗 -->
    <el-dialog v-model="showFilterDialog" title="过滤组件管理" width="680px" append-to-body>
      <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（过滤列表加载局部 loading 绑弹窗内容区）-->
      <div class="filter-mgmt-list" v-loading="filterListLoading">
        <div class="filter-mgmt-hint">过滤组件只作用于绑定相同数据集的图表；日期范围请绑定日期或时间字段。</div>
        <div v-for="(flt, idx) in panelFilters" :key="flt.id" class="filter-mgmt-row">
          <el-input v-model="flt.label" placeholder="显示标签" size="small" style="width: 100px" maxlength="128" />
          <el-select v-model="flt.filterType" placeholder="类型" size="small" style="width: 100px">
            <el-option label="下拉选择" value="select" />
            <el-option label="日期范围" value="daterange" />
            <el-option label="文本输入" value="text" />
            <el-option label="数值输入" value="number" />
          </el-select>
          <div class="filter-dataset-picker">
            <el-button
              size="small"
              style="width: 120px; justify-content: space-between"
              @click="openDatasetPicker({ type: 'filter', filter: flt })"
            >
              <span>{{ getDatasetName(flt.datasetId) || '数据集' }}</span><el-icon><ArrowDown /></el-icon>
            </el-button>
            <el-button
              v-if="flt.datasetId"
              size="small"
              link
              type="danger"
              title="清除数据集"
              @click="onFilterDatasetClear(flt)"
              ><el-icon><Close /></el-icon
            ></el-button>
          </div>
          <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（行内换数据集后字段加载局部 loading）-->
          <el-select
            v-model="flt.fieldName"
            placeholder="绑定字段"
            size="small"
            style="width: 110px"
            filterable
            clearable
            :loading="filterFieldLoadingDs === String(flt.datasetId)"
          >
            <el-option
              v-for="f in filterFieldOptions[flt.datasetId] || []"
              :key="f.id"
              :label="f.name"
              :value="f.originName || f.name"
            />
          </el-select>
          <!--AI-GEN:2026-10-21 [MOD] by [GLM] ZR（日期范围默认值改快捷下拉：本日/本周/本月/本季/本年）-->
          <el-select
            v-if="flt.filterType === 'daterange'"
            v-model="flt.defaultValue"
            placeholder="默认范围"
            size="small"
            style="width: 100px"
            clearable
          >
            <el-option label="本日" value="today" />
            <el-option label="本周" value="week" />
            <el-option label="本月" value="month" />
            <el-option label="本季" value="quarter" />
            <el-option label="本年" value="year" />
          </el-select>
          <el-input v-else v-model="flt.defaultValue" placeholder="默认值" size="small" style="width: 80px" />
          <!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 已保存过滤行删除期间转圈（未保存行不走接口不触发）-->
          <el-button
            link
            type="danger"
            size="small"
            :loading="flt.id != null && removingFilterId === flt.id"
            @click="removePanelFilter(idx)"
            ><el-icon><Delete /></el-icon
          ></el-button>
          <!--AI-GEN:2026-10-21 [NEW] by [GLM] ZR（下拉选项手动枚举：label/value 行编辑，存 options_json）-->
          <div
            v-if="flt.filterType === 'select'"
            style="
              width: 100%;
              display: flex;
              flex-direction: column;
              gap: 4px;
              padding: 6px 8px;
              background: #f5f7fa;
              border-radius: 4px;
            "
          >
            <div style="font-size: 12px; color: #909399">下拉选项（显示名 / 值，显示名留空则用值）</div>
            <div v-for="(opt, oi) in flt._options || []" :key="oi" style="display: flex; gap: 4px; align-items: center">
              <el-input v-model="opt.label" size="small" placeholder="显示名" style="flex: 1" />
              <el-input v-model="opt.value" size="small" placeholder="值" style="flex: 1" />
              <el-button link type="danger" size="small" @click="flt._options.splice(oi, 1)"
                ><el-icon><Delete /></el-icon
              ></el-button>
            </div>
            <el-button
              link
              type="primary"
              size="small"
              style="align-self: flex-start"
              @click="(flt._options = flt._options || []).push({ label: '', value: '' })"
            >
              <el-icon><Plus /></el-icon> 添加选项
            </el-button>
          </div>
        </div>
        <el-button size="small" plain @click="addPanelFilter" style="margin-top: 8px">
          <el-icon><Plus /></el-icon>添加过滤组件
        </el-button>
      </div>
      <template #footer>
        <el-button @click="showFilterDialog = false">关闭</el-button>
        <el-button type="primary" @click="saveAllFilters" :loading="savingFilters">保存</el-button>
      </template>
    </el-dialog>

    <!-- 预览弹窗 -->
    <el-dialog v-model="showPreview" class="preview-dialog" :title="'预览 - ' + panelName" fullscreen append-to-body>
      <div ref="previewCanvasElement" class="preview-canvas">
        <div class="preview-viewport" :style="previewViewportStyle">
          <div class="preview-stage" :style="previewStageStyle">
            <div
              v-for="(chart, idx) in charts"
              :key="'p-' + chart.id"
              class="preview-chart-card"
              :style="getChartCardStyle(chart, idx)"
            >
              <!--AI-GEN:2026-10-23 [MOD] by [Kimi] CHB（指标卡无系统表头，标题由 MetricCard 按设计图渲染在卡片内左上角）-->
              <div v-if="chart.type !== 'label'" class="chart-card-header" :style="chartHeaderStyle">
                <span>{{ chart.title || chart.name }}</span>
              </div>
              <div v-if="chart.type === 'label'" class="chart-card-body">
                <MetricCard v-if="chart._data" :chart="chart" :theme="globalStyle.theme" />
                <div v-else class="chart-placeholder">
                  <span>无数据</span>
                </div>
              </div>
              <div
                v-else
                class="chart-card-body"
                :class="{ 'table-body': chart.type === 'table-normal' }"
                :ref="el => setPreviewRef(chart.id, el)"
              >
                <div v-if="chart.type === 'table-normal' && chart._data" class="table-container">
                  <!-- @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题26）预览明细表改用 TableChart：支持列样式配置与行轮播 -->
                  <TableChart
                    :fields="chart._data.fields"
                    :rows="chart._data.rows"
                    :columns-config="getChartTableColumns(chart)"
                    :carousel="getChartTableCarousel(chart)"
                    :palette="chartPalette(chart)"
                  />
                </div>
                <div v-else-if="!chart._data" class="chart-placeholder">
                  <span>无数据</span>
                </div>
              </div>
            </div>
            <el-empty v-if="charts.length === 0" description="暂无图表" />
            <div
              v-for="(comp, cidx) in panelComponents"
              :key="'preview-comp-' + (comp.componentId || cidx)"
              class="preview-component-card"
              :style="getComponentPreviewStyle(comp)"
            >
              <div class="component-card-toolbar">
                <span>{{ comp.name }}</span>
              </div>
              <ComponentBlock
                :comp="comp"
                :panel-id="panelId"
                :tab-active-key="tabActiveMap[comp.componentId] || ''"
                @tab-change="
                  key => {
                    tabActiveMap[comp.componentId] = key;
                  }
                "
              />
            </div>
          </div>
        </div>
      </div>
    </el-dialog>

    <el-dialog v-model="showDatasetPicker" title="选择数据集" width="860px" append-to-body>
      <div class="dataset-picker-layout">
        <aside class="dataset-picker-tree">
          <div class="dataset-picker-heading">数据集分组</div>
          <el-tree
            :data="datasetGroupTree"
            :props="{ label: 'name', children: 'children' }"
            node-key="id"
            highlight-current
            default-expand-all
            :current-node-key="activeDatasetGroupId"
            @node-click="selectDatasetGroup"
          />
        </aside>
        <section class="dataset-picker-content">
          <el-input v-model="datasetPickerKeyword" placeholder="搜索数据集名称" clearable>
            <template #prefix
              ><el-icon><Search /></el-icon
            ></template>
          </el-input>
          <div class="dataset-picker-list">
            <button
              v-for="ds in filteredPickerDatasets"
              :key="String(ds.id)"
              class="dataset-picker-item"
              :class="{ selected: isDatasetPickerSelected(ds) }"
              :aria-pressed="isDatasetPickerSelected(ds)"
              @click="choosePickerDataset(ds)"
            >
              <span
                ><b>{{ ds.name }}</b
                ><small>{{ ds.datasourceName || ds.type || '数据集' }}</small></span
              >
              <el-tag
                v-if="isDatasetPickerSelected(ds)"
                size="small"
                type="primary"
                effect="light"
                class="dataset-picker-current"
                >当前绑定</el-tag
              >
              <el-icon v-if="isDatasetPickerSelected(ds)"><Check /></el-icon>
            </button>
            <el-empty v-if="filteredPickerDatasets.length === 0" description="当前分组暂无数据集" :image-size="72" />
          </div>
        </section>
      </div>
      <template #footer><el-button @click="showDatasetPicker = false">取消</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onBeforeUnmount, nextTick, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import echarts from '@/utils/echarts';
import html2canvas from 'html2canvas';
// @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题16）补 renamePanel 导入（面板改名专用接口，由 api/bi.js 提供）
import {
  getPanelById,
  updatePanel,
  renamePanel,
  saveChart,
  batchSaveCharts,
  getChartData,
  saveTemplate,
  getFilterList,
  saveFilter,
  deleteFilter,
  getDrillData,
  exportChartExcel
} from '@/api/bi';
import { getDatasetPage, getDatasetFields, getDatasetGroupTree } from '@/api/warehouse';
import { fetchAllPages } from '@/utils/fetchAllPages';
//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB（过滤条件构建抽到共享工具，与 ViewPanel 发布口径同源）
import { resolveDatePreset, buildFilterConditions } from '@/utils/panelFilterUtils';
import ShareDialog from './components/ShareDialog.vue';
import PublishScopeDialog from './components/PublishScopeDialog.vue'; //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR（设计器内发布）
import ComponentBlock from './components/ComponentBlock.vue';
import MetricCard from './components/MetricCard.vue'; //@AI-GEN:2026-10-23 [NEW] by [Kimi] CHB（指标卡 DOM 渲染）
// @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题26）列表组件统一渲染器：列样式 + 行轮播
import TableChart from './components/TableChart.vue';
import {
  createDefaultChartLayout,
  fitCanvasHeightToLayouts,
  normalizeChartLayout,
  parsePanelLayout,
  placeChartWithoutOverlap,
  resolveChartLayoutCollisions,
  serializePanelLayout,
  // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器工具
  chartAbsoluteLayout,
  chartVisibleInTab,
  buildTabActiveMap,
  findTabContainerAt
} from '@/utils/biDashboardLayout';
import { copyText } from '@/utils/clipboard';
import { COLOR_THEMES as colorThemes, buildEditorChartOption } from './editorChartOption';
import { readImageFile, compressImageForDashboard } from './editorImage';
//@AI-GEN:2026-10-30 [NEW] by [GLM] 等保2.0 B4-6：纯展示/几何函数外置，Editor.vue 只保留状态相关逻辑
import {
  componentOverlaps,
  componentCardStyle,
  getComponentPreviewStyle,
  isWhitelistedImage,
  isWhitelistedVideo,
  makeGetTypeLabel
} from './editorHelpers';
import {
  renderWordCloudChart,
  renderMapChart,
  disposeChartInstance as disposeAnyChartInstance
} from '@/utils/biChartRenderers'; //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR（编辑器画布补词云/地图渲染）
//@AI-GEN:2026-11-10 [NEW] by [GLM] ZR（跨面板联动过滤器统一存取：修复写入裸数组/消费方按对象解构导致联动从未生效）
import { savePendingLinkageFilters, takePendingLinkageFilters, chartHasDimField } from '@/utils/biLinkageFilter';
import { hasPermission, ensurePermission } from '@/utils/permission';

const route = useRoute();
const router = useRouter();

const panelId = computed(() => route.params.id);
const panelName = ref('未命名大屏');
const panelStatus = ref('draft');
const saving = ref(false);
const loadingData = ref(false);
const rightTab = ref('data');

// 拖拽状态：图表卡片使用 Pointer Events 自由定位；原生拖放仅用于从左侧添加新图表
const canvasDragOver = ref(false);
const dragPaletteType = ref(null);
const canvasAreaElement = ref(null);
const canvasGridElement = ref(null);
const canvasAreaWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1920);
const previewCanvasElement = ref(null);
const previewCanvasWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1920);
let canvasAreaResizeObserver = null;
let previewResizeObserver = null;
let chartBodyResizeObserver = null;
let activeLayoutPointer = null;

// 图表类型定义 - 13 种
// ──AI-GEN:2026-10-15 [NEW] by [GLM] ZR（组件库：搜索/分组/静态组件）──
const componentSearch = ref('');

const toggleGroup = name => {
  const idx = expandedGroups.value.indexOf(name);
  if (idx >= 0) expandedGroups.value.splice(idx, 1);
  else expandedGroups.value.push(name);
};
const expandedGroups = ref([]); // 记录已收起的「分类:分组」键；未记录的分组默认展开

// ──AI-GEN:2026-11-09 [MOD] by [GLM] ZR（组件库按产品文档重构：图标分类栏 7 分类，替代原 chartTypesAll+媒体/功能写死模板；type 值不变，存量看板零影响）──
const activePaletteCategory = ref('chart');
const paletteCategories = [
  {
    key: 'chart',
    label: '图表',
    icon: 'DataAnalysis',
    groups: [
      {
        title: '柱状图',
        items: [
          { type: 'bar', label: '柱状图', icon: 'DataLine' },
          { type: 'bar-horizontal', label: '柱状图-横向', icon: 'Histogram' }
        ]
      },
      {
        title: '折线图',
        items: [
          { type: 'line', label: '折线图', icon: 'TrendCharts' },
          { type: 'area', label: '折线面积图', icon: 'TrendCharts' }
        ]
      },
      {
        title: '饼图',
        items: [
          { type: 'pie', label: '饼图', icon: 'PieChart' },
          { type: 'pie-donut', label: '环形饼图', icon: 'PieChart' },
          { type: 'pie-rose', label: '玫瑰图', icon: 'PieChart' }
        ]
      },
      { title: '散点图', items: [{ type: 'scatter', label: '散点图', icon: 'ScaleToOriginal' }] },
      { title: '漏斗图', items: [{ type: 'funnel', label: '漏斗图', icon: 'Filter' }] }
    ]
  },
  {
    key: 'text',
    label: '文本',
    icon: 'Document',
    groups: [
      {
        title: '',
        items: [
          { type: 'text', label: '文字', icon: 'EditPen', channel: 'component' },
          { type: 'wordcloud', label: '词云', icon: 'Cloudy' }
        ]
      }
    ]
  },
  {
    key: 'media',
    label: '媒体',
    icon: 'Picture',
    groups: [
      {
        title: '',
        items: [
          { type: 'image', label: '图片', icon: 'Picture', channel: 'component' },
          { type: 'video', label: '视频', icon: 'VideoPlay', channel: 'component' }
        ]
      }
    ]
  },
  {
    key: 'form',
    label: '表单',
    icon: 'Grid',
    groups: [{ title: '', items: [{ type: 'table-normal', label: '列表组件', icon: 'Grid' }] }]
  },
  {
    key: 'map',
    label: '地图',
    icon: 'Location',
    groups: [{ title: '', items: [{ type: 'map', label: '地图', icon: 'Location' }] }]
  },
  {
    key: 'indicator',
    label: '指标',
    icon: 'Odometer',
    groups: [
      {
        title: '',
        items: [
          { type: 'gauge', label: '表盘', icon: 'Odometer' },
          { type: 'radar', label: '雷达图', icon: 'Aim' },
          { type: 'label', label: '指标卡', icon: 'Postcard' }
        ]
      }
    ]
  },
  {
    key: 'widget',
    label: '小组件',
    icon: 'Box',
    groups: [
      {
        title: '',
        items: [
          { type: 'button', label: '按钮', icon: 'Pointer', channel: 'component' },
          { type: 'terminal-overview', label: '终端组件', icon: 'Monitor', channel: 'component' },
          { type: 'mcu-overview', label: 'MCU组件', icon: 'Cpu', channel: 'component' },
          { type: 'meeting-overview', label: '会议组件', icon: 'VideoCamera', channel: 'component' },
          { type: 'room-overview', label: '会议室组件', icon: 'OfficeBuilding', channel: 'component' }
        ]
      },
      //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR（过滤组件回归组件库：抽入小组件分类；渲染/事件链复用 FilterFormBlocks，10-22 下架的三个类型恢复入口）
      {
        title: '过滤组件',
        items: [
          { type: 'filter-select', label: '下拉查询', icon: 'Filter', channel: 'component' },
          { type: 'filter-daterange', label: '日期范围', icon: 'Calendar', channel: 'component' },
          { type: 'filter-drill', label: '数据钻取', icon: 'ZoomIn', channel: 'component' }
        ]
      }
    ]
  },
  // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器分类（复合数据视图：页签内组合多个图表）
  {
    key: 'container',
    label: '容器',
    icon: 'Files',
    groups: [{ title: '', items: [{ type: 'tab', label: 'Tab容器', icon: 'Files', channel: 'component' }] }]
  }
];
const activeCategory = computed(
  () => paletteCategories.find(c => c.key === activePaletteCategory.value) || paletteCategories[0]
);
const activePaletteGroups = computed(() => {
  const kw = componentSearch.value.trim().toLowerCase();
  const groups = activeCategory.value.groups;
  if (!kw) return groups;
  return groups
    .map(g => ({
      ...g,
      items: g.items.filter(i => i.label.toLowerCase().includes(kw) || i.type.toLowerCase().includes(kw))
    }))
    .filter(g => g.items.length > 0);
});
const groupCollapsed = (catKey, group) => expandedGroups.value.includes(catKey + ':' + (group.title || '__all__'));
const onPaletteItemDragStart = (event, item) => {
  if (item.channel === 'component') onComponentDragStart(event, item.type);
  else onPaletteDragStart(event, item);
};
// 画布静态组件（panelData 中的 text/image/button）
const panelComponents = ref([]);
const activeComponentIdx = ref(null);
const deletedChartIds = ref([]); //@AI-GEN:2026-11-09 [NEW] by [GLM] ZR 待删除图表 ID 跟踪（保存时一并在事务内删除）
// Native drag payloads may omit custom MIME types in some browsers; keep an editor-state fallback.
const dragComponentType = ref(null);
const activeComponent = computed(() =>
  activeComponentIdx.value === null ? null : panelComponents.value[activeComponentIdx.value]
);
// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器激活页签映射 {componentId: tabKey}（画布/预览共用）
const tabActiveMap = reactive({});

//@AI-GEN:2026-11-10 [NEW] by [GLM] ZR（过滤组件属性面板：按绑定数据集懒加载字段选项，checked!=0 与过滤管理弹窗口径一致）
const compFieldOptions = reactive({});
const loadCompFieldOptions = async datasetId => {
  if (!datasetId || compFieldOptions[datasetId]) return;
  try {
    const res = await getDatasetFields(datasetId);
    compFieldOptions[datasetId] = (res.data || []).filter(f => f.checked !== 0);
  } catch (e) {
    compFieldOptions[datasetId] = [];
    console.error('[Editor] 过滤组件绑定字段加载失败', e);
  }
};
watch(
  () => [activeComponent.value?.type, activeComponent.value?.props?.datasetId],
  ([type, dsId]) => {
    if (String(type || '').startsWith('filter-') && dsId) loadCompFieldOptions(dsId);
  }
);

const COMPONENT_DEFAULTS = {
  // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器默认：两个页签 + 基础样式（样式参数在右侧「页签设置」调整）
  tab: () => ({
    type: 'tab',
    name: 'Tab容器',
    props: {
      tabs: [
        { key: 't1', label: '页签1' },
        { key: 't2', label: '页签2' }
      ],
      defaultTab: 't1',
      style: {
        bgColor: 'rgba(28, 42, 68, 0.55)',
        borderColor: 'rgba(120, 160, 220, 0.35)',
        borderRadius: 6,
        tabBarBg: 'transparent',
        tabColor: '#9fb3c8',
        tabActiveColor: '#16a34a',
        tabFontSize: 13
      }
    }
  }),
  text: () => ({
    type: 'text',
    name: '文字组件',
    props: {
      content: '双击右侧属性面板编辑文字内容',
      fontSize: 24,
      color: '#ffffff',
      bold: false,
      italic: false,
      underline: false,
      lineHeight: 1.5,
      align: 'center',
      vertical: false,
      linkEnabled: false,
      linkUrl: '',
      linkTarget: '_blank'
    }
  }),
  image: () => ({
    type: 'image',
    name: '图片组件',
    props: {
      src: '',
      fit: 'cover',
      align: 'center',
      radius: 0,
      opacity: 100
    }
  }),
  button: () => ({
    type: 'button',
    name: '按钮组件',
    props: {
      text: '按钮',
      bgColor: '#16a34a',
      color: '#ffffff',
      fontSize: 16,
      radius: 6,
      event: 'link',
      linkUrl: '',
      linkTarget: '_blank'
    }
  }),
  'terminal-overview': () => ({
    type: 'terminal-overview',
    name: '终端组件',
    props: {
      title: '终端概览',
      datasetId: String(datasets.value.find(ds => String(ds.name || '').trim() === '终端信息')?.id || '')
    }
  }),
  'mcu-overview': () => ({
    type: 'mcu-overview',
    name: 'MCU组件',
    props: {
      title: 'MCU概览',
      datasetId: String(datasets.value.find(ds => String(ds.name || '').trim() === 'MCU信息')?.id || '')
    }
  }),
  'meeting-overview': () => ({
    type: 'meeting-overview',
    name: '会议组件',
    props: {
      title: '会议概览',
      limit: 100000,
      datasetId: String(datasets.value.find(ds => String(ds.name || '').trim() === '会议概览')?.id || '')
    }
  }),
  'room-overview': () => ({
    type: 'room-overview',
    name: '会议室组件',
    props: {
      title: '会议室概览',
      datasetId: String(datasets.value.find(ds => String(ds.name || '').trim() === '会议室信息')?.id || '')
    }
  }),
  //@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（媒体类：视频；表单类：下拉查询/日期范围/数据钻取）
  video: () => ({
    type: 'video',
    name: '视频组件',
    props: {
      sourceType: 'url',
      url: '',
      autoplay: false,
      muted: true,
      loop: false,
      controls: true,
      poster: ''
    }
  }),
  //@AI-GEN:2026-10-22 [MOD] by [GLM] ZR（移除下拉查询/日期范围/数据钻取三组件：组件库已下架；渲染分支保留兼容存量看板）
  //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR（过滤组件回归：恢复三组件默认 props，入口收进小组件-过滤组件分组）
  'filter-select': () => ({
    type: 'filter-select',
    name: '下拉查询',
    props: {
      label: '下拉查询',
      datasetId: '',
      fieldName: '',
      optionsMode: 'manual',
      options: [{ label: '选项一', value: '选项一' }],
      multiple: false
    }
  }),
  'filter-daterange': () => ({
    type: 'filter-daterange',
    name: '日期范围',
    props: {
      label: '日期范围',
      datasetId: '',
      fieldName: ''
    }
  }),
  'filter-drill': () => ({
    type: 'filter-drill',
    name: '数据钻取',
    props: {
      label: '数据钻取',
      targetChartId: ''
    }
  })
};

const getOccupiedCanvasLayouts = (excludeComponent = null) => [
  ...charts.value.map((chart, index) => getChartLayout(chart, index)),
  ...panelComponents.value
    .filter(comp => comp !== excludeComponent)
    .map(comp => ({
      x: Number(comp.layout?.x) || 0,
      y: Number(comp.layout?.y) || 0,
      width: Number(comp.layout?.width) || 300,
      height: Number(comp.layout?.height) || 100
    }))
];

const placeComponentWithoutOverlap = (layout, occupied = getOccupiedCanvasLayouts()) => {
  const candidate = { ...layout };
  while (occupied.some(item => componentOverlaps(candidate, item))) {
    candidate.y += candidate.height + 20;
  }
  return candidate;
};

// 组件与图表共用一次布局重排：拖动项留在指针位置，其余相撞项向下避让。
const resolveCanvasLayoutCollisions = (preferredComponent, preferredLayout, initialLayouts) => {
  const entries = [
    ...charts.value.map((chart, index) => ({
      kind: 'chart',
      ref: chart,
      key: `chart:${chart.id}`,
      index,
      layout: { ...(initialLayouts[`chart:${chart.id}`] || getChartLayout(chart, index)) }
    })),
    ...panelComponents.value.map((comp, index) => ({
      kind: 'component',
      ref: comp,
      key: `component:${comp.componentId || index}`,
      index,
      layout: { ...(initialLayouts[`component:${comp.componentId || index}`] || comp.layout) }
    }))
  ];
  const preferred = entries.find(entry => entry.kind === 'component' && entry.ref === preferredComponent);
  if (!preferred) return;
  preferred.layout = { ...preferred.layout, ...preferredLayout };
  const placed = [preferred.layout];
  entries
    .filter(entry => entry !== preferred)
    .sort((a, b) => a.layout.y - b.layout.y || a.layout.x - b.layout.x || a.index - b.index)
    .forEach(entry => {
      entry.layout = placeChartWithoutOverlap(entry.layout, placed);
      placed.push(entry.layout);
    });
  entries.forEach(entry => {
    if (entry.kind === 'chart') entry.ref._layout = entry.layout;
    else entry.ref.layout = entry.layout;
  });
  fitCanvasToCharts();
};

const resolveChartsAgainstComponents = () => {
  // @AI-GEN:2026-11-12 [MOD] by [GLM] ZR Tab 容器：容器壳不作为障碍物；容器内图表存相对坐标，
  // 不得参与绝对域重排（否则会被推出容器并污染相对坐标）
  const componentLayouts = panelComponents.value
    .filter(comp => comp.type !== 'tab')
    .map(comp => ({
      x: Number(comp.layout?.x) || 0,
      y: Number(comp.layout?.y) || 0,
      width: Number(comp.layout?.width) || 300,
      height: Number(comp.layout?.height) || 100
    }));
  const placed = [...componentLayouts];
  charts.value.forEach((chart, index) => {
    if (chart._layout && chart._layout.containerId) return;
    chart._layout = placeChartWithoutOverlap(getChartLayout(chart, index), placed);
    placed.push(chart._layout);
  });
  fitCanvasToCharts();
};

const getComponentDropLayout = (event, width = 300, height = 100) => {
  const bounds = canvasGridElement.value?.getBoundingClientRect();
  if (!event || !bounds) return placeComponentWithoutOverlap({ x: 24, y: 24, width, height });
  const scale = editorCanvasScale.value;
  return {
    x: Math.max(0, (event.clientX - bounds.left) / scale - width / 2),
    y: Math.max(0, (event.clientY - bounds.top) / scale - height / 2),
    width,
    height
  };
};

const addComponent = (type, dropEvent = null) => {
  const factory = COMPONENT_DEFAULTS[type];
  if (!factory) return;
  const comp = {
    ...factory(),
    componentId: `comp-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
  };
  const initialLayouts = Object.fromEntries([
    ...charts.value.map((chart, index) => [`chart:${chart.id}`, { ...getChartLayout(chart, index) }]),
    ...panelComponents.value.map((item, index) => [`component:${item.componentId || index}`, { ...item.layout }])
  ]);
  const defaultSize =
    type === 'terminal-overview' || type === 'mcu-overview' || type === 'meeting-overview' || type === 'room-overview'
      ? { width: 760, height: 480 }
      : { width: 300, height: 100 };
  // @AI-GEN:2026-11-18 [FIX] by [GLM] ZR 组件拖入同样先避让现有图表/组件（原落点直接压在原卡片上）
  comp.layout = placeComponentWithoutOverlap(
    getComponentDropLayout(dropEvent, defaultSize.width, defaultSize.height),
    getOccupiedCanvasLayouts(comp)
  );
  panelComponents.value.push(comp);
  // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器初始化激活页签
  if (type === 'tab') tabActiveMap[comp.componentId] = comp.props.defaultTab;
  resolveCanvasLayoutCollisions(comp, {}, initialLayouts);
  // Final chart pass uses the persisted component rectangles as hard obstacles.
  // This guarantees the first drop cannot leave a chart underneath the new component.
  resolveChartsAgainstComponents();
  activeComponentIdx.value = panelComponents.value.length - 1;
  activeChartId.value = null;
  ElMessage.success(`已添加${comp.name}`);
};

const onComponentDragStart = (ev, type) => {
  dragComponentType.value = type;
  ev.dataTransfer.effectAllowed = 'copy';
  // Keep the custom key for existing clients and add a standard text/plain fallback.
  ev.dataTransfer.setData('component-type', type);
  ev.dataTransfer.setData('text/plain', `bi-component:${type}`);
};

const getDroppedComponentType = event => {
  const customType = event.dataTransfer?.getData('component-type');
  if (COMPONENT_DEFAULTS[customType]) return customType;
  const plainText = event.dataTransfer?.getData('text/plain') || '';
  const plainType = plainText.startsWith('bi-component:') ? plainText.slice('bi-component:'.length) : '';
  if (COMPONENT_DEFAULTS[plainType]) return plainType;
  return COMPONENT_DEFAULTS[dragComponentType.value] ? dragComponentType.value : null;
};

const onComponentDragEnd = () => {
  dragComponentType.value = null;
};

// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器页签管理辅助
const addTab = comp => {
  const tabs = (comp.props.tabs = comp.props.tabs || []);
  const key = `t${Date.now().toString(36)}`;
  tabs.push({ key, label: `页签${tabs.length + 1}` });
  if (!comp.props.defaultTab) comp.props.defaultTab = key;
  if (!tabActiveMap[comp.componentId]) tabActiveMap[comp.componentId] = comp.props.defaultTab || key;
};
const removeTab = (comp, index) => {
  const tabs = comp.props.tabs || [];
  if (tabs.length <= 1) return;
  const removed = tabs[index];
  tabs.splice(index, 1);
  // 该页签内的图表一并移除（本地标记，保存时删除）
  const children = charts.value.filter(
    chart => chart._layout && chart._layout.containerId === comp.componentId && chart._layout.tabKey === removed.key
  );
  for (const chart of children) {
    if (chart.id != null) deletedChartIds.value.push(String(chart.id));
    disposeChartInstance(chart.id);
  }
  charts.value = charts.value.filter(
    chart => !(chart._layout && chart._layout.containerId === comp.componentId && chart._layout.tabKey === removed.key)
  );
  if (comp.props.defaultTab === removed.key) comp.props.defaultTab = tabs[0]?.key || '';
  if (tabActiveMap[comp.componentId] === removed.key)
    tabActiveMap[comp.componentId] = comp.props.defaultTab || tabs[0]?.key || '';
};
const moveTab = (comp, index, delta) => {
  const tabs = comp.props.tabs || [];
  const target = index + delta;
  if (target < 0 || target >= tabs.length) return;
  const [moved] = tabs.splice(index, 1);
  tabs.splice(target, 0, moved);
};
const tabLabelOf = chart => {
  const containerId = chart && chart._layout && chart._layout.containerId;
  if (!containerId) return '';
  const comp = panelComponents.value.find(c => c.componentId === containerId);
  const tabs = (comp && comp.props && comp.props.tabs) || [];
  return tabs.find(tb => tb.key === chart._layout.tabKey)?.label || chart._layout.tabKey || '';
};
const detachChartFromTab = chart => {
  if (!chart._layout) return;
  // 移出容器：相对坐标 + 容器偏移折算回画布绝对坐标
  const abs = getChartLayout(chart);
  chart._layout = { x: abs.x, y: abs.y, width: abs.width, height: abs.height };
  activeChartId.value = chart.id;
  ElMessage.success('已移出容器');
};

const removeComponent = idx => {
  const comp = panelComponents.value[idx];
  // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器：删除时连带移除其内图表（本地标记，保存时一并删除）
  if (comp && comp.type === 'tab') {
    const children = charts.value.filter(chart => chart._layout && chart._layout.containerId === comp.componentId);
    if (children.length > 0) {
      for (const chart of children) {
        if (chart.id != null) deletedChartIds.value.push(String(chart.id));
        disposeChartInstance(chart.id);
      }
      charts.value = charts.value.filter(chart => !(chart._layout && chart._layout.containerId === comp.componentId));
    }
    delete tabActiveMap[comp.componentId];
  }
  panelComponents.value.splice(idx, 1);
  if (activeComponentIdx.value === idx) activeComponentIdx.value = null;
  else if (activeComponentIdx.value > idx) activeComponentIdx.value--;
};

//@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（对齐吸附：与其他组件/图表边界对齐，阈值 4 画布像素）
const SNAP_THRESHOLD = 4;
//@AI-GEN:2026-11-10 [NEW] by [GLM] ZR（网格步长：与画布网格背景 --grid-size 同源，开启网格时拖动吸附到网格线）
const GRID_SIZE = 40;
const alignLines = reactive({ vc: false, hc: false });
const alignLinePos = reactive({ vc: 0, hc: 0 });

//@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（吸附目标排除改按统一 key：chart:<id> / component:<componentId|index>；图表拖动接入吸附后必须能排除自身图表）
const collectSnapTargets = excludeKey => {
  const boxes = [];
  charts.value.forEach((chart, index) => {
    if (excludeKey === `chart:${chart.id}`) return;
    const l = getChartLayout(chart, index);
    if (l) boxes.push(l);
  });
  panelComponents.value.forEach((item, index) => {
    if (excludeKey === `component:${item.componentId || index}`) return;
    boxes.push(item.layout || {});
  });
  return boxes.map(b => ({
    left: Number(b.x) || 0,
    right: (Number(b.x) || 0) + (Number(b.width) || 0),
    vCenter: (Number(b.x) || 0) + (Number(b.width) || 0) / 2,
    top: Number(b.y) || 0,
    bottom: (Number(b.y) || 0) + (Number(b.height) || 0),
    hCenter: (Number(b.y) || 0) + (Number(b.height) || 0) / 2
  }));
};

const snapPosition = (comp, pos, boxes) => {
  const w = comp.layout?.width ?? 300;
  const h = comp.layout?.height ?? 100;
  alignLines.vc = false;
  alignLines.hc = false;
  if (!globalStyle.snapEnabled) return pos;
  const threshold = SNAP_THRESHOLD;
  //@AI-GEN:2026-11-10 [FIX] by [GLM] ZR（吸附修正量改为"位移"语义：snap = pos + (rv - v)。
  //  原实现 snap = rv，仅左边缘匹配时正确；中心/右边缘匹配或同宽卡片三参考线平局时，
  //  会把被拖组件左边缘直接搬到目标参考线上（实测右边缘平局胜出后 x 从 604 错跳到 1164））
  const myV = [
    [pos.x, 'l'],
    [pos.x + w / 2, 'c'],
    [pos.x + w, 'r']
  ];
  const myH = [
    [pos.y, 't'],
    [pos.y + h / 2, 'c'],
    [pos.y + h, 'b']
  ];
  let bestV = { diff: threshold, snap: null, line: null };
  let bestH = { diff: threshold, snap: null, line: null };
  boxes.forEach(b => {
    const vRefs = [
      [b.left, 'l'],
      [b.vCenter, 'c'],
      [b.right, 'r']
    ];
    const hRefs = [
      [b.top, 't'],
      [b.hCenter, 'c'],
      [b.bottom, 'b']
    ];
    myV.forEach(([v]) =>
      vRefs.forEach(([rv]) => {
        const d = Math.abs(v - rv);
        if (d <= bestV.diff) bestV = { diff: d, snap: pos.x + (rv - v), line: rv };
      })
    );
    myH.forEach(([h]) =>
      hRefs.forEach(([rh]) => {
        const d = Math.abs(h - rh);
        if (d <= bestH.diff) bestH = { diff: d, snap: pos.y + (rh - h), line: rh };
      })
    );
  });
  const out = { ...pos };
  if (bestV.snap != null) {
    out.x = bestV.snap;
    alignLines.vc = true;
    alignLinePos.vc = bestV.line;
  }
  if (bestH.snap != null) {
    out.y = bestH.snap;
    alignLines.hc = true;
    alignLinePos.hc = bestH.line;
  }
  // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题18）网格吸附与网格显示解耦：snapEnabled 单独控制网格取整吸附，
  // showGrid 只控制网格背景显示——原条件 showGrid && snapEnabled 导致"不开网格就没有吸附"
  if (globalStyle.snapEnabled) {
    out.x = Math.round(out.x / GRID_SIZE) * GRID_SIZE;
    out.y = Math.round(out.y / GRID_SIZE) * GRID_SIZE;
  }
  return out;
};

// @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题18）布局网格取整（x/y/w/h 均按 GRID_SIZE）：
// 与 snapPosition 解耦后的网格吸附同一口径，供缩放结束与新图表拖入复用；mins 防取整后低于最小尺寸
const snapLayoutToGrid = (layout, mins = {}) => {
  if (!globalStyle.snapEnabled || !layout) return layout;
  const round = v => Math.round(v / GRID_SIZE) * GRID_SIZE;
  const next = {
    ...layout,
    x: Math.max(0, round(Number(layout.x) || 0)),
    y: Math.max(0, round(Number(layout.y) || 0)),
    width: Math.max(mins.width || 1, round(Number(layout.width) || 0)),
    height: Math.max(mins.height || 1, round(Number(layout.height) || 0))
  };
  return next;
};

//@AI-GEN:2026-10-15 [NEW] by [GLM] ZR（组件移动/缩放/图片上传）
const startComponentMove = (ev, comp) => {
  if (ev.button !== 0 || ev.target.closest('button, .el-button, a, input')) return;
  ev.preventDefault();
  const startX = ev.clientX;
  const startY = ev.clientY;
  const scale = editorCanvasScale.value;
  const origin = { x: comp.layout?.x ?? 24, y: comp.layout?.y ?? 24 };
  const initialLayouts = Object.fromEntries([
    ...charts.value.map((chart, index) => [`chart:${chart.id}`, { ...getChartLayout(chart, index) }]),
    ...panelComponents.value.map((item, index) => [`component:${item.componentId || index}`, { ...item.layout }])
  ]);
  //@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（组件拖动吸附目标改按统一 key 排除自身，无 componentId 的组件按索引兜底）
  const snapBoxes = collectSnapTargets(`component:${comp.componentId ?? panelComponents.value.indexOf(comp)}`);
  const onMove = e => {
    let requested = {
      x: Math.max(0, origin.x + (e.clientX - startX) / scale),
      y: Math.max(0, origin.y + (e.clientY - startY) / scale)
    };
    //@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（吸附对齐）
    requested = snapPosition(comp, requested, snapBoxes);
    resolveCanvasLayoutCollisions(comp, requested, initialLayouts);
  };
  const onUp = () => {
    window.removeEventListener('pointermove', onMove);
    window.removeEventListener('pointerup', onUp);
    window.removeEventListener('pointercancel', onUp);
    alignLines.vc = false;
    alignLines.hc = false;
  };
  window.addEventListener('pointermove', onMove);
  window.addEventListener('pointerup', onUp);
  window.addEventListener('pointercancel', onUp);
};

const startComponentResize = (ev, comp, dir) => {
  const startX = ev.clientX;
  const startY = ev.clientY;
  const scale = editorCanvasScale.value;
  const origin = { w: comp.layout?.width ?? 300, h: comp.layout?.height ?? 100 };
  const onMove = e => {
    const patch = {};
    if (dir === 'x' || dir === 'xy') patch.width = Math.max(40, origin.w + (e.clientX - startX) / scale);
    if (dir === 'y' || dir === 'xy') patch.height = Math.max(24, origin.h + (e.clientY - startY) / scale);
    comp.layout = placeComponentWithoutOverlap({ ...comp.layout, ...patch }, getOccupiedCanvasLayouts(comp));
    fitCanvasToCharts();
  };
  const onUp = () => {
    window.removeEventListener('pointermove', onMove);
    window.removeEventListener('pointerup', onUp);
    // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题18）组件缩放结束接入网格取整吸附（宽高按 GRID_SIZE 取整，最小尺寸保底）
    comp.layout = snapLayoutToGrid(comp.layout, { width: 40, height: 24 });
  };
  window.addEventListener('pointermove', onMove);
  window.addEventListener('pointerup', onUp);
};

//@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（组件旋转：手柄 atan2 计算角度，属性面板同步）
const startComponentRotate = (ev, comp) => {
  const scale = editorCanvasScale.value;
  const w = comp.layout?.width ?? 300;
  const h = comp.layout?.height ?? 100;
  // 组件中心（画布坐标）
  const centerX = (comp.layout?.x ?? 24) + w / 2;
  const centerY = (comp.layout?.y ?? 24) + h / 2;
  // 指针位置换算到画布坐标系
  const canvasEl = canvasGridElement.value;
  const bounds = canvasEl ? canvasEl.getBoundingClientRect() : { left: 0, top: 0 };
  const toCanvas = e => ({ x: (e.clientX - bounds.left) / scale, y: (e.clientY - bounds.top) / scale });
  const start = toCanvas(ev);
  const startAngle = (Math.atan2(start.y - centerY, start.x - centerX) * 180) / Math.PI;
  const originRotation = comp.layout?.rotation || 0;
  const onMove = e => {
    const cur = toCanvas(e);
    const angle = (Math.atan2(cur.y - centerY, cur.x - centerX) * 180) / Math.PI;
    let next = Math.round(originRotation + (angle - startAngle));
    next = ((next % 360) + 360) % 360;
    comp.layout = { ...comp.layout, rotation: next };
  };
  const onUp = () => {
    window.removeEventListener('pointermove', onMove);
    window.removeEventListener('pointerup', onUp);
  };
  window.addEventListener('pointermove', onMove);
  window.addEventListener('pointerup', onUp);
};

//@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（视频上传：白名单校验 + dataURL 存入组件 props，上限 100MB）
const handleComponentVideoUpload = ev => {
  const file = ev.target.files && ev.target.files[0];
  if (!file || !activeComponent.value) return;
  if (!isWhitelistedVideo(file)) {
    ElMessage.warning('仅支持 mp4/webm/ogg 视频文件');
    ev.target.value = '';
    return;
  }
  if (file.size > 100 * 1024 * 1024) {
    ElMessage.warning('视频文件不能超过 100MB');
    ev.target.value = '';
    return;
  }
  const reader = new FileReader();
  reader.onload = () => {
    activeComponent.value.props.url = String(reader.result || '');
    ElMessage.success('视频已载入，保存看板后生效');
  };
  reader.onerror = () => ElMessage.error('视频读取失败');
  reader.readAsDataURL(file);
};

const handleComponentImageUpload = async ev => {
  const file = ev.target.files && ev.target.files[0];
  if (!file || !activeComponent.value) return;
  if (!isWhitelistedImage(file)) {
    ElMessage.warning('仅支持 png/jpg/jpeg/gif/bmp/webp/ico 图片');
    ev.target.value = '';
    return;
  }
  try {
    const dataUrl = await readImageFile(file);
    const { dataUrl: finalUrl, compressed } = await compressImageForDashboard(file, dataUrl);
    activeComponent.value.props.src = finalUrl;
    ElMessage.success(compressed ? '大图已自动压缩（最长边 1920px）' : '图片已载入');
  } catch (e) {
    ElMessage.error(e?.message || '图片读取失败');
  }
  ev.target.value = '';
};

const handleBackgroundImageUpload = async uploadFile => {
  const file = uploadFile?.raw;
  if (!file) return;
  if (!isWhitelistedImage(file)) {
    ElMessage.warning('背景图仅支持 png/jpg/jpeg/gif/bmp/webp/ico');
    return;
  }
  try {
    const dataUrl = await readImageFile(file);
    const { dataUrl: finalUrl, compressed } = await compressImageForDashboard(file, dataUrl);
    globalStyle.backgroundImage = finalUrl;
    ElMessage.success(
      compressed ? '背景图已自动压缩（最长边 1920px），保存看板后生效' : '背景图片已载入，保存看板后生效'
    );
  } catch (e) {
    ElMessage.error(e?.message || '背景图片读取失败');
  }
};

// 指标卡背景图片上传（白名单 + 2MB 限制，存入图表 customAttr）
const handleLabelBgUpload = async uploadFile => {
  const file = uploadFile?.raw;
  if (!file) return;
  if (!isWhitelistedImage(file)) {
    ElMessage.warning('背景图仅支持 png/jpg/jpeg/gif/bmp/webp/ico');
    return;
  }
  try {
    const dataUrl = await readImageFile(file);
    const { dataUrl: finalUrl, compressed } = await compressImageForDashboard(file, dataUrl);
    setCustomAttr('bgImage', finalUrl);
    onStyleChange();
    ElMessage.success(compressed ? '背景图已自动压缩（最长边 1920px）' : '背景图片已载入');
  } catch (e) {
    ElMessage.error(e?.message || '背景图片读取失败');
  }
};

const selectComponent = idx => {
  activeComponentIdx.value = idx;
  activeChartId.value = null;
};

// AI-GEN:2026-11-09 [MOD] by [GLM] ZR 图表类型清单并入 paletteCategories（按图改名：柱状图-横向/折线面积图/环形饼图/表盘），getTypeLabel 改用扁平派生
const paletteItemsFlat = paletteCategories.flatMap(c => c.groups.flatMap(g => g.items));
const getTypeLabel = makeGetTypeLabel(paletteItemsFlat);

// 数据
const charts = ref([]);
const activeChartId = ref(null);
const activeChart = computed(() => charts.value.find(c => c.id === activeChartId.value));
const isTableChart = computed(() => activeChart.value?.type === 'table-normal');
const isLabelChart = computed(() => activeChart.value?.type === 'label');
const isAxisChart = computed(() => {
  if (!activeChart.value) return false;
  return ![
    'table-normal',
    'label',
    'pie',
    'pie-donut',
    'pie-rose',
    'gauge',
    'funnel',
    'radar',
    'wordcloud',
    'map'
  ].includes(activeChart.value.type);
});
const datasets = ref([]);
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（数据集选项加载绑定数据集下拉 :loading）
const datasetOptionsLoading = ref(false);
const showDatasetPicker = ref(false);
const datasetGroupTree = ref([{ id: '__all__', name: '全部数据集', children: [] }]);
const activeDatasetGroupId = ref('__all__');
const datasetPickerKeyword = ref('');
const datasetPickerTarget = ref({ type: 'chart' });
const datasetPickerSelectedId = computed(() => {
  const target = datasetPickerTarget.value;
  let id;
  if (target?.type === 'chart') id = target.chart?.tableId ?? activeChart.value?.tableId;
  else if (target?.type === 'component') id = target.component?.props?.datasetId;
  else id = target?.filter?.datasetId;
  return id == null ? '' : String(id);
});
const isDatasetPickerSelected = dataset =>
  datasetPickerSelectedId.value !== '' && datasetPickerSelectedId.value === String(dataset.id);
const currentChartDataset = computed(() =>
  datasets.value.find(ds => String(ds.id) === String(activeChart.value?.tableId))
);
const filteredPickerDatasets = computed(() => {
  const keyword = datasetPickerKeyword.value.trim().toLowerCase();
  return datasets.value.filter(
    ds =>
      (activeDatasetGroupId.value === '__all__' || String(ds.groupId ?? '') === activeDatasetGroupId.value) &&
      (!keyword ||
        String(ds.name || '')
          .toLowerCase()
          .includes(keyword))
  );
});
const availableFields = ref([]);
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（图表配置字段选择器 :loading，X/Y 轴下拉共用）
const fieldsLoading = ref(false);
const xAxisFields = ref([]);
const yAxisFields = ref([]);

// ECharts 实例管理
const chartInstances = {};
const chartRefs = {};
const previewRefs = {};
const previewInstances = {};

const setChartRef = (chartId, el) => {
  const key = String(chartId);
  if (!el) {
    if (chartRefs[key]) chartBodyResizeObserver?.unobserve(chartRefs[key]);
    delete chartRefs[key];
    return;
  }
  if (chartRefs[key] && chartRefs[key] !== el) chartBodyResizeObserver?.unobserve(chartRefs[key]);
  chartRefs[key] = el;
  el.dataset.chartId = key;
  chartBodyResizeObserver?.observe(el);
};
const setPreviewRef = (chartId, el) => {
  if (el) previewRefs[chartId] = el;
};

// 配色方案
//@AI-GEN:2026-10-22 [MOD] by [GLM] ZR（配色预设 4→10 套）

// 全局样式
const showGlobalStyle = ref(false);
const globalStyle = reactive({
  width: 1920,
  height: 1080,
  backgroundColor: '#131e3a',
  backgroundImage: '',
  theme: 'dark',
  //@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（网格显示与吸附开关）
  showGrid: false,
  snapEnabled: true
});

// 画布预设
const canvasPreset = ref('monitor-screen');
const canvasPresets = {
  'monitor-screen': { width: 1920, height: 1080, label: '大屏监控' },
  'pc-report': { width: 1920, height: 800, label: 'PC 报表' },
  ultrawide: { width: 2560, height: 1080, label: '宽屏展示' },
  mobile: { width: 375, height: 667, label: '移动端' },
  custom: { width: null, height: null, label: '自定义' }
};

const syncCanvasPresetToDimensions = () => {
  const matchingPreset = Object.entries(canvasPresets).find(
    ([key, preset]) =>
      key !== 'custom' && preset.width === Number(globalStyle.width) && preset.height === Number(globalStyle.height)
  );
  canvasPreset.value = matchingPreset?.[0] || 'custom';
};

watch(() => [globalStyle.width, globalStyle.height], syncCanvasPresetToDimensions);

const applyCanvasPreset = preset => {
  const config = canvasPresets[preset];
  if (config && config.width) {
    globalStyle.width = config.width;
    globalStyle.height = config.height;
    ElMessage.success(`已切换到 ${config.label} 预设 (${config.width}×${config.height})`);
  } else if (preset === 'custom') {
    ElMessage.info('自定义模式：请在画布样式中手动设置尺寸');
  }
};

const editorCanvasScale = computed(() => {
  const availableWidth = Math.max(1, canvasAreaWidth.value - 32);
  return Math.max(0.01, Math.min(1, availableWidth / Math.max(1, globalStyle.width)));
});

const canvasViewportStyle = computed(() => ({
  width: `${globalStyle.width * editorCanvasScale.value}px`,
  height: `${globalStyle.height * editorCanvasScale.value}px`
}));

const canvasGridStyle = computed(() => ({
  width: `${globalStyle.width}px`,
  height: `${globalStyle.height}px`,
  transform: `scale(${editorCanvasScale.value})`,
  '--inverse-canvas-scale': String(1 / editorCanvasScale.value),
  //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR（网格步长下发 CSS 变量：JS 吸附取整与网格背景视觉共用 GRID_SIZE，防错位）
  '--grid-size': `${GRID_SIZE}px`,
  backgroundColor: globalStyle.theme === 'dark' ? globalStyle.backgroundColor : '#f5f7fa',
  backgroundImage: globalStyle.backgroundImage ? `url(${JSON.stringify(globalStyle.backgroundImage)})` : 'none',
  backgroundSize: '100% auto',
  backgroundPosition: 'center',
  backgroundRepeat: 'no-repeat'
}));

const previewCanvasScale = computed(() =>
  Math.max(0.01, Math.min(1, Math.max(1, previewCanvasWidth.value - 32) / Math.max(1, globalStyle.width)))
);
const previewContentHeight = computed(() =>
  fitCanvasHeightToLayouts(
    [
      ...charts.value.map(chart => chart._layout),
      ...panelComponents.value.map(comp => ({
        y: Number(comp.layout?.y) || 0,
        height: Number(comp.layout?.height) || 100
      }))
    ],
    globalStyle.height
  )
);

const previewViewportStyle = computed(() => ({
  width: `${globalStyle.width * previewCanvasScale.value}px`,
  height: `${previewContentHeight.value * previewCanvasScale.value}px`
}));

const previewStageStyle = computed(() => ({
  width: `${globalStyle.width}px`,
  height: `${previewContentHeight.value}px`,
  transform: `scale(${previewCanvasScale.value})`,
  backgroundColor: globalStyle.theme === 'dark' ? globalStyle.backgroundColor : '#f5f7fa',
  backgroundImage: globalStyle.backgroundImage ? `url(${JSON.stringify(globalStyle.backgroundImage)})` : 'none',
  backgroundSize: '100% auto',
  backgroundPosition: 'center',
  backgroundRepeat: 'no-repeat'
}));

const chartHeaderStyle = computed(() => ({
  background: globalStyle.theme === 'dark' ? '#16243d' : '#fafafa',
  color: globalStyle.theme === 'dark' ? '#e0e0e0' : '#303133',
  borderBottomColor: globalStyle.theme === 'dark' ? '#2a3f5f' : '#ebeef5'
}));

const getChartLayout = (chart, index = 0) => {
  if (!chart._layout) {
    chart._layout = createDefaultChartLayout(index, globalStyle.width, globalStyle.height);
  }
  // @AI-GEN:2026-11-12 [MOD] by [GLM] ZR Tab 容器：返回绝对布局（容器子图表 = 容器布局 + 页签头 + 相对坐标）；
  // _layout 始终保存相对值，渲染/拖拽/碰撞全在绝对域进行
  return chartAbsoluteLayout(chart, panelComponents.value, globalStyle.width, globalStyle.height);
};

// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器内图表在当前激活页签中是否可见（非容器图表恒 true）
const isChartVisible = chart => chartVisibleInTab(chart, tabActiveMap);

const getChartCardStyle = (chart, index = 0) => {
  const layout = getChartLayout(chart, index);
  const inContainer = !!(chart._layout && chart._layout.containerId);
  // 嵌套三元提取为独立语句（Sonar S3358）
  const activeZIndex = activeChartId.value === chart.id ? 2 : 1;
  const darkBg = globalStyle.theme === 'dark' ? '#1e2d4a' : '#fff';
  return {
    position: 'absolute',
    left: `${layout.x}px`,
    top: `${layout.y}px`,
    width: `${layout.width}px`,
    height: `${layout.height}px`,
    // 嵌套三元提取为独立语句（Sonar S3358）
    zIndex: inContainer ? 3 : activeZIndex,
    background: inContainer ? 'transparent' : darkBg,
    // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR 非激活页签的容器子图表隐藏
    display: isChartVisible(chart) ? '' : 'none'
  };
};

const normalizeChartLayoutForCanvas = chart => {
  if (!chart) return;
  // @AI-GEN:2026-11-12 [FIX] by [GLM] ZR Tab 容器内图表：相对坐标不参与画布 normalize/碰撞（曾致开网格应用崩溃）
  if (chart._layout && chart._layout.containerId) return;
  const canvasHeight = Math.max(
    globalStyle.height,
    (Number(chart._layout?.y) || 0) + (Number(chart._layout?.height) || 340)
  );
  chart._layout = normalizeChartLayout(chart._layout, globalStyle.width, canvasHeight);
  const baseLayouts = Object.fromEntries(charts.value.map(item => [String(item.id), { ...getChartLayout(item) }]));
  resolveChartLayoutCollisions(charts.value, chart.id, baseLayouts);
  fitCanvasToCharts();
};

const updateCanvasAreaWidth = () => {
  if (canvasAreaElement.value) canvasAreaWidth.value = canvasAreaElement.value.clientWidth;
};

const updatePreviewCanvasWidth = () => {
  if (previewCanvasElement.value) previewCanvasWidth.value = previewCanvasElement.value.clientWidth;
};

const fitCanvasToCharts = () => {
  const layouts = [
    ...charts.value.map(chart => chart._layout),
    ...panelComponents.value.map(comp => ({
      y: Number(comp.layout?.y) || 0,
      height: Number(comp.layout?.height) || 100
    }))
  ];
  globalStyle.height = fitCanvasHeightToLayouts(layouts, globalStyle.height);
};

// 过滤条件
const filterConditions = ref([]);

// 面板过滤组件
const showFilterDialog = ref(false);
const panelFilters = ref([]);
const filterValues = reactive({});
const filterFieldOptions = reactive({});
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（过滤管理弹窗列表 v-loading + 绑定字段下拉 :loading）
const filterListLoading = ref(false);
// 过滤行「绑定字段」下拉：按数据集键展示 loading，避免所有行同转；数据集列表上的 loading 绑定已移除（只在 onMounted 加载，永不可见，OCR low）
const filterFieldLoadingDs = ref(null);
let filterFieldSeq = 0;
const savingFilters = ref(false);

// 交互配置
const interactionCollapse = ref(['linkage']);
const linkageConfigs = ref([]);
const jumpConfig = reactive({ enabled: false, type: 'url', target: '', params: '' });
const drillConfigs = ref([]);
const drillPath = ref([]); // 下钻路径追踪
const pendingLinkageFilters = ref([]); //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR 跨面板联动带入的过滤条件（loadPanel 消费 sessionStorage 后落图）

// 复制当前面板 URL
const copyCurrentUrl = async () => {
  const baseUrl = window.location.origin;
  const path = `/bi/dashboard/editor/${panelId.value}`;
  const fullUrl = `${baseUrl}${path}`;

  try {
    await copyText(fullUrl);
    ElMessage.success('链接已复制到剪贴板');
  } catch (e) {
    console.error(e);
    ElMessage.error('复制失败，请手动复制');
  }
};

// 高级配置 (V6.2)
const advancedCollapse = ref(['auxLine']);
const advancedConfig = reactive({
  auxiliaryLines: [],
  thresholds: [],
  trendLine: { enabled: false, type: 'linear', showFormula: false },
  prediction: { enabled: false, periods: 5, method: 'movingAverage' }
});

// 分享
const showShareDialog = ref(false);

// 模板
const showTemplateDialog = ref(false);
const templateName = ref('');
const savingTemplate = ref(false);

// 预览
const showPreview = ref(false);

// ═══════════════════════════════════════════
// Custom Attr helpers
// ═══════════════════════════════════════════

const parseCustomAttr = chart => {
  try {
    return chart.customAttr ? JSON.parse(chart.customAttr) : {};
  } catch {
    return {};
  }
};

const getCustomAttr = key => {
  if (!activeChart.value) return undefined;
  return parseCustomAttr(activeChart.value)[key];
};

const setCustomAttr = (key, value) => {
  if (!activeChart.value) return;
  const attrs = parseCustomAttr(activeChart.value);
  attrs[key] = value;
  activeChart.value.customAttr = JSON.stringify(attrs);
};

// ── 列表组件（table-normal）列配置/轮播读取（问题26）──────────────────────
// @AI-GEN:2026-11-11 [NEW] by [GLM] ZR：从图表 customAttr 解析，未配置返回 null（TableChart 回退默认列/不轮播）
const getChartTableColumns = chart => {
  const attrs = parseCustomAttr(chart);
  return Array.isArray(attrs.tableColumns) ? attrs.tableColumns : null;
};
const getChartTableCarousel = chart => {
  const attrs = parseCustomAttr(chart);
  return attrs.carousel && typeof attrs.carousel === 'object' ? attrs.carousel : null;
};
// @AI-GEN:2026-11-18 [NEW] by [GLM] ZR 列表组件表头配色：仅显式选过配色方案才下发色带（列级配置优先）
const chartPalette = chart => {
  const idx = parseCustomAttr(chart).colorTheme;
  return typeof idx === 'number' ? colorThemes[idx]?.colors || colorThemes[0].colors : [];
};

// ── SQL 数据集参数透传（问题44 前端）──────────────────────────────────────
// @AI-GEN:2026-11-11 [NEW] by [GLM] ZR：图表 customAttr.sqlParams（[{name,value}]）→ 请求体 params 对象；
// 未配置或全空返回 undefined（axios JSON 序列化时丢弃该键，不传 params）
const chartParams = chart => {
  let arr = null;
  try {
    arr = JSON.parse(chart.customAttr || '{}').sqlParams;
  } catch {
    arr = null;
  }
  if (!Array.isArray(arr) || !arr.length) return undefined;
  const obj = {};
  arr.forEach(p => {
    if (p && p.name && p.value !== '' && p.value != null) obj[p.name] = p.value;
  });
  return Object.keys(obj).length ? obj : undefined;
};

// 数据集定义中 editor 作用域的 SQL 参数（字段名与数据集管理页预览参数弹窗 collectEditorParams 同源：
// dataset.info JSON 的 params[].scope==='editor'，默认值取定义的 fixedValue）
// @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题44 前端）
const activeDatasetSqlParams = computed(() => {
  const ds = currentChartDataset.value;
  if (!ds || ds.type !== 'sql') return [];
  try {
    const info = typeof ds.info === 'string' ? JSON.parse(ds.info || '{}') : ds.info || {};
    return (info.params || []).filter(p => p && p.name && p.scope === 'editor');
  } catch {
    return [];
  }
});

const sqlParamValue = (name, def) => {
  const attrs = parseCustomAttr(activeChart.value || {});
  const hit = (attrs.sqlParams || []).find(p => p && p.name === name);
  return hit ? (hit.value ?? '') : (def ?? '');
};

const setSqlParam = (name, value) => {
  if (!activeChart.value) return;
  const attrs = parseCustomAttr(activeChart.value);
  const arr = Array.isArray(attrs.sqlParams) ? attrs.sqlParams.filter(p => p && p.name !== name) : [];
  if (value !== '' && value != null) arr.push({ name, value });
  setCustomAttr('sqlParams', arr);
};

// 列配置草稿：选中图表时基于 _data.fields + 已存配置构建可编辑行
// @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题26）
const tableColumnsDraft = ref([]);
const rebuildTableColumnsDraft = () => {
  const chart = activeChart.value;
  if (!chart || chart.type !== 'table-normal') {
    tableColumnsDraft.value = [];
    return;
  }
  const saved = new Map((getChartTableColumns(chart) || []).map(c => [c.name, c]));
  const fields = chart._data?.fields || [];
  tableColumnsDraft.value = fields.map(f => {
    const col = saved.get(f.name); // 无用空对象兜底改可选链（Sonar S7744）
    return {
    name: f.name,
    label: col?.label || f.label || f.name,
    width: col?.width || undefined,
    align: col?.align || 'left',
    color: col?.color || undefined,
    ...(col?.headerBg ? { headerBg: col.headerBg } : {}),
    ...(col?.headerColor ? { headerColor: col.headerColor } : {})
    };
  });
  // 已存配置中存在但当前字段列表缺失的列（数据集变更前遗留）按原样保留，避免静默丢配置
  const fieldNames = new Set(fields.map(f => f.name));
  (getChartTableColumns(chart) || []).forEach(c => {
    if (c && c.name && !fieldNames.has(c.name)) tableColumnsDraft.value.push({ ...c });
  });
};
watch(() => [activeChartId.value, activeChart.value?._data], rebuildTableColumnsDraft, { immediate: true });

// 草稿写回 customAttr.tableColumns 并重绘
// @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题26）
const saveTableColumnsDraft = () => {
  if (!activeChart.value) return;
  setCustomAttr(
    'tableColumns',
    tableColumnsDraft.value.map(c => ({ ...c }))
  );
  onStyleChange();
};

// 轮播配置读写（草稿直接映射 customAttr.carousel）
// @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题26）
const tableCarouselDraft = computed({
  get: () => {
    const c = getChartTableCarousel(activeChart.value || {});
    return { enabled: false, intervalMs: 3000, pauseOnHover: true, pageSize: 10, ...c };
  },
  set: val => {
    if (!activeChart.value) return;
    setCustomAttr('carousel', { ...val });
    onStyleChange();
  }
});
const setTableCarousel = patch => {
  tableCarouselDraft.value = { ...tableCarouselDraft.value, ...patch };
};

// ═══════════════════════════════════════════
// 初始化
// ═══════════════════════════════════════════

//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（挂载加载面板局部 loading 绑编辑器主内容容器）
const editorLoading = ref(false);

// @AI-GEN:2026-11-18 [FIX] Sonar S3776 loadPanel 认知复杂度超限：全局样式解析与图表布局恢复拆为独立函数（行为不变）
/** 解析并应用面板全局样式（自 loadPanel 拆出），解析失败按默认样式处理 */
const applyPanelGlobalStyle = panelStyle => {
  if (!panelStyle) return;
  try {
    const style = JSON.parse(panelStyle);
    if (style.width) globalStyle.width = style.width;
    if (style.height) globalStyle.height = style.height;
    if (style.backgroundColor) globalStyle.backgroundColor = style.backgroundColor;
    if (style.backgroundImage) globalStyle.backgroundImage = style.backgroundImage;
    if (style.theme) globalStyle.theme = style.theme;
    //@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（panelStyle 加载补还原网格/吸附开关：此前逐字段还原会丢弃保存过的开关状态）
    if (style.showGrid != null) globalStyle.showGrid = !!style.showGrid;
    if (style.snapEnabled != null) globalStyle.snapEnabled = !!style.snapEnabled;
  } catch {}
};

/** 恢复图表列表、组件与画布布局（自 loadPanel 拆出） */
const restoreChartsFromPanel = (panel, savedLayout) => {
  panelComponents.value = (savedLayout.components || []).map(comp => ({
    ...comp,
    layout: comp.layout || { x: 24, y: 24, width: 300, height: 100 }
  }));
  // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器激活页签初始化
  Object.assign(tabActiveMap, buildTabActiveMap(panelComponents.value));
  const chartList = panel.charts.map(c => ({
    ...c,
    resultCount: c.resultCount || 1000,
    refreshEnable: c.refreshEnable || 0,
    refreshTime: c.refreshTime || 30,
    _data: null
  }));
  const ordered = [];
  for (const id of savedLayout.order) {
    const idx = chartList.findIndex(c => String(c.id) === id);
    if (idx >= 0) ordered.push(chartList.splice(idx, 1)[0]);
  }
  charts.value = [...ordered, ...chartList];
  const placedLayouts = [];
  charts.value.forEach((chart, index) => {
    const layout = savedLayout.layouts[String(chart.id)] || savedLayout.orderedLayouts?.[index];
    // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器子图表：坐标为容器内相对值，
    // 加载时不得进入绝对域重排（placeChartWithoutOverlap 会推移/污染相对坐标）
    if (layout && layout.containerId) {
      chart._layout = normalizeChartLayout(layout, globalStyle.width, globalStyle.height);
      return;
    }
    const layoutCanvasHeight = layout
      ? Math.max(globalStyle.height, (Number(layout.y) || 0) + (Number(layout.height) || 340))
      : globalStyle.height;
    const normalizedLayout = layout
      ? normalizeChartLayout(layout, globalStyle.width, layoutCanvasHeight)
      : createDefaultChartLayout(index, globalStyle.width, globalStyle.height);
    chart._layout = placeChartWithoutOverlap(normalizedLayout, placedLayouts);
    placedLayouts.push(chart._layout);
  });
  fitCanvasToCharts();
  resolveChartsAgainstComponents();
  //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR（跨面板联动应用：命中目标字段维度的图表注入联动过滤并取数）
  applyPendingLinkageFilters();
};

const loadPanel = async () => {
  if (!panelId.value) return;
  editorLoading.value = true;
  try {
    const res = await getPanelById(panelId.value);
    const panel = res.data;
    //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 非创建者拦截：编辑器仅大屏创建者（admin）可进入，
    // 路由守卫只认权限码拦不住有码无归属的用户（如 bean2），URL 直达在此兜底
    if (panel.canEdit === false) {
      ElMessage.warning('仅驾驶舱创建者可编辑该驾驶舱');
      router.replace('/bi/dashboard');
      return false;
    }
    panelName.value = panel.name;
    panelStatus.value = panel.status;
    // 回显真实发布范围（重新发布弹窗预填用） //@AI-GEN:2026-11-09 [FIX] by [GLM] ZR
    currentPublishScope.value = panel.publishScope || 'ALL';

    //@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（跨面板联动过滤器改为加载时消费应用：原逻辑未读取直接清除，联动条件丢失）
    pendingLinkageFilters.value = takePendingLinkageFilters();

    // 解析全局样式（拆 applyPanelGlobalStyle，Sonar S3776）
    applyPanelGlobalStyle(panel.panelStyle);

    if (panel.charts) {
      const savedLayout = parsePanelLayout(panel.panelData);
      restoreChartsFromPanel(panel, savedLayout);
    }
  } catch (e) {
    console.error(e);
    ElMessage.error('加载大屏失败');
  } finally {
    editorLoading.value = false;
  }
};

const loadDatasets = async () => {
  //@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（数据集选项加载局部 loading）
  datasetOptionsLoading.value = true;
  try {
    const [dsAll, groupRes] = await Promise.all([fetchAllPages(getDatasetPage), getDatasetGroupTree()]);
    datasets.value = dsAll.records.map(ds => ({
      ...ds,
      id: String(ds.id),
      groupId: ds.groupId == null ? '' : String(ds.groupId)
    }));
    // 嵌套三元提取为独立语句（Sonar S3358）
    let groups = [];
    if (Array.isArray(groupRes?.data)) {
      groups = groupRes.data;
    } else if (Array.isArray(groupRes?.data?.data)) {
      groups = groupRes.data.data;
    }
    const normalize = nodes =>
      (Array.isArray(nodes) ? nodes : []).map(group => ({
        ...group,
        id: String(group.id),
        children: normalize(group.children)
      }));
    datasetGroupTree.value = [{ id: '__all__', name: '全部数据集', children: [] }, ...normalize(groups)];
  } catch (e) {
    console.error(e);
  } finally {
    datasetOptionsLoading.value = false;
  }
};

const openDatasetPicker = (target = null) => {
  datasetPickerTarget.value = target || { type: 'chart', chart: activeChart.value };
  activeDatasetGroupId.value = '__all__';
  datasetPickerKeyword.value = '';
  showDatasetPicker.value = true;
};
const selectDatasetGroup = group => {
  activeDatasetGroupId.value = String(group.id);
};
const getDatasetName = id => datasets.value.find(ds => String(ds.id) === String(id))?.name || '';
const choosePickerDataset = async ds => {
  const target = datasetPickerTarget.value;
  if (target?.type === 'chart') {
    const chart = target.chart || activeChart.value;
    if (!chart) {
      showDatasetPicker.value = false;
      ElMessage.warning('请先选择图表');
      return;
    }
    chart.tableId = String(ds.id);
    showDatasetPicker.value = false;
    if (activeChart.value === chart) {
      await onDatasetChange();
    } else {
      availableFields.value = [];
      xAxisFields.value = [];
      yAxisFields.value = [];
      clearTableColumnsOnDatasetChange(chart);
      await loadFields(chart.tableId);
      chart.xAxis = JSON.stringify([]);
      chart.yAxis = JSON.stringify([]);
    }
    return;
  }
  if (target?.type === 'component') {
    target.component.props.datasetId = String(ds.id);
  } else if (target?.type === 'filter') {
    target.filter.datasetId = String(ds.id);
    await onFilterDatasetChange(target.filter);
  }
  showDatasetPicker.value = false;
};
const onFilterDatasetClear = async flt => {
  flt.datasetId = '';
  await onFilterDatasetChange(flt);
};

// ═══════════════════════════════════════════
// 图表操作
// ═══════════════════════════════════════════

// @AI-GEN:2026-11-17 [NEW] by [GLM] CHB PRG-08 触发点局部 loading：
// addingChart=拖拽加图时画布局部遮罩（拖放无按钮可挂）；cloningId/exportingChartId=图表卡克隆/导出按钮转圈；
// removingFilterId=过滤管理列表行删除转圈
const addingChart = ref(false);
const cloningId = ref(null);
const exportingChartId = ref(null);
const removingFilterId = ref(null);

// ═══════════════════════════════════════════
// 拖拽功能
// ═══════════════════════════════════════════

const addChartByType = async (chartType, dropEvent = null) => {
  if (!panelId.value) return;
  //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 拖放落点无按钮可挂 loading，落点画布区域就地转圈
  addingChart.value = true;
  try {
    const res = await saveChart(panelId.value, {
      name: getTypeLabel(chartType) + ' ' + (charts.value.length + 1),
      title: '',
      type: chartType,
      render: 'echarts',
      customAttr: null,
      resultCount: 1000
    });
    const chartId = res.data;
    const baseLayouts = Object.fromEntries(charts.value.map(chart => [String(chart.id), { ...getChartLayout(chart) }]));
    const requestedLayout = dropEvent
      ? getDropLayout(dropEvent, charts.value.length)
      : createDefaultChartLayout(charts.value.length, globalStyle.width, globalStyle.height);
    // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器：拖入/添加时落点在容器内容区则归入激活页签（坐标转相对）
    const dropCenterX = requestedLayout.x + requestedLayout.width / 2;
    const dropCenterY = requestedLayout.y + requestedLayout.height / 2;
    const tabHit = findTabContainerAt(
      dropCenterX,
      dropCenterY,
      panelComponents.value,
      globalStyle.width,
      globalStyle.height,
      tabActiveMap
    );
    // @AI-GEN:2026-11-18 [FIX] by [GLM] ZR 拖入即互斥：落点压在已有卡片上时先向下找空位，
    // 不再依赖"插入后把别人挤开"（原逻辑新图表自身可与组件/图表重叠，只有画布内拖动才做冲突重排）
    const placedLayout = tabHit ? requestedLayout : placeChartWithoutOverlap(requestedLayout, getOccupiedCanvasLayouts());
    const chart = {
      id: chartId,
      name: getTypeLabel(chartType) + ' ' + charts.value.length,
      title: '',
      type: chartType,
      render: 'echarts',
      tableId: null,
      xAxis: null,
      yAxis: null,
      customAttr: null,
      customStyle: null,
      customFilter: null,
      resultCount: 1000,
      refreshEnable: 0,
      refreshTime: 30,
      _data: null,
      _layout: tabHit
        ? {
            containerId: tabHit.containerId,
            tabKey: tabHit.tabKey,
            x: Math.max(0, Math.round(tabHit.relX - requestedLayout.width / 2)),
            y: Math.max(0, Math.round(tabHit.relY - requestedLayout.height / 2)),
            width: requestedLayout.width,
            height: requestedLayout.height
          }
        : placedLayout
    };
    charts.value.push(chart);
    // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR 容器内图表：数据 Tab 即建即选；提示归属关系
    if (tabHit) {
      const tabComp = panelComponents.value.find(c => c.componentId === tabHit.containerId);
      const tabLabel =
        ((tabComp && tabComp.props && tabComp.props.tabs) || []).find(tb => tb.key === tabHit.tabKey)?.label ||
        tabHit.tabKey;
      ElMessage.success(
        `已放入容器「${tabComp?.props?.titleConfig?.text || tabComp?.name || 'Tab容器'}」· 页签「${tabLabel}」`
      );
    }
    if (dropEvent) {
      // Keep the new chart at the pointer's drop location and reflow every conflicting
      // card around it. This also repairs any legacy collision in the current layout.
      resolveChartLayoutCollisions(charts.value, chartId, baseLayouts);
    } else {
      chart._layout = placeChartWithoutOverlap(requestedLayout, Object.values(baseLayouts));
      resolveChartLayoutCollisions(charts.value, chartId, baseLayouts);
    }
    resolveChartsAgainstComponents();
    activeChartId.value = chartId;
    activeComponentIdx.value = null;
    rightTab.value = 'data';
    // 大画布上卡片布局稳定晚于 echarts 初始化，延迟 resize 校正画布尺寸，避免首屏空白渲染
    nextTick(() => {
      setTimeout(() => chartInstances[chartId]?.resize(), 350);
    });
    ElMessage.success('图表已添加');
  } catch (e) {
    console.error(e);
  } finally {
    addingChart.value = false;
  }
};

const onPaletteDragStart = (e, ct) => {
  dragPaletteType.value = ct.type;
  e.dataTransfer.effectAllowed = 'copy';
  e.dataTransfer.setData('text/plain', ct.type);
};

const getDropLayout = (event, index) => {
  const layout = createDefaultChartLayout(index, globalStyle.width, globalStyle.height);
  const bounds = canvasGridElement.value?.getBoundingClientRect();
  if (!event || !bounds) return layout;
  // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题18）拖入产出接入网格取整吸附：x/y/w/h 按 GRID_SIZE 取整（snapEnabled 控制）
  return snapLayoutToGrid(
    normalizeChartLayout(
      {
        ...layout,
        x: (event.clientX - bounds.left) / editorCanvasScale.value - layout.width / 2,
        y: (event.clientY - bounds.top) / editorCanvasScale.value - layout.height / 2
      },
      globalStyle.width,
      globalStyle.height
    ),
    { width: Math.min(240, globalStyle.width), height: Math.min(180, globalStyle.height) }
  );
};

const startLayoutPointer = (event, chart, mode, index = charts.value.indexOf(chart)) => {
  if (event.button !== 0) return;
  // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器内图表锁定位置/尺寸（P1）：拖出容器交互走属性面板「移出容器」
  if (chart._layout && chart._layout.containerId) return;
  activeChartId.value = chart.id;
  selectChart(chart);
  const layout = getChartLayout(chart, index);
  activeLayoutPointer = {
    chart,
    mode,
    pointerX: event.clientX,
    pointerY: event.clientY,
    scale: editorCanvasScale.value,
    start: { ...layout },
    startLayouts: Object.fromEntries(charts.value.map(item => [String(item.id), { ...getChartLayout(item) }])),
    //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR（图表拖动吸附：拖动起点收集一次吸附目标快照，避免 pointermove 每帧重算）
    snapBoxes: mode === 'move' ? collectSnapTargets(`chart:${chart.id}`) : null
  };
  window.addEventListener('pointermove', onLayoutPointerMove);
  window.addEventListener('pointerup', endLayoutPointer);
  window.addEventListener('pointercancel', endLayoutPointer);
};

const startCardMove = (event, chart) => {
  if (event.target.closest('button, .el-button, a, input')) return;
  event.preventDefault();
  startLayoutPointer(event, chart, 'move');
};

const startCardResize = (event, chart, mode, index) => {
  startLayoutPointer(event, chart, `resize-${mode}`, index);
};

const onLayoutPointerMove = event => {
  if (!activeLayoutPointer) return;
  const { chart, mode, pointerX, pointerY, scale, start, startLayouts, snapBoxes } = activeLayoutPointer;
  const dx = (event.clientX - pointerX) / scale;
  const dy = (event.clientY - pointerY) / scale;
  const layout = getChartLayout(chart);
  if (mode === 'move') {
    //@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（图表拖动接入 snapPosition：与其他图表/组件边缘吸附并点亮对齐辅助线，开启网格时吸附网格线）
    const requested = snapPosition(
      { layout },
      { x: Math.max(0, start.x + dx), y: Math.max(0, start.y + dy) },
      snapBoxes || []
    );
    layout.x = Math.min(Math.max(0, requested.x), Math.max(0, globalStyle.width - start.width));
    // Let the canvas grow as the user drags downward instead of clamping at its old bottom.
    layout.y = Math.max(0, requested.y);
  }
  if (mode === 'resize-x' || mode === 'resize-xy') {
    layout.width = Math.min(
      Math.max(Math.min(240, globalStyle.width), start.width + dx),
      Math.max(Math.min(240, globalStyle.width), globalStyle.width - start.x)
    );
  }
  if (mode === 'resize-y' || mode === 'resize-xy') {
    layout.height = Math.max(Math.min(180, globalStyle.height), start.height + dy);
  }

  // @AI-GEN:2026-11-18 [FIX] by [GLM] ZR 拖拽/缩放必须回写 _layout：getChartLayout 自 2026-11-12 Tab 容器改造起
  // 返回 chartAbsoluteLayout 生成的规范化副本，此前只改副本，碰撞重排随后按旧的 _layout 复原，拖动与缩放整段丢失。
  // 顶层图表绝对坐标即存储坐标，合并写回保留 containerId/tabKey 等归属字段（容器内图表已在 startLayoutPointer 锁定）。
  chart._layout = { ...chart._layout, x: layout.x, y: layout.y, width: layout.width, height: layout.height };
  // 画布需先随拖动下沿长高，否则下一步 getChartLayout 按旧画布高度规范化会把 y 夹回底边（向下拖不出画布）
  fitCanvasToCharts();

  // Reflow from the gesture's original layout on every pointer frame so collisions are
  // resolved immediately without progressively pushing charts farther on each mouse event.
  resolveChartLayoutCollisions(charts.value, chart.id, startLayouts);
  resolveChartsAgainstComponents();
};

const endLayoutPointer = () => {
  // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题18）图表缩放手势结束接入网格取整吸附：
  // 宽高（连同 x/y）按 GRID_SIZE 取整后按手势起点布局重排冲突，与 move 的吸附同口径
  if (activeLayoutPointer && String(activeLayoutPointer.mode).startsWith('resize')) {
    const chart = activeLayoutPointer.chart;
    chart._layout = snapLayoutToGrid(getChartLayout(chart), {
      width: Math.min(240, globalStyle.width),
      height: Math.min(180, globalStyle.height)
    });
    resolveChartLayoutCollisions(charts.value, chart.id, activeLayoutPointer.startLayouts);
  }
  activeLayoutPointer = null;
  //@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（图表拖动结束清空对齐辅助线，与组件拖动 onUp 行为对齐）
  alignLines.vc = false;
  alignLines.hc = false;
  window.removeEventListener('pointermove', onLayoutPointerMove);
  window.removeEventListener('pointerup', endLayoutPointer);
  window.removeEventListener('pointercancel', endLayoutPointer);
};

const onCanvasDragOver = e => {
  e.dataTransfer.dropEffect = 'copy';
};

const onCardDragOver = e => {
  e.dataTransfer.dropEffect = 'copy';
};

const onCardDrop = e => {
  e.preventDefault();
  canvasDragOver.value = false;
  const compType = getDroppedComponentType(e);
  if (compType) {
    addComponent(compType, e);
    dragComponentType.value = null;
    return;
  }
  if (dragPaletteType.value) {
    addChartByType(dragPaletteType.value, e);
    dragPaletteType.value = null;
  }
};

// S4144：画布落点处理与 onCardDrop 实现完全一致，共用同一函数（模板 .prevent 修饰差异由模板承担）
const onCanvasDrop = onCardDrop;

const normalizeAxisFieldSelections = (serializedFields, fields) => {
  let selections = [];
  try {
    const parsed = typeof serializedFields === 'string' ? JSON.parse(serializedFields || '[]') : serializedFields;
    selections = Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }

  return selections
    .map(selection => {
      let savedField = selection;
      if (typeof savedField === 'string') {
        try {
          savedField = JSON.parse(savedField);
        } catch {
          savedField = { originName: savedField, name: savedField };
        }
      }
      if (!savedField || typeof savedField !== 'object') return null;
      const field = fields.find(
        item =>
          (savedField.originName && item.originName === savedField.originName) ||
          (savedField.name && item.name === savedField.name)
      );
      if (!field) return null;
      return JSON.stringify({
        originName: field.originName,
        name: field.name,
        deType: field.deType,
        groupType: field.groupType
      });
    })
    .filter(Boolean);
};

const selectChart = async chart => {
  activeComponentIdx.value = null;
  activeChartId.value = chart.id;
  xAxisFields.value = [];
  yAxisFields.value = [];
  //@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（回读聚合方式）
  try {
    const yArr = JSON.parse(chart.yAxis || '[]');
    const y0 = yArr[0];
    const yObj = typeof y0 === 'string' ? JSON.parse(y0) : y0;
    yAxisAgg.value = yObj?.agg || 'count';
  } catch {
    yAxisAgg.value = 'count';
  }
  rightTab.value = 'data';

  // 恢复过滤条件
  if (chart.customFilter) {
    try {
      filterConditions.value = JSON.parse(chart.customFilter);
    } catch {
      filterConditions.value = [];
    }
  } else {
    filterConditions.value = [];
  }

  // 加载交互配置
  loadInteractionConfig(chart);

  // 加载高级配置
  loadAdvancedConfig(chart);

  if (chart.tableId) await loadFields(chart.tableId);
  xAxisFields.value = normalizeAxisFieldSelections(chart.xAxis, availableFields.value);
  yAxisFields.value = normalizeAxisFieldSelections(chart.yAxis, availableFields.value);
};

const removeChart = async chart => {
  try {
    await ElMessageBox.confirm(`删除图表「${chart.name}」？（保存后生效）`, '确认', { type: 'warning' });
    //@AI-GEN:2026-11-09 [FIX] by [GLM] ZR 删除改为本地标记+保存时事务内删除（原先立即调 delete API，保存失败时已删图表无法恢复）
    if (chart.id != null) {
      deletedChartIds.value.push(String(chart.id));
    }
    charts.value = charts.value.filter(c => c !== chart);
    if (activeChartId.value === chart.id) {
      const remaining = charts.value.filter(c => !c._deleted);
      activeChartId.value = remaining.length > 0 ? remaining[0].id : null;
    }
    disposeChartInstance(chart.id);
    ElMessage.success('已删除（保存后生效）');
  } catch (e) {
    if (e !== 'cancel') console.error(e);
  }
};

// AI-GEN:2026-11-09 [NEW] by [GLM] ZR 左侧列表纳入画布组件：点击选中（画布高亮+右侧属性面板），删除复用 removeComponent；
// 图表项行为不变（selectChart 加载字段/过滤/高级配置）
const leftPanelItems = computed(() => [
  ...charts.value.map(c => ({
    kind: 'chart',
    key: String(c.id ?? `new-${charts.value.indexOf(c)}`),
    id: c.id,
    name: c.name,
    chart: c
  })),
  ...panelComponents.value.map((c, idx) => ({
    kind: 'component',
    key: c.componentId || `idx-${idx}`,
    idx,
    name: c.name
  }))
]);
const selectComponentFromList = idx => {
  activeChartId.value = null;
  activeComponentIdx.value = idx;
};

// ═══════════════════════════════════════════
// 左侧列表定位：滚动画布到目标项并高亮（长画布时不再"选中了但看不到"）
// ═══════════════════════════════════════════
const focusCanvasLayout = layout => {
  const area = canvasAreaElement.value;
  const grid = canvasGridElement.value;
  if (!area || !grid || !layout) return;
  const scale = editorCanvasScale.value;
  const areaRect = area.getBoundingClientRect();
  const gridRect = grid.getBoundingClientRect();
  // 画布内容在滚动容器中的起点（gridRect 已含当前滚动偏移，加回 scrollLeft/Top 还原内容坐标）
  const contentLeft = gridRect.left - areaRect.left + area.scrollLeft;
  const contentTop = gridRect.top - areaRect.top + area.scrollTop;
  const centerX = contentLeft + ((Number(layout.x) || 0) + (Number(layout.width) || 0) / 2) * scale;
  const centerY = contentTop + ((Number(layout.y) || 0) + (Number(layout.height) || 0) / 2) * scale;
  area.scrollTo({
    left: Math.max(0, centerX - area.clientWidth / 2),
    top: Math.max(0, centerY - area.clientHeight / 2),
    behavior: 'smooth'
  });
};
const pulseCanvasItem = selector => {
  const el = canvasGridElement.value?.querySelector(selector);
  if (!el) return;
  el.classList.remove('focus-pulse');
  el.getBoundingClientRect(); // 强制 reflow 重启动画（与 void offsetWidth 等价） //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3735 去 void 操作符
  el.classList.add('focus-pulse');
  setTimeout(() => el.classList.remove('focus-pulse'), 1600);
};
const focusChartFromList = chart => {
  selectChart(chart);
  nextTick(() => {
    focusCanvasLayout(getChartLayout(chart));
    pulseCanvasItem(`[data-chart-id="${chart.id}"]`);
  });
};
const focusComponentFromList = idx => {
  selectComponentFromList(idx);
  nextTick(() => {
    const comp = panelComponents.value[idx];
    if (comp?.layout) focusCanvasLayout(comp.layout);
    pulseCanvasItem(`[data-comp-index="${idx}"]`);
  });
};

// ═══════════════════════════════════════════
// 数据集与字段
// ═══════════════════════════════════════════

const onDatasetChange = async () => {
  if (!activeChart.value) return;
  // @AI-GEN:2026-11-18 [FIX] by [GLM] ZR 切换数据集后旧列配置（列名来自旧数据集）必须清掉：
  // 否则 TableChart 继续按旧 tableColumns 渲染表头，新数据集的字段既不出现在表头也取不到值（表现为整表空白）。
  clearTableColumnsOnDatasetChange(activeChart.value);
  await loadFields(activeChart.value.tableId);
  xAxisFields.value = [];
  yAxisFields.value = [];
  onAxisChange();
};

/** 数据集变更时丢弃列表组件的列样式配置（保留 customAttr 其它节点，如轮播） */
const clearTableColumnsOnDatasetChange = chart => {
  if (!chart || chart.type !== 'table-normal') return;
  const attrs = parseCustomAttr(chart);
  if (!attrs.tableColumns) return;
  delete attrs.tableColumns;
  chart.customAttr = JSON.stringify(attrs);
  tableColumnsDraft.value = [];
};

const loadFields = async tableId => {
  if (!tableId) return;
  //@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（字段加载局部 loading 绑 X/Y 轴字段下拉）
  fieldsLoading.value = true;
  try {
    const res = await getDatasetFields(tableId);
    availableFields.value = (res.data || []).filter(f => f.checked !== 0);
  } catch (e) {
    console.error(e);
  } finally {
    fieldsLoading.value = false;
  }
};

const yAxisAgg = ref('count');
//@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（聚合方式写回 yAxis 元素 agg 并自动重查）
const onYAggChange = agg => {
  if (!activeChart.value) return;
  try {
    const arr = JSON.parse(activeChart.value.yAxis || '[]').map(item => {
      try {
        const o = typeof item === 'string' ? JSON.parse(item) : item;
        return JSON.stringify({ ...o, agg });
      } catch {
        return item;
      }
    });
    activeChart.value.yAxis = JSON.stringify(arr);
  } catch {}
  if (activeChart.value.tableId) fetchChartData();
};

const onAxisChange = () => {
  if (!activeChart.value) return;
  activeChart.value.xAxis = JSON.stringify(xAxisFields.value);
  activeChart.value.yAxis = JSON.stringify(yAxisFields.value);
  //@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（轴变化自动重查，避免改配置后画布停留旧数据的困惑）
  if (activeChart.value.tableId) fetchChartData();
};

const onStyleChange = () => {
  if (activeChart.value?._data) {
    nextTick(() => renderChart(activeChart.value));
  }
};

// ═══════════════════════════════════════════
// 过滤条件
// ═══════════════════════════════════════════

const applyFilters = () => {
  if (!activeChart.value) return;
  const validConditions = filterConditions.value.filter(c => c.field && c.value);
  activeChart.value.customFilter = JSON.stringify(validConditions);
  if (activeChart.value.tableId) {
    fetchChartData();
  }
};

// ═══════════════════════════════════════════
// 全局样式
// ═══════════════════════════════════════════

//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB 画布样式入口函数化挂权限守卫（原模板内联切换无法拦截）
const openGlobalStyle = () => {
  if (!ensurePermission('bi:panel:edit')) return;
  showGlobalStyle.value = !showGlobalStyle.value;
};

const applyGlobalStyle = () => {
  if (!ensurePermission('bi:panel:edit')) return;
  showGlobalStyle.value = false;
  charts.value.forEach((chart, index) => {
    if (!chart._layout) chart._layout = createDefaultChartLayout(index, globalStyle.width, globalStyle.height);
  });
  fitCanvasToCharts();
  charts.value.forEach(chart => normalizeChartLayoutForCanvas(chart));
  fitCanvasToCharts();
  nextTick(() =>
    charts.value.forEach(chart => {
      if (chart._data) renderChart(chart);
      chartInstances[chart.id]?.resize();
    })
  );
};

// ═══════════════════════════════════════════
// 数据查询与渲染
// ═══════════════════════════════════════════

const fetchChartData = async () => {
  if (!activeChart.value || !activeChart.value.tableId) {
    return ElMessage.warning('请先选择数据集');
  }
  loadingData.value = true;
  try {
    const res = await getChartData({
      panelId: panelId.value,
      chartId: activeChart.value.id,
      tableId: activeChart.value.tableId,
      type: activeChart.value.type,
      xAxis: activeChart.value.xAxis || '[]',
      yAxis: activeChart.value.yAxis || '[]',
      customFilter: activeChart.value.customFilter,
      resultCount: activeChart.value.resultCount || 1000,
      // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题44 前端）SQL 数据集 editor 参数透传：customAttr.sqlParams → 请求体 params
      params: chartParams(activeChart.value)
    });
    activeChart.value._data = res.data;
    await nextTick();
    renderChart(activeChart.value);
  } catch (e) {
    console.error(e);
    ElMessage.error('查询数据失败');
  } finally {
    loadingData.value = false;
  }
};

// @AI-GEN:2026-11-18 [FIX] Sonar S3776 renderChart 认知复杂度超限：词云分支拆 renderWordCloudInEditor（行为不变）
/** 编辑器词云渲染（自 renderChart 拆出）：轴元素双重 JSON 编码解析 + G2Plot 渲染 */
const renderWordCloudInEditor = (chart, el, instances, fields, rows) => {
  disposeAnyChartInstance(instances[chart.id]);
  delete instances[chart.id];
  el.innerHTML = '';
  let cfgFields = fields || [];
  try {
    const xArr = JSON.parse(chart.xAxis || '[]');
    const yArr = JSON.parse(chart.yAxis || '[]');
    const decode = first => {
      if (!first) return null;
      if (typeof first === 'string') {
        try {
          return JSON.parse(first);
        } catch {
          return null;
        }
      }
      if (typeof first === 'object') return first;
      return null;
    };
    const xObj = decode(xArr[0]);
    const yObj = decode(yArr[0]);
    if (xObj || yObj) {
      cfgFields = [
        ...(xObj ? [{ name: xObj.originName || xObj.name }] : []),
        ...(yObj ? [{ name: yObj.originName || yObj.name }] : [])
      ];
    }
  } catch {}
  instances[chart.id] = renderWordCloudChart(el, cfgFields, rows || [], globalStyle.theme === 'dark');
};

const renderChart = (chart, targetRefs, targetInstances) => {
  // 表格类型使用 HTML 表格渲染，不需要 ECharts
  if (chart.type === 'table-normal') return;

  const refs = targetRefs || chartRefs;
  const instances = targetInstances || chartInstances;

  // 指标卡改由 MetricCard 组件 DOM 渲染：仅需清理可能残留的 ECharts 实例（如从其他图表类型切换过来）
  //@AI-GEN:2026-10-23 [NEW] by [Kimi] CHB
  if (chart.type === 'label') {
    if (instances[chart.id]) {
      disposeAnyChartInstance(instances[chart.id]);
      delete instances[chart.id];
    }
    return;
  }

  if (!chart._data || !refs[chart.id]) return;

  const el = refs[chart.id];
  if (el.clientWidth === 0 || el.clientHeight === 0) return;

  const { fields, rows } = chart._data;

  // 词云：G2Plot WordCloud（DataEase 同款方案），不走 ECharts（无此类型会渲染失败）
  //AI-GEN:2026-10-15 [NEW] by [GLM] ZR
  // 词云：G2Plot WordCloud（DataEase 同款方案），不走 ECharts（无此类型会渲染失败）
  //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
  if (chart.type === 'wordcloud') {
    // 词云分支拆出（Sonar S3776）：SQL 型数据集返回全列原始行，词/权重按 X/Y 轴字段取列（轴元素双重 JSON 编码）
    renderWordCloudInEditor(chart, el, instances, fields, rows);
    return;
  }

  if (instances[chart.id]) {
    disposeAnyChartInstance(instances[chart.id]);
    delete instances[chart.id];
  }

  const themeName = globalStyle.theme === 'dark' ? 'dark' : undefined;
  const instance = echarts.init(el, themeName);
  instances[chart.id] = instance;

  if (!rows || rows.length === 0) {
    instance.setOption({ title: { text: '暂无数据', left: 'center', top: 'center', textStyle: { color: '#909399' } } });
    return;
  }

  // 地图：GeoJSON 按需加载 + 点击下钻（下钻栈保存在图表对象上，与查看页行为一致）
  //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
  if (chart.type === 'map') {
    if (!chart._mapStack) chart._mapStack = [];
    renderMapChart({
      echarts,
      instance,
      fields: fields || [],
      rows: rows || [],
      dark: globalStyle.theme === 'dark',
      stack: chart._mapStack,
      // @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题32）地图样式：colorTheme/mapStyle 经 customAttr 透传（与编辑器样式 Tab 同源）
      customAttr: parseCustomAttr(chart),
      onError: e => console.error('地图渲染失败:', e)
    });
    return;
  }

  const option = buildEditorChartOption(chart, fields, rows, {
    theme: globalStyle.theme,
    attrs: parseCustomAttr(chart)
  });
  instance.setOption(option, { replaceMerge: ['graphic'] }); //@AI-GEN:2026-10-22 [FIX] by [GLM] ZR（graphic 元素字号/位置更新：replaceMerge 强制替换旧 graphic，避免合并残留旧样式）

  // 绑定交互事件
  bindChartEvents(chart);
};

const disposeChartInstance = chartId => {
  if (chartInstances[chartId]) {
    // 词云(G2Plot destroy)与 echarts(dispose) 混存，按实例类型销毁 //@AI-GEN:2026-10-15 [MOD] by [GLM] ZR
    disposeAnyChartInstance(chartInstances[chartId]);
    delete chartInstances[chartId];
  }
};

// ═══════════════════════════════════════════
// 保存
// ═══════════════════════════════════════════

const createPanelSnapshot = async (captureScale = null, jpegQuality = 0.72) => {
  const source = canvasGridElement.value;
  if (!source) return null;

  await nextTick();
  const width = Math.max(1, Math.round(globalStyle.width));
  const height = Math.max(1, Math.round(globalStyle.height));
  // captureScale 为 null 时按缩略图用途取 min(0.5, 480/w, 320/h)；截图按钮传 2.0 获得高清截图
  const scale = captureScale ?? Math.min(0.5, 480 / width, 320 / height);
  const canvas = await html2canvas(source, {
    backgroundColor: globalStyle.theme === 'dark' ? globalStyle.backgroundColor : '#f5f7fa',
    scale,
    width,
    height,
    windowWidth: width,
    windowHeight: height,
    useCORS: true,
    logging: false,
    onclone: clonedDocument => {
      const clonedCanvas = clonedDocument.querySelector('[data-snapshot-canvas]');
      if (!clonedCanvas) return;
      clonedCanvas.style.transform = 'none';
      clonedCanvas.style.width = `${width}px`;
      clonedCanvas.style.height = `${height}px`;
      clonedCanvas.style.border = 'none';
      clonedCanvas.classList.remove('drag-over');
      clonedCanvas.querySelectorAll('.chart-card').forEach(card => {
        card.classList.remove('selected');
        card.style.borderColor = 'transparent';
      });
      clonedCanvas.querySelectorAll('.chart-header-actions, .chart-layout-label, .resize-handle').forEach(control => {
        control.style.display = 'none';
      });
    }
  });
  return canvas.toDataURL('image/jpeg', jpegQuality);
};

//@AI-GEN:2026-10-15 [NEW] by [GLM] ZR（设计器截图：对当前画布快照并下载 png）
//@AI-GEN:2026-11-09 [FIX] by [GLM] ZR 截图按钮改用 2x 设计分辨率 + 0.92 JPEG 质量（原 0.25x/0.72 是缩略图级别导致模糊）
const handleCapture = async () => {
  try {
    const dataUrl = await createPanelSnapshot(2.0, 0.92);
    if (!dataUrl) {
      ElMessage.warning('截图生成失败，请重试');
      return;
    }
    const link = document.createElement('a');
    link.href = dataUrl;
    link.download = `${panelName.value || '驾驶舱'}-${Date.now()}.jpg`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    ElMessage.success('截图已下载');
  } catch (e) {
    console.error(e);
    ElMessage.error('截图失败：' + (e?.message || '未知错误'));
  }
};

// ── 顶栏重命名（AI-GEN:2026-10-16 [NEW] by [GLM] ZR）──
const renamingName = ref(false);
const renameDraft = ref('');
const renameInputRef = ref(null);
// @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题16）重命名保存中状态：期间禁用输入与确认，防重复提交
const renamingSaving = ref(false);
const startRename = () => {
  if (!ensurePermission('bi:panel:edit')) return;
  renameDraft.value = panelName.value;
  renamingName.value = true;
  nextTick(() => renameInputRef.value?.focus());
};
// @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题16）改用面板级 renamePanel 只提交名称，
// 不再走 updatePanel（避免携带空 panelStyle/panelData 覆盖已有配置）；await 期间锁定，失败恢复原标题
const confirmRename = async () => {
  if (!renamingName.value || renamingSaving.value) return;
  const name = renameDraft.value.trim();
  if (!name || name === panelName.value) {
    renamingName.value = false;
    return;
  }
  renamingSaving.value = true;
  try {
    await renamePanel(panelId.value, { name });
    panelName.value = name;
    renamingName.value = false;
    ElMessage.success('已保存');
  } catch (e) {
    console.error(e);
    ElMessage.error('改名失败，请重试');
    renameDraft.value = panelName.value; // 恢复原标题，保留输入态便于重试
  } finally {
    renamingSaving.value = false;
  }
};

// ── 设计器内发布（AI-GEN:2026-10-16 [NEW] by [GLM] ZR）──
const publishDialogVisible = ref(false);
const publishingFromEditor = ref(false);
const currentPublishScope = ref('ALL');
const handlePublishFromEditor = async () => {
  //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 发布先保存后发布：双权限校验，保存被守卫拦截则不进入发布
  if (!ensurePermission('bi:panel:publish')) return;
  publishingFromEditor.value = true;
  try {
    const saved = await handleSave();
    if (saved === false) return;
    // 发布范围预填使用 loadPanel 时回显的真实范围（草稿默认 ALL） //@AI-GEN:2026-11-09 [FIX] by [GLM] ZR
    publishDialogVisible.value = true;
  } catch (e) {
    console.error(e);
  } finally {
    publishingFromEditor.value = false;
  }
};
const onPublished = payload => {
  panelStatus.value = 'published';
  // 发布成功后同步弹窗选择的范围，重新发布预填保持最新 //@AI-GEN:2026-11-09 [FIX] by [GLM] ZR
  if (payload && payload.scope) currentPublishScope.value = payload.scope;
  ElMessage.success('发布成功，可在驾驶舱管理查看最新内容');
};

const handleSave = async () => {
  if (!ensurePermission('bi:chart:save')) return false;
  saving.value = true;
  try {
    // 保存交互配置到当前图表
    if (activeChart.value) {
      saveInteractionConfig(activeChart.value);
      saveAdvancedConfigToChart(activeChart.value);
    }

    // 批量保存所有图表：单请求+单事务+一条操作日志（含同事务删除）//@AI-GEN:2026-11-09 [MOD] by [GLM] ZR
    const chartsPayload = charts.value.map(chart => {
      const saveData = {
        name: chart.name,
        title: chart.title,
        tableId: chart.tableId,
        type: chart.type,
        render: chart.render,
        xAxis: chart.xAxis,
        yAxis: chart.yAxis,
        customAttr: chart.customAttr,
        customStyle: chart.customStyle,
        customFilter: chart.customFilter,
        resultCount: chart.resultCount,
        refreshEnable: chart.refreshEnable,
        refreshTime: chart.refreshTime,
        linkageConfig: chart.linkageConfig,
        jumpConfig: chart.jumpConfig,
        drillConfig: chart.drillConfig,
        advancedConfig: chart.advancedConfig
      };
      // 已有真实ID的图表传id走更新逻辑（保持字符串类型避免精度丢失，null 表示新建）
      if (chart.id != null) {
        saveData.id = chart.id;
      }
      return saveData;
    });
    if (chartsPayload.length > 0 || deletedChartIds.value.length > 0) {
      const res = await batchSaveCharts(panelId.value, chartsPayload, deletedChartIds.value);
      // 返回与入参顺序一致的 ID 列表，新建图表回填真实雪花ID
      if (Array.isArray(res.data)) {
        charts.value.forEach((chart, i) => {
          if (res.data[i]) chart.id = res.data[i];
        });
      }
      // 保存成功后清空待删除跟踪
      deletedChartIds.value = [];
    }

    // 图表均已获得真实 ID，保存顺序及自由布局（x/y/width/height）。
    let snapshot = null;
    try {
      snapshot = await createPanelSnapshot();
    } catch (snapshotError) {
      console.warn('看板快照生成失败，继续保存看板配置:', snapshotError);
    }
    const panelUpdate = {
      panelStyle: JSON.stringify(globalStyle),
      panelData: JSON.stringify(
        serializePanelLayout(charts.value, globalStyle.width, globalStyle.height, panelComponents.value)
      )
    };
    if (snapshot) panelUpdate.snapshot = snapshot;
    await updatePanel(panelId.value, panelUpdate);

    // 更新 activeChartId 确保指向真实ID
    if (activeChartId.value == null && charts.value.length > 0) {
      activeChartId.value = charts.value[0].id;
    }

    if (snapshot) {
      ElMessage.success('保存成功，预览快照已更新');
    } else {
      ElMessage.warning('看板配置已保存，但快照生成失败；再次保存可重试');
    }
    return true;
  } catch (e) {
    console.error(e);
    ElMessage.error('保存失败');
  } finally {
    saving.value = false;
  }
};

// ═══════════════════════════════════════════
// 模板
// ═══════════════════════════════════════════

const handleSaveAsTemplate = () => {
  if (!ensurePermission('bi:template:save')) return;
  templateName.value = panelName.value + ' 模板';
  showTemplateDialog.value = true;
};

const confirmSaveTemplate = async () => {
  if (!templateName.value.trim()) return ElMessage.warning('请输入模板名称');
  savingTemplate.value = true;
  try {
    await saveTemplate({
      name: templateName.value,
      templateType: 'self',
      panelStyle: JSON.stringify(globalStyle),
      panelData: JSON.stringify(
        charts.value.map((c, index) => ({
          type: c.type,
          name: c.name,
          title: c.title,
          customAttr: c.customAttr,
          customStyle: c.customStyle,
          layout: { ...getChartLayout(c, index) }
        }))
      )
    });
    ElMessage.success('模板保存成功');
    showTemplateDialog.value = false;
  } catch (e) {
    console.error(e);
    ElMessage.error('保存模板失败');
  } finally {
    savingTemplate.value = false;
  }
};

// ═══════════════════════════════════════════
// 预览
// ═══════════════════════════════════════════

const handlePreview = async () => {
  showPreview.value = true;
  await nextTick();
  updatePreviewCanvasWidth();
  if (!previewResizeObserver && previewCanvasElement.value) {
    previewResizeObserver = new ResizeObserver(updatePreviewCanvasWidth);
    previewResizeObserver.observe(previewCanvasElement.value);
  }
  // 自动加载所有有 tableId 但未加载数据的图表
  // 刻意串行：取数是重查询（全量聚合），面板图表可达数十个，并发会瞬时打爆后端/数据库；串行还可让首屏图表渐进出数
  for (const c of charts.value) {
    if (!c._data && c.tableId) {
      try {
        const res = await getChartData({ // NOSONAR S9382 重查询串行加载保护后端
          panelId: panelId.value,
          chartId: c.id,
          datasetId: c.tableId,
          type: c.type,
          xAxis: c.xAxis || '[]',
          yAxis: c.yAxis || '[]',
          customFilter: c.customFilter,
          resultCount: c.resultCount || 1000
        });
        c._data = res.data;
      } catch (e) {
        console.error('预览数据加载失败:', c.name, e);
      }
    }
  }
  await nextTick();
  charts.value.forEach(c => {
    if (c._data) renderChart(c, previewRefs, previewInstances);
  });
};

// 窗口 resize 时重绘所有图表
const handleResize = () => {
  Object.values(chartInstances).forEach(inst => inst.resize());
};

// ═══════════════════════════════════════════
// 自动刷新
// ═══════════════════════════════════════════

const refreshTimers = {};
const startAutoRefresh = chart => {
  stopAutoRefresh(chart.id);
  if (chart.refreshEnable === 1 && chart.refreshTime > 0 && chart.tableId) {
    refreshTimers[chart.id] = setInterval(() => {
      const idx = charts.value.findIndex(c => c.id === chart.id);
      if (idx >= 0) {
        getChartData({
          panelId: panelId.value,
          chartId: chart.id,
          tableId: chart.tableId,
          type: chart.type,
          xAxis: chart.xAxis || '[]',
          yAxis: chart.yAxis || '[]',
          customFilter: chart.customFilter,
          resultCount: chart.resultCount || 1000
        })
          .then(res => {
            charts.value[idx]._data = res.data;
            nextTick(() => renderChart(charts.value[idx]));
          })
          .catch(() => {});
      }
    }, chart.refreshTime * 1000);
  }
};

const stopAutoRefresh = chartId => {
  if (refreshTimers[chartId]) {
    clearInterval(refreshTimers[chartId]);
    delete refreshTimers[chartId];
  }
};

// ═══════════════════════════════════════════════
// 面板过滤组件
// ═══════════════════════════════════════════════

const loadPanelOptions = async () => {
  if (!panelId.value) return;
  //@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（过滤列表加载局部 loading，getDatasetFields 预载同在此上下文内）
  filterListLoading.value = true;
  try {
    const res = await getFilterList(panelId.value);
    //@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（解析 optionsJson 为行编辑数组）
    panelFilters.value = (res.data || []).map(f => ({ ...f, _options: parseFilterOptions(f.optionsJson) }));
    // 预加载过滤器绑定数据集的字段元数据，应用时才能校验字段和类型。
    const datasetIds = [
      ...new Set(
        panelFilters.value
          .map(f => f.datasetId)
          .filter(Boolean)
          .map(String)
      )
    ];
    await Promise.all(
      datasetIds.map(async datasetId => {
        if (filterFieldOptions[datasetId]) return;
        try {
          const fieldsRes = await getDatasetFields(datasetId);
          filterFieldOptions[datasetId] = (fieldsRes.data || []).filter(f => f.checked !== 0);
        } catch (e) {
          console.error(e);
        }
      })
    );
    // 初始化过滤值；日期范围默认值按 JSON 数组解析。
    panelFilters.value.forEach(f => {
      //@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（日期快捷默认值解析为本周期范围）
      if (f.filterType === 'daterange') {
        let value;
        try {
          const parsed = f.defaultValue ? JSON.parse(f.defaultValue) : undefined;
          value = Array.isArray(parsed) ? parsed : resolveDatePreset(parsed) || undefined;
        } catch {
          value = resolveDatePreset(f.defaultValue) || undefined;
        }
        filterValues[f.id] = value;
      } else if (f.defaultValue !== undefined && f.defaultValue !== null && f.defaultValue !== '') {
        filterValues[f.id] = f.defaultValue;
      }
    });
  } catch (e) {
    console.error(e);
  } finally {
    filterListLoading.value = false;
  }
};

const loadPanelFilters = async () => {
  await loadPanelOptions();
};

const parseFilterOptions = json => {
  if (!json) return [];
  try {
    return JSON.parse(json);
  } catch {
    return [];
  }
};

const addPanelFilter = () => {
  panelFilters.value.push({
    id: null,
    panelId: panelId.value,
    componentId: 'filter_' + Date.now(),
    filterType: 'select',
    fieldName: '',
    datasetId: null,
    label: '过滤' + (panelFilters.value.length + 1),
    defaultValue: '',
    optionsJson: '[]',
    _options: [], //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR
    styleJson: '{}',
    required: false,
    _isNew: true
  });
};

const removePanelFilter = async idx => {
  const flt = panelFilters.value[idx];
  if (flt.id && !flt._isNew) {
    //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 行删除按钮转圈（确认无需弹窗，直接置位）
    removingFilterId.value = flt.id;
    try {
      await deleteFilter(flt.id);
    } catch (e) {
      console.error(e);
    } finally {
      removingFilterId.value = null;
    }
  }
  panelFilters.value.splice(idx, 1);
};

const onFilterDatasetChange = async flt => {
  flt.fieldName = '';
  if (!flt.datasetId) return;
  if (!filterFieldOptions[String(flt.datasetId)]) {
    //@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（过滤行换数据集后字段加载局部 loading 绑绑定字段下拉）
    const seq = ++filterFieldSeq;
    const dsKey = String(flt.datasetId);
    filterFieldLoadingDs.value = dsKey;
    try {
      const res = await getDatasetFields(flt.datasetId);
      if (seq !== filterFieldSeq) return; // 已切换到别的数据集：丢弃过期响应
      filterFieldOptions[flt.datasetId] = (res.data || []).filter(f => f.checked !== 0);
    } catch (e) {
      console.error(e);
    } finally {
      if (seq === filterFieldSeq) filterFieldLoadingDs.value = null;
    }
  }
};

const saveAllFilters = async () => {
  const invalidFilter = panelFilters.value.find(flt => {
    if (!flt.datasetId || !flt.fieldName) return true;
    return !getFilterFieldCompatibility(flt).valid;
  });
  if (invalidFilter) {
    ElMessage.warning(`${invalidFilter.label || '过滤组件'}：请检查数据集、绑定字段及过滤器类型是否匹配`);
    return;
  }
  savingFilters.value = true;
  try {
    // 刻意串行：过滤组件写库保持逐条保存的失败语义（某条失败时已保存的条目保留，不清空整组配置）
    for (const flt of panelFilters.value) {
      await saveFilter(panelId.value, { // NOSONAR S9382 串行写库保持部分成功语义
        id: flt.id || undefined,
        componentId: flt.componentId,
        filterType: flt.filterType,
        fieldName: flt.fieldName,
        datasetId: flt.datasetId,
        label: flt.label,
        defaultValue: flt.defaultValue,
        optionsJson: JSON.stringify(
          (flt._options || parseFilterOptions(flt.optionsJson)).filter(o => o.label || o.value)
        ), //@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（保存手动枚举选项，忽略全空行）
        styleJson: flt.styleJson,
        required: flt.required ? 1 : 0
      });
    }
    ElMessage.success('过滤组件已保存');
    await loadPanelOptions();
    showFilterDialog.value = false;
  } catch (e) {
    console.error(e);
    ElMessage.error('保存过滤组件失败');
  } finally {
    savingFilters.value = false;
  }
};

const onPanelFilterChange = () => {
  // 过滤值变化时不自动应用，用户点击“应用”按钮才生效
};

const hasPanelFilterValue = flt => {
  const value = filterValues[flt.id];
  if (flt.filterType === 'daterange') {
    return Array.isArray(value) && value.length === 2 && value[0] && value[1];
  }
  return value !== undefined && value !== null && value !== '';
};

//@AI-GEN:2026-10-23 [DEL] by [GLM] CHB（resolveDatePreset/toFilterDate/nextFilterDate 移至 utils/panelFilterUtils.js，此处置导入版）
const getFilterFieldCompatibility = flt => {
  const fields = filterFieldOptions[String(flt.datasetId)] || filterFieldOptions[flt.datasetId] || [];
  const field = fields.find(
    item =>
      String(item.originName || item.name) === String(flt.fieldName) || String(item.name) === String(flt.fieldName)
  );
  if (!field) return { valid: false, reason: '字段不属于所选数据集' };
  if (flt.filterType === 'daterange' && Number(field.deType) !== 1 && !/(date|time)/i.test(field.type || '')) {
    return { valid: false, reason: '日期范围必须绑定日期或时间字段' };
  }
  return { valid: true, field };
};

const buildPanelFiltersForChart = (chart, warnings) => buildPanelFiltersForDataset(chart.tableId, warnings);

// 按「数据集」构建过滤条件：图表与自定义组件（会议/MCU/终端/会议室）共用 //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR
const buildPanelFiltersForDataset = (datasetId, warnings) => {
  const result = [];
  panelFilters.value.forEach(flt => {
    if (!hasPanelFilterValue(flt) || String(flt.datasetId) !== String(datasetId)) return;
    const compatibility = getFilterFieldCompatibility(flt);
    if (!compatibility.valid) {
      warnings.add(`${flt.label || '过滤组件'}：${compatibility.reason}`);
      return;
    }
    //@AI-GEN:2026-10-23 [MOD] by [GLM] CHB（条件构建走共享工具，daterange 非法时返回空由这里补提示）
    const conds = buildFilterConditions(flt, filterValues[flt.id]);
    if (flt.filterType === 'daterange' && conds.length === 0) {
      warnings.add(`${flt.label || '过滤组件'}：日期范围格式无效`);
      return;
    }
    result.push(...conds);
  });
  return result;
};

//@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（画布表单过滤：选值即时应用——只应用该组件自身条件，不连带其他）
const applyCanvasFilterChange = (comp, evt) => {
  if (!evt || !evt.datasetId || !evt.fieldName) return;
  const value = Array.isArray(evt.value) ? evt.value.filter(v => v !== '') : evt.value;
  if ((Array.isArray(value) && value.length === 0) || value === '') {
    // 清空=移除该组件过滤：重查其数据集下图表与组件
    charts.value.forEach(chart => {
      if (String(chart.tableId) !== String(evt.datasetId)) return;
      const others = (chart._canvasFilters || []).filter(f => f.componentId !== comp.componentId);
      applyCanvasFiltersToChart(chart, others);
    });
    panelComponents.value.forEach(pc => {
      if (String(pc.props?.datasetId) !== String(evt.datasetId)) return;
      const others = (pc._canvasFilters || []).filter(f => f.componentId !== comp.componentId);
      applyCanvasFiltersToComponent(pc, others);
    });
    return;
  }
  const cond = { componentId: comp.componentId, field: evt.fieldName, op: evt.operator, value };
  charts.value.forEach(chart => {
    if (String(chart.tableId) !== String(evt.datasetId)) return;
    applyCanvasFiltersToChart(chart, [cond]);
  });
  panelComponents.value.forEach(pc => {
    if (String(pc.props?.datasetId) !== String(evt.datasetId)) return;
    applyCanvasFiltersToComponent(pc, [cond]);
  });
};

const applyCanvasFiltersToChart = (chart, conds) => {
  chart._canvasFilters = conds;
  const extra = conds.map(c => ({ field: c.field, op: c.op, value: c.value }));
  fetchChartDataForChart(chart, extra);
};

const applyCanvasFiltersToComponent = (comp, conds) => {
  comp._canvasFilters = conds;
  // 自定义组件（概览类）监听 _canvasFilters 的机制后续统一接入；当前过滤主要面向图表
};

//@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（画布数据钻取：直接复用图表下钻链路）
const applyCanvasDrillTrigger = (comp, evt) => {
  const target = charts.value.find(c => String(c.id) === String(evt.chartId));
  if (!target) {
    ElMessage.warning('目标图表不存在或已删除');
    return;
  }
  handleDrillWithConfig(target, { name: evt.value }, [{ field: evt.field, label: evt.label, order: 0 }]);
};

const applyPanelFilters = () => {
  const warnings = new Set();
  const activeFilters = panelFilters.value.filter(hasPanelFilterValue);
  //@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（匹配范围扩展到自定义组件的数据集绑定，过滤组件对会议/MCU/终端/会议室组件生效）
  const availableDatasetIds = new Set([
    ...charts.value.filter(chart => chart.tableId).map(chart => String(chart.tableId)),
    ...panelComponents.value.map(comp => String(comp.props?.datasetId || '')).filter(Boolean)
  ]);
  const unmatched = activeFilters.filter(flt => !availableDatasetIds.has(String(flt.datasetId)));

  charts.value.forEach(chart => {
    if (!chart.tableId) return;
    const extraFilters = buildPanelFiltersForChart(chart, warnings);
    chart._panelFilters = extraFilters;
    fetchChartDataForChart(chart, extraFilters);
  });

  // 绑定相同数据集的自定义组件同步应用；未匹配的组件不动（避免无谓刷新） //@AI-GEN:2026-10-21 [MOD] by [GLM] ZR
  panelComponents.value.forEach(comp => {
    if (!comp.props?.datasetId) return;
    const matched = activeFilters.some(flt => String(flt.datasetId) === String(comp.props.datasetId));
    if (!matched) return;
    comp._panelFilters = buildPanelFiltersForDataset(comp.props.datasetId, warnings);
  });

  if (warnings.size > 0) ElMessage.warning([...warnings].join('；'));
  if (unmatched.length > 0) {
    ElMessage.info(
      `${unmatched.map(flt => flt.label || '过滤组件').join('、')}未应用：看板中没有绑定相同数据集的图表或组件`
    );
  }
};

const resetPanelFilters = () => {
  panelFilters.value.forEach(flt => {
    //@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（日期快捷默认值解析为本周期范围）
    if (flt.filterType === 'daterange') {
      let value;
      try {
        const parsed = flt.defaultValue ? JSON.parse(flt.defaultValue) : undefined;
        value = Array.isArray(parsed) ? parsed : resolveDatePreset(parsed) || undefined;
      } catch {
        value = resolveDatePreset(flt.defaultValue) || undefined;
      }
      filterValues[flt.id] = value;
    } else {
      filterValues[flt.id] = flt.defaultValue || undefined;
    }
  });
  // 清除面板过滤后，重新查询每个图表的基础条件。 //@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（自定义组件同步清除过滤并重载）
  charts.value.forEach(chart => {
    if (!chart.tableId) return;
    chart._panelFilters = [];
    fetchChartDataForChart(chart, []);
  });
  panelComponents.value.forEach(comp => {
    if (!comp.props?.datasetId) return;
    comp._panelFilters = [];
  });
};

const fetchChartDataForChart = async (chart, extraFilters = []) => {
  try {
    let baseFilter = [];
    if (chart.customFilter) {
      try {
        const parsed = JSON.parse(chart.customFilter);
        baseFilter = Array.isArray(parsed) ? parsed : [];
      } catch {
        baseFilter = [];
      }
    }
    //@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（联动过滤持久合并：面板过滤/下钻/画布过滤重查均不再丢失联动条件）
    const linkageFilters = Array.isArray(chart._linkageFilters) ? chart._linkageFilters : [];
    const allFilters = [...baseFilter, ...extraFilters, ...linkageFilters];
    const res = await getChartData({
      panelId: panelId.value,
      chartId: chart.id,
      tableId: chart.tableId,
      type: chart.type,
      xAxis: chart.xAxis || '[]',
      yAxis: chart.yAxis || '[]',
      customFilter: allFilters.length > 0 ? JSON.stringify(allFilters) : undefined,
      resultCount: chart.resultCount || 1000
    });
    chart._data = res.data;
    await nextTick();
    renderChart(chart);
    bindChartEvents(chart);
  } catch (e) {
    console.error(e);
  }
};

// ═══════════════════════════════════════════════
// Excel 导出
// ═══════════════════════════════════════════════

const handleExportChart = async chart => {
  if (!chart.tableId) return ElMessage.warning('图表未绑定数据集');
  //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 导出期间按钮转圈
  exportingChartId.value = String(chart.id);
  try {
    const blob = await exportChartExcel(chart.id, {
      tableId: chart.tableId,
      type: chart.type,
      xAxis: chart.xAxis || '[]',
      yAxis: chart.yAxis || '[]',
      customFilter: chart.customFilter,
      resultCount: chart.resultCount || 1000
    });
    const url = window.URL.createObjectURL(new Blob([blob]));
    const a = document.createElement('a');
    a.href = url;
    a.download = (chart.title || chart.name || '图表数据') + '.xlsx';
    a.click();
    window.URL.revokeObjectURL(url);
    ElMessage.success('导出成功');
  } catch (e) {
    console.error(e);
    ElMessage.error('导出失败');
  } finally {
    exportingChartId.value = null;
  }
};

// ═══════════════════════════════════════════════
// 交互配置 - 联动 / 跳转 / 下钻
// ═══════════════════════════════════════════════

const loadInteractionConfig = chart => {
  // 加载联动配置
  try {
    linkageConfigs.value = chart.linkageConfig ? JSON.parse(chart.linkageConfig) : [];
  } catch {
    linkageConfigs.value = [];
  }
  // 加载跳转配置
  try {
    const jc = chart.jumpConfig ? JSON.parse(chart.jumpConfig) : {};
    Object.assign(jumpConfig, { enabled: false, type: 'url', target: '', params: '', ...jc });
  } catch {
    Object.assign(jumpConfig, { enabled: false, type: 'url', target: '', params: '' });
  }
  // 加载下钻配置
  try {
    drillConfigs.value = chart.drillConfig ? JSON.parse(chart.drillConfig) : [];
  } catch {
    drillConfigs.value = [];
  }
  // 重置下钻路径
  drillPath.value = [];
};

const saveInteractionConfig = chart => {
  chart.linkageConfig = JSON.stringify(linkageConfigs.value.filter(l => l.sourceField));
  chart.jumpConfig = JSON.stringify(jumpConfig.enabled ? { ...jumpConfig } : { enabled: false });
  chart.drillConfig = JSON.stringify(drillConfigs.value.filter(d => d.field));
};

// 克隆图表，立即取得真实 ID，确保新组件能独立选择、拖动和保存布局。
const cloneChart = async sourceChart => {
  //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 克隆按钮转圈
  cloningId.value = String(sourceChart.id);
  try {
    const maxOrder = charts.value.reduce((max, chart) => Math.max(max, chart.order || 0), 0);
    const name = `${sourceChart.name} (副本)`;
    const res = await saveChart(panelId.value, {
      name,
      title: sourceChart.title,
      tableId: sourceChart.tableId,
      type: sourceChart.type,
      render: sourceChart.render,
      xAxis: sourceChart.xAxis,
      yAxis: sourceChart.yAxis,
      customAttr: sourceChart.customAttr,
      customStyle: sourceChart.customStyle,
      customFilter: sourceChart.customFilter,
      resultCount: sourceChart.resultCount,
      refreshEnable: sourceChart.refreshEnable,
      refreshTime: sourceChart.refreshTime,
      linkageConfig: sourceChart.linkageConfig,
      jumpConfig: sourceChart.jumpConfig,
      drillConfig: sourceChart.drillConfig,
      advancedConfig: sourceChart.advancedConfig
    });
    const cloned = {
      ...structuredClone(sourceChart),
      id: res.data,
      name,
      order: maxOrder + 1,
      _data: null,
      _instance: null
    };
    const sourceLayout = getChartLayout(sourceChart, charts.value.indexOf(sourceChart));
    cloned._layout = placeChartWithoutOverlap(
      normalizeChartLayout(
        {
          ...sourceLayout,
          x: sourceLayout.x + 24,
          y: sourceLayout.y + 24
        },
        globalStyle.width,
        globalStyle.height
      ),
      charts.value.map(chart => getChartLayout(chart))
    );
    charts.value.push(cloned);
    fitCanvasToCharts();
    activeChartId.value = cloned.id;
    selectChart(cloned);
    ElMessage.success('图表克隆成功');
    nextTick(() => renderChart(cloned));
  } catch (e) {
    console.error(e);
    ElMessage.error('图表克隆失败');
  } finally {
    cloningId.value = null;
  }
};

// @AI-GEN:2026-11-18 [FIX] Sonar S3776 bindChartEvents 认知复杂度超限：配置解析拆 parseInteractionConfigs（行为不变）
/** 解析图表自身的联动/跳转/下钻配置（自 bindChartEvents 拆出），解析失败按未配置处理 */
const parseInteractionConfigs = chart => {
  let chartLinkages = [];
  let chartJump = { enabled: false };
  let chartDrills = [];
  try {
    chartLinkages = chart.linkageConfig ? JSON.parse(chart.linkageConfig) : [];
  } catch {}
  try {
    chartJump = chart.jumpConfig ? JSON.parse(chart.jumpConfig) : { enabled: false };
  } catch {}
  try {
    chartDrills = chart.drillConfig ? JSON.parse(chart.drillConfig) : [];
  } catch {}
  return { chartLinkages, chartJump, chartDrills };
};

const bindChartEvents = chart => {
  const instance = chartInstances[chart.id];
  if (!instance) return;

  // 移除旧事件
  instance.off('click');

  // 解析图表自身的交互配置（JSON 解析拆 parseInteractionConfigs，Sonar S3776）
  const { chartLinkages, chartJump, chartDrills } = parseInteractionConfigs(chart);

  const hasLinkage = chartLinkages.some(l => l.sourceField);
  const hasJump = chartJump.enabled && chartJump.target;
  const hasDrill = chartDrills.some(d => d.field);

  if (!hasLinkage && !hasJump && !hasDrill) return;

  instance.on('click', params => {
    if (!params.name && !params.value) return;
    if (hasLinkage)
      handleLinkage(
        chart,
        params,
        chartLinkages.filter(l => l.sourceField)
      );
    if (hasJump) handleJumpWithConfig(params, chartJump);
    if (hasDrill)
      handleDrillWithConfig(
        chart,
        params,
        chartDrills.filter(d => d.field)
      );
  });
};

const handleLinkage = async (sourceChart, params, linkages) => {
  for (const lk of linkages) {
    // 同屏联动：目标图表持久注入联动过滤并重查（chip 可恢复原口径）
    //@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（原一次性传参导致目标图表无恢复入口且后续重查丢失联动条件）
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 两种 scope 处理提取为独立方法
    if (lk.scope === 'same-panel' && lk.targetChartIds && lk.targetChartIds.length > 0) {
      await applySamePanelLinkage(lk, params); // NOSONAR S9382 逐图串行重查保护后端（与分支内同口径）
    }
    // 跨面板联动：过滤条件写入 sessionStorage，目标面板加载时消费
    //@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（改用统一存取工具，修复与消费方格式断裂）
    if (lk.scope === 'cross-panel' && lk.targetPanelId) {
      applyCrossPanelLinkage(lk, params);
    }
  }
};

/** 同屏联动：逐目标图表注入联动过滤并串行重查 */
const applySamePanelLinkage = async (lk, params) => {
  for (const targetId of lk.targetChartIds) {
    const targetChart = charts.value.find(c => c.id === targetId);
    if (targetChart && targetChart.tableId) {
      const filterValue = params.name || String(params.value);
      targetChart._linkageFilters = [{ field: lk.targetField || lk.sourceField, op: '=', value: filterValue }];
      await fetchChartDataForChart( // NOSONAR S9382 逐图串行重查，避免联动目标并发取数压力
        targetChart,
        Array.isArray(targetChart._panelFilters) ? targetChart._panelFilters : []
      );
    }
  }
};

/** 跨面板联动：过滤条件写入 sessionStorage，目标面板加载时消费 */
const applyCrossPanelLinkage = (lk, params) => {
  const filterValue = params.name || String(params.value);
  savePendingLinkageFilters([
    {
      sourceField: lk.sourceField,
      targetField: lk.targetField || lk.sourceField,
      filterValue
    }
  ]);
  ElMessage.success('已设置联动过滤，跳转后将自动应用');
};

/**
 * 跨面板联动过滤落图：按目标字段匹配各图表维度轴，命中的图表注入 _linkageFilters 并取数。
 * 编辑器画布打开时图表不自动取数（既有行为），联动命中的图表直接出数便于确认过滤生效。
 * //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR
 */
const applyPendingLinkageFilters = () => {
  if (pendingLinkageFilters.value.length === 0) return;
  let matched = 0;
  charts.value.forEach(chart => {
    if (!chart.tableId) return;
    const hits = pendingLinkageFilters.value
      .filter(pf => chartHasDimField(chart, pf.targetField))
      .map(pf => ({ field: pf.targetField, op: '=', value: pf.filterValue }));
    if (hits.length === 0) return;
    matched++;
    chart._linkageFilters = hits;
    fetchChartDataForChart(chart, Array.isArray(chart._panelFilters) ? chart._panelFilters : []);
  });
  if (matched === 0) ElMessage.info('联动过滤未命中本面板任何图表的维度字段');
};

/** 清除图表上的联动过滤（chip ✕）并按原口径重查 //@AI-GEN:2026-11-10 [NEW] by [GLM] ZR */
const clearLinkageFilter = (chart, index) => {
  if (!Array.isArray(chart._linkageFilters)) return;
  chart._linkageFilters.splice(index, 1);
  fetchChartDataForChart(chart, Array.isArray(chart._panelFilters) ? chart._panelFilters : []);
};

const handleJumpWithConfig = async (params, jConfig) => {
  if (!jConfig.enabled) return;

  const filterValue = params.name || String(params.value || '');

  // 跨面板联动 + 跳转：先保存过滤条件再跳转
  const crossPanelLinkage = linkageConfigs.value.filter(lk => lk.scope === 'cross-panel' && lk.targetPanelId);
  if (crossPanelLinkage.length > 0 && jConfig.type === 'panel') {
    // 将目标面板 ID 同步到跳转配置
    jConfig.target = crossPanelLinkage[0].targetPanelId;

    // 已经在 handleLinkage 中保存了过滤条件到 sessionStorage
    await handleLinkage(null, params, crossPanelLinkage);
  }

  if (jConfig.type === 'url') {
    let url = jConfig.target;
    url = url.replaceAll('{name}', filterValue).replaceAll('{value}', filterValue);

    // 如果有传参配置
    if (jConfig.params) {
      try {
        const paramConfig = JSON.parse(jConfig.params);
        const queryParams = new URLSearchParams();
        paramConfig.forEach(p => {
          if (params[p.field] !== undefined) {
            queryParams.set(p.param || p.field, String(params[p.field]));
          }
        });
        const separator = url.includes('?') ? '&' : '?';
        url += `${separator}${queryParams.toString()}`;
      } catch {}
    }

    window.open(url, '_blank');
  } else if (jConfig.type === 'panel') {
    //@AI-GEN:2026-11-10 [MOD] by [GLM] ZR（目标兼容粘贴完整 URL/路径，取末段面板 ID）
    const targetId = String(jConfig.target || '')
      .trim()
      .split('/')
      .findLast(Boolean);
    if (targetId) router.push(`/bi/dashboard/editor/${targetId}`);
  }
};

const handleDrillWithConfig = async (chart, params, drills) => {
  //@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（对齐 DataEase 下钻语义：①过滤字段=当前层字段且逐层累积 ③合并图表/面板原有过滤 ④维度元数据取自字段列表）
  const sortedDrills = [...drills].sort((a, b) => (a.order || 0) - (b.order || 0));
  const currentLevel = drillPath.value.length;
  if (currentLevel >= sortedDrills.length) {
    ElMessage.info('已到达最深层级');
    return;
  }

  // 首次下钻时记录图表原始轴（回根层级时恢复）
  if (currentLevel === 0) {
    try {
      chart._drillOriginXAxis = JSON.parse(chart.xAxis || '[]');
    } catch {
      chart._drillOriginXAxis = [];
    }
  }
  // 当前层显示字段 = 钻取入口轴（第 0 层）或上一层下钻字段
  const currentField =
    currentLevel === 0 ? chart._drillOriginXAxis[0]?.originName || null : sortedDrills[currentLevel - 1].field;

  const nextDrill = sortedDrills[currentLevel];
  // pathItem.field 存「进入本层时按哪个字段过滤」，label 显示下一层语义
  drillPath.value.push({ field: currentField, label: nextDrill.label || nextDrill.field, value: params.name });

  // 下钻维度元数据：优先从字段列表取类型，回退 varchar
  const meta = (availableFields.value || []).find(f => (f.originName || f.name) === nextDrill.field);
  const nextDim = {
    originName: nextDrill.field,
    name: nextDrill.label || nextDrill.field,
    deType: meta ? Number(meta.deType) : 0,
    groupType: 'd'
  };

  // 过滤 = 图表原 customFilter + 面板过滤 + 逐层下钻条件（当前层字段=点击值，逐层 AND 累积）
  let baseFilter = [];
  if (chart.customFilter) {
    try {
      const p = JSON.parse(chart.customFilter);
      baseFilter = Array.isArray(p) ? p : [];
    } catch {}
  }
  const panelFilters = Array.isArray(chart._panelFilters) ? chart._panelFilters : [];
  const drillFilters = drillPath.value.filter(p => p.field).map(p => ({ field: p.field, op: '=', value: p.value }));

  try {
    const res = await getDrillData({
      panelId: panelId.value,
      chartId: chart.id,
      tableId: chart.tableId,
      type: chart.type,
      xAxis: JSON.stringify([nextDim]),
      yAxis: chart.yAxis || '[]',
      customFilter: JSON.stringify([...baseFilter, ...panelFilters, ...drillFilters]),
      resultCount: chart.resultCount || 1000
    });
    chart._data = res.data;
    await nextTick();
    renderChart(chart);
  } catch (e) {
    console.error(e);
    ElMessage.error('下钻查询失败');
  }
};

const drillBack = async (chart, level) => {
  //@AI-GEN:2026-10-21 [MOD] by [GLM] ZR（回跳重查与下钻同语义：截断路径后按剩余层级累积过滤）
  drillPath.value = drillPath.value.slice(0, level);
  if (level === 0) {
    chart._drillOriginXAxis = null;
    await fetchChartDataForChart(chart, Array.isArray(chart._panelFilters) ? chart._panelFilters : []);
    return;
  }
  const validDrills = drillConfigs.value.filter(d => d.field).sort((a, b) => (a.order || 0) - (b.order || 0));
  const targetDrill = validDrills[level - 1];
  if (!targetDrill) return;
  const meta = (availableFields.value || []).find(f => (f.originName || f.name) === targetDrill.field);
  const targetDim = {
    originName: targetDrill.field,
    name: targetDrill.label || targetDrill.field,
    deType: meta ? Number(meta.deType) : 0,
    groupType: 'd'
  };
  let baseFilter = [];
  if (chart.customFilter) {
    try {
      const p = JSON.parse(chart.customFilter);
      baseFilter = Array.isArray(p) ? p : [];
    } catch {}
  }
  const panelFilters = Array.isArray(chart._panelFilters) ? chart._panelFilters : [];
  const drillFilters = drillPath.value.filter(p => p.field).map(p => ({ field: p.field, op: '=', value: p.value }));
  try {
    const res = await getDrillData({
      panelId: panelId.value,
      chartId: chart.id,
      tableId: chart.tableId,
      type: chart.type,
      xAxis: JSON.stringify([targetDim]),
      yAxis: chart.yAxis || '[]',
      customFilter: JSON.stringify([...baseFilter, ...panelFilters, ...drillFilters]),
      resultCount: chart.resultCount || 1000
    });
    chart._data = res.data;
    await nextTick();
    renderChart(chart);
    bindChartEvents(chart);
  } catch (e) {
    console.error(e);
  }
};

// ═══════════════════════════════════════════════
// 高级配置 (V6.2)
// ═══════════════════════════════════════════════

const loadAdvancedConfig = chart => {
  const defaults = {
    auxiliaryLines: [],
    thresholds: [],
    trendLine: { enabled: false, type: 'linear', showFormula: false },
    prediction: { enabled: false, periods: 5, method: 'movingAverage' }
  };
  try {
    const cfg = chart.advancedConfig ? JSON.parse(chart.advancedConfig) : {};
    advancedConfig.auxiliaryLines = cfg.auxiliaryLines || [];
    advancedConfig.thresholds = cfg.thresholds || [];
    advancedConfig.trendLine = { ...defaults.trendLine, ...cfg.trendLine };
    advancedConfig.prediction = { ...defaults.prediction, ...cfg.prediction };
  } catch {
    Object.assign(advancedConfig, defaults);
  }
};

const saveAdvancedConfigToChart = chart => {
  chart.advancedConfig = JSON.stringify({
    auxiliaryLines: advancedConfig.auxiliaryLines,
    thresholds: advancedConfig.thresholds,
    trendLine: { ...advancedConfig.trendLine },
    prediction: { ...advancedConfig.prediction }
  });
};

const applyAdvancedConfig = () => {
  if (!activeChart.value) return;
  saveAdvancedConfigToChart(activeChart.value);
  if (activeChart.value._data) {
    nextTick(() => renderChart(activeChart.value));
  }
  ElMessage.success('高级配置已应用');
};

onMounted(async () => {
  // Measure the actual center-column width before network requests so the first canvas
  // render does not temporarily scale against the full browser window width.
  await nextTick();
  updateCanvasAreaWidth();
  canvasAreaResizeObserver = new ResizeObserver(updateCanvasAreaWidth);
  if (canvasAreaElement.value) canvasAreaResizeObserver.observe(canvasAreaElement.value);

  //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 非创建者被拦截时终止后续初始化（数据集/组件加载与图表选择）
  if ((await loadPanel()) === false) return;
  await loadDatasets();
  await loadPanelOptions();
  //@AI-GEN:2026-10-21 [NEW] by [GLM] ZR（默认值初始化后自动应用一次过滤：有已填值的过滤条件才实际过滤）
  if (panelFilters.value.some(hasPanelFilterValue)) applyPanelFilters();
  await nextTick();
  updateCanvasAreaWidth();
  chartBodyResizeObserver = new ResizeObserver(entries => {
    entries.forEach(entry => chartInstances[entry.target.dataset.chartId]?.resize());
  });
  Object.values(chartRefs).forEach(el => chartBodyResizeObserver.observe(el));
  window.addEventListener('resize', handleResize);
  window.addEventListener('resize', updateCanvasAreaWidth);

  if (charts.value.length > 0) {
    selectChart(charts.value[0]);
    charts.value.forEach(c => startAutoRefresh(c));
  }
});

onBeforeUnmount(() => {
  endLayoutPointer();
  canvasAreaResizeObserver?.disconnect();
  previewResizeObserver?.disconnect();
  chartBodyResizeObserver?.disconnect();
  window.removeEventListener('resize', handleResize);
  window.removeEventListener('resize', updateCanvasAreaWidth);
  Object.keys(chartInstances).forEach(id => disposeChartInstance(id));
  Object.keys(previewInstances).forEach(id => {
    disposeAnyChartInstance(previewInstances[id]);
    delete previewInstances[id];
  });
  Object.keys(refreshTimers).forEach(id => stopAutoRefresh(id));
});
</script>

<style scoped>
.background-image-setting {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  width: 100%;
}
.background-image-upload {
  display: inline-flex;
}
.background-image-hint {
  color: #909399;
  font-size: 12px;
  line-height: 1.4;
}
.dataset-picker-layout {
  display: flex;
  height: 470px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 6px;
  overflow: hidden;
}
.dataset-picker-tree {
  width: 240px;
  flex: 0 0 240px;
  border-right: 1px solid var(--el-border-color-light);
  overflow: auto;
}
.dataset-picker-heading {
  padding: 12px 14px;
  font-size: 13px;
  font-weight: 600;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.dataset-picker-tree :deep(.el-tree) {
  padding: 8px;
}
.dataset-picker-content {
  min-width: 0;
  flex: 1;
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.dataset-picker-list {
  flex: 1;
  overflow: auto;
}
.dataset-picker-item {
  width: 100%;
  min-height: 58px;
  padding: 9px 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  text-align: left;
  color: var(--el-text-color-primary);
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 5px;
  margin-bottom: 8px;
  cursor: pointer;
}
.dataset-picker-item:hover,
.dataset-picker-item.selected {
  border-color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
}
.dataset-picker-item span {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.dataset-picker-item small {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.editor-container {
  height: 100vh;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: #f0f2f5;
}
/*AI-GEN:2026-10-22 [MOD] by [GLM] ZR（工具栏防挤压：固定高改 min-height + 换行，控件禁收缩，标题省略号——修复窄分辨率下堆叠变形）*/
.editor-toolbar {
  min-height: 48px;
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  row-gap: 6px;
  padding: 6px 16px;
  flex-shrink: 0;
}
.toolbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  min-width: 0;
}
.toolbar-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.toolbar-right .el-button,
.toolbar-right .el-select {
  flex-shrink: 0;
}
.panel-title {
  font-size: 15px;
  font-weight: 600;
  max-width: 160px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.editor-body {
  flex: 1;
  display: flex;
  overflow: hidden;
}

/* 左侧面板（AI-GEN:2026-11-09 [NEW] by [GLM] ZR 组件库图标分类栏） */
.palette-rail {
  width: 58px;
  background: #fff;
  border-right: 1px solid #e4e7ed;
  display: flex;
  flex-direction: column;
  padding: 6px 4px;
  flex-shrink: 0;
  gap: 2px;
}
.rail-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  padding: 7px 0;
  border-radius: 6px;
  cursor: pointer;
  color: #606266;
}
.rail-item:hover {
  background: #f5f7fa;
}
.rail-item.active {
  background: var(--ai-color-primary);
  color: #fff;
}
.rail-label {
  font-size: 11px;
  line-height: 1;
}
.left-panel {
  width: 200px;
  background: #fff;
  border-right: 1px solid #e4e7ed;
  padding: 12px;
  overflow-y: auto;
  flex-shrink: 0;
}
.panel-header {
  font-size: 13px;
  font-weight: 600;
  color: #606266;
  margin-bottom: 8px;
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.chart-palette {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 6px;
}
.chart-type-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 8px 4px;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  cursor: pointer;
  /* 明确过渡属性（Sonar S9449）：hover/active 仅变化边框色/背景/文字色 */
  transition:
    border-color 0.15s,
    background 0.15s,
    color 0.15s;
  font-size: 11px;
}
.chart-type-item:hover {
  border-color: var(--ai-color-primary);
  background: #f0fdf4;
}
.chart-type-item.active {
  border-color: var(--ai-color-primary);
  background: #f0fdf4;
  color: var(--ai-color-primary);
}
.ct-label {
  white-space: nowrap;
}
.chart-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.chart-list-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 6px 8px;
  border-radius: 4px;
  cursor: pointer;
  font-size: 13px;
}
.chart-list-item:hover {
  background: #f5f7fa;
}
.chart-list-item.active {
  background: #f0fdf4;
  color: var(--ai-color-primary);
}
.cl-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 120px;
}
.cl-tag {
  margin-left: 6px;
  flex-shrink: 0;
}
.empty-tip {
  color: #c0c4cc;
  font-size: 12px;
  text-align: center;
  padding: 8px;
}

/* 画布区域与固定逻辑坐标画布 */
.canvas-area {
  flex: 1;
  min-width: 0;
  overflow: auto;
  padding: 16px;
  background: #e8edf4;
}
.canvas-viewport {
  position: relative;
  margin: 0 auto;
  flex-shrink: 0;
}
.canvas-grid {
  position: absolute;
  left: 0;
  top: 0;
  transform-origin: top left;
  overflow: visible;
  border: 1px solid rgba(255, 255, 255, 0.18);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.18);
}
.canvas-grid.drag-over {
  outline: 2px dashed var(--ai-color-primary);
  outline-offset: -2px;
}
/*AI-GEN:2026-10-22 [NEW] by [GLM] ZR（网格背景 + 对齐辅助线）*/
/* @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题18）顶栏吸附开关：图标高亮 + 悬浮提示容器 */
.toolbar-snap-toggle {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 0 2px;
  color: #909399;
}
.toolbar-snap-toggle .snap-active {
  color: var(--ai-color-primary);
}
/* @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题32）地图样式分组提示文字 */
.map-style-hint {
  margin-left: 8px;
  font-size: 12px;
  color: #909399;
}
/* @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题26）列配置行：列名 + 显示名/宽度/对齐/颜色一行排布 */
.table-col-config-row {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-bottom: 6px;
}
.table-col-name {
  flex: 0 1 72px;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: #909399;
}
/*AI-GEN:2026-11-11 [FIX] by [GLM] ZR（"开网格看不到网格"根治：canvasGridStyle 内联的 background-repeat:no-repeat /
  background-position:center 优先级高于类选择器，此前 !important 只盖了 image/size 没盖 repeat/position，
  网格渐变不平铺、整画布仅中心一个 40×40 tile。改为 ::before 覆盖层绘制——自带平铺、不与内联背景属性冲突，
  且开启网格时背景图仍可叠加显示；并按主题区分线色，浅色主题白线在 #f5f7fa 底上不可见改用深色线）*/
.canvas-grid.show-grid::before {
  content: '';
  position: absolute;
  left: 0;
  top: 0;
  right: 0;
  bottom: 0;
  pointer-events: none;
  background-image:
    linear-gradient(rgba(255, 255, 255, 0.07) 1px, transparent 1px),
    linear-gradient(90deg, rgba(255, 255, 255, 0.07) 1px, transparent 1px);
  background-size: var(--grid-size, 40px) var(--grid-size, 40px);
  background-repeat: repeat;
  background-position: 0 0;
}
.canvas-grid.show-grid.show-grid-light::before {
  background-image:
    linear-gradient(rgba(30, 45, 74, 0.1) 1px, transparent 1px),
    linear-gradient(90deg, rgba(30, 45, 74, 0.1) 1px, transparent 1px);
}
.align-line {
  position: absolute;
  background: #ff4d4f;
  z-index: 999;
  pointer-events: none;
}
.align-line.align-v {
  width: 1px;
  top: 0;
  height: 100%;
}
.align-line.align-h {
  height: 1px;
  left: 0;
  width: 100%;
}
.rotate-handle {
  position: absolute;
  top: -26px;
  left: 50%;
  transform: translateX(-50%);
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: var(--ai-color-primary);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: grab;
  z-index: 3;
}
/*AI-GEN:2026-11-10 [NEW] by [GLM] ZR（画布设置弹窗吸附开关说明文字）*/
.snap-setting-hint {
  margin-left: 10px;
  font-size: 12px;
  color: #909399;
}
.chart-card {
  position: absolute;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  border: 2px solid transparent;
  border-radius: 8px;
  overflow: visible;
  cursor: pointer;
  box-shadow: 0 1px 6px rgba(0, 0, 0, 0.18);
}
.chart-card:hover {
  border-color: #b4bccc;
}
.chart-card.selected {
  border-color: var(--ai-color-primary);
  /* @AI-GEN:2026-11-18 [MOD] by [GLM] ZR 选中态加强：外圈高亮 + 光晕，长画布上也能一眼定位 */
  box-shadow:
    0 0 0 2px var(--ai-color-primary),
    0 0 18px var(--ai-color-primary);
}
/* 左侧列表点击定位时的一次性脉冲提示 */
.chart-card.focus-pulse {
  animation: chart-focus-pulse 1.6s ease-out 1;
}
@keyframes chart-focus-pulse {
  0% {
    box-shadow:
      0 0 0 5px var(--ai-color-primary),
      0 0 28px var(--ai-color-primary);
  }
  100% {
    box-shadow:
      0 0 0 2px var(--ai-color-primary),
      0 0 18px var(--ai-color-primary);
  }
}
.chart-type-item[draggable='true'] {
  cursor: grab;
}
.palette-drag-tip {
  font-size: 11px;
  color: #909399;
  padding: 0 2px 6px;
}
/* @AI-GEN:2026-11-12 [NEW] by [GLM] ZR Tab 容器内图表：透明卡片 + 隐藏系统表头（与容器融为一体） */
/* @AI-GEN:2026-11-18 [FIX] Sonar S9423：!important 改双类特异性提升（本规则源顺序晚于 .chart-card:hover/.selected，覆盖关系不变） */
.chart-card.chart-in-container {
  border: none;
  box-shadow: none;
}
.chart-in-container .chart-card-header {
  display: none;
}
.chart-in-container.selected {
  outline: 1px dashed var(--ai-color-primary);
}
.container-member-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  margin-bottom: 8px;
  background: #fdf6ec;
  border-radius: 4px;
}
.chart-type-item[draggable='true']:active {
  cursor: grabbing;
}
.chart-card-header {
  min-height: 38px;
  box-sizing: border-box;
  padding: 8px 12px;
  border-bottom: 1px solid #ebeef5;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 500;
  cursor: grab;
  user-select: none;
}
.chart-card-header:active {
  cursor: grabbing;
}
.chart-card-header,
.resize-handle {
  touch-action: none;
}
.chart-card-header > span {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.chart-layout-label {
  margin-left: 6px;
  color: #909399;
  font-size: 10px;
  font-weight: 400;
}
/*AI-GEN:2026-11-10 [NEW] by [GLM] ZR（联动过滤 chip）*/
.linkage-chip-row {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  padding: 4px 8px 0;
}
.chart-card-body {
  position: relative;
  flex: 1;
  min-height: 0;
  height: auto;
  overflow: hidden;
}
.chart-card-body.table-body {
  flex: 1;
  min-height: 0;
  height: auto;
  padding: 8px;
}
.table-container {
  width: 100%;
  height: 100%;
  overflow: auto;
}
.chart-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 100%;
  color: #c0c4cc;
  gap: 8px;
  font-size: 13px;
}
.canvas-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
}
.resize-handle {
  position: absolute;
  z-index: 5;
  display: block;
  width: calc(14px * var(--inverse-canvas-scale));
  height: calc(14px * var(--inverse-canvas-scale));
  border: 2px solid #fff;
  border-radius: 50%;
  background: var(--ai-color-primary);
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.25);
}
.resize-e {
  right: calc(-7px * var(--inverse-canvas-scale));
  top: 50%;
  margin-top: calc(-7px * var(--inverse-canvas-scale));
  cursor: ew-resize;
}
.resize-s {
  bottom: calc(-7px * var(--inverse-canvas-scale));
  left: 50%;
  margin-left: calc(-7px * var(--inverse-canvas-scale));
  cursor: ns-resize;
}
.resize-se {
  right: calc(-7px * var(--inverse-canvas-scale));
  bottom: calc(-7px * var(--inverse-canvas-scale));
  cursor: nwse-resize;
}

/* 右侧面板 */
.right-panel {
  width: 320px;
  background: #fff;
  border-left: 1px solid #e4e7ed;
  padding: 12px;
  overflow-y: auto;
  flex-shrink: 0;
}
.component-property-content {
  padding: 0 2px 12px;
  overflow-y: auto;
  flex: 1;
  min-height: 0;
}
.component-layout-section {
  padding: 10px;
  margin: 4px 0 12px;
  background: #f7f9fc;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
}
.component-layout-heading {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 9px;
  color: #303133;
  font-size: 13px;
  font-weight: 600;
  line-height: 20px;
}
.component-layout-heading span {
  color: #909399;
  font-size: 11px;
  font-weight: 400;
}
.component-layout-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 8px 10px;
}
.component-layout-grid .layout-field {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  color: #606266;
  font-size: 12px;
}
.component-layout-grid .layout-field > span {
  width: 18px;
  flex: 0 0 18px;
}
.component-layout-grid .el-input-number {
  width: 100%;
  min-width: 0;
}
.component-property-form {
  margin-top: 4px;
}
.component-form-section-title {
  margin: 14px 0 10px;
  padding: 8px 0 6px;
  border-top: 1px solid #ebeef5;
  color: #303133;
  font-size: 12px;
  font-weight: 600;
  line-height: 18px;
}
.component-layout-subtitle {
  margin: -3px 0 10px;
  color: #909399;
  font-size: 11px;
  line-height: 16px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.chart-layout-section {
  margin: 0 0 12px;
}
.component-delete-button {
  width: 100%;
  margin-top: 10px;
}
.selected-layout-editor {
  padding: 4px 0 12px;
  margin-bottom: 8px;
  border-bottom: 1px solid #ebeef5;
}
.layout-editor-hint {
  margin: -2px 0 10px;
  color: #909399;
  font-size: 11px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/* @AI-GEN:2026-11-18 [FIX] Sonar S7924：浅灰底徽章文字加深，对比度 2.72→5.56:1 */
.chart-type-badge {
  font-size: 11px;
  color: #606266;
  background: #f4f4f5;
  padding: 2px 6px;
  border-radius: 4px;
}
.prop-form {
  margin-top: 4px;
}
.layout-fields {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  width: 100%;
}
.layout-fields label {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #606266;
}
.layout-fields .el-input-number {
  width: 100%;
  min-width: 0;
}
.no-selection-tip {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 60px 0;
  color: #c0c4cc;
  text-align: center;
}
.no-selection-tip p {
  margin-top: 12px;
  font-size: 13px;
  line-height: 1.6;
}

/* 配色方案 */
.color-theme-picker {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
}
.label-bg-preview {
  margin-top: 4px;
}
.label-bg-preview img {
  max-width: 100%;
  max-height: 90px;
  border-radius: 6px;
  border: 1px solid #e4e7ed;
  display: block;
}
.color-theme-item {
  padding: 6px 8px;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 8px;
}
.color-theme-item:hover {
  border-color: var(--ai-color-primary);
}
.color-theme-item.active {
  border-color: var(--ai-color-primary);
  background: #f0fdf4;
}
.theme-preview {
  display: flex;
  gap: 2px;
}
.theme-preview span {
  width: 16px;
  height: 16px;
  border-radius: 3px;
  display: block;
}
.theme-name {
  font-size: 12px;
  color: #606266;
}

/* 过滤条件 */
.filter-editor {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.filter-row {
  display: flex;
  gap: 4px;
  align-items: center;
}

/* 预览使用与画布相同的设计坐标，保证分享前所见即所发 */
:global(.preview-dialog.el-dialog.is-fullscreen) {
  display: flex;
  flex-direction: column;
}
:global(.preview-dialog.el-dialog.is-fullscreen .el-dialog__body) {
  display: flex;
  flex: 1;
  min-height: 0;
  overflow: hidden;
}
.preview-canvas {
  width: 100%;
  height: 100%;
  min-height: 0;
  flex: 1;
  padding: 16px;
  overflow: auto;
  box-sizing: border-box;
}
.preview-viewport {
  position: relative;
  margin: 0 auto;
}
.preview-stage {
  position: absolute;
  left: 0;
  top: 0;
  transform-origin: top left;
  overflow: visible;
  box-shadow: 0 2px 14px rgba(0, 0, 0, 0.18);
}
.preview-chart-card {
  position: absolute;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  border-radius: 8px;
  overflow: hidden;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.15);
}

/* 过滤组件栏 */
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  margin-bottom: 12px;
  background: rgba(255, 255, 255, 0.9);
  border-radius: 6px;
  border: 1px solid #e4e7ed;
}
.filter-bar-item {
  display: flex;
  align-items: center;
  gap: 6px;
}
.filter-bar-label {
  font-size: 12px;
  color: #606266;
  white-space: nowrap;
}

/* 下钻面包屑 */
.drill-breadcrumb {
  display: flex;
  align-items: center;
  padding: 4px 12px;
  margin-bottom: 8px;
  background: rgba(255, 255, 255, 0.8);
  border-radius: 4px;
  font-size: 12px;
}

/* 图表卡片头部操作按钮 */
.chart-header-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

/* 过滤组件管理弹窗 */
.filter-mgmt-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.filter-dataset-picker {
  display: flex;
  align-items: center;
  gap: 2px;
}
.filter-mgmt-hint {
  font-size: 12px;
  color: #909399;
}
.filter-mgmt-row {
  display: flex;
  gap: 6px;
  align-items: center;
  flex-wrap: wrap;
}

/* 交互配置 */
.interaction-collapse {
  border: none;
}
/*AI-GEN:2026-11-10 [NEW] by [GLM] ZR（交互提示条：小字号浅蓝底，替代无效的 Tailwind 类）*/
/* @AI-GEN:2026-11-18 [FIX] Sonar S7924：提示条文字加深，对比度约 2.9→5.5:1 */
.interaction-tip {
  font-size: 12px;
  line-height: 1.6;
  color: #606266;
  background: #f0fdf4;
  border-radius: 4px;
  padding: 6px 8px;
  margin-bottom: 8px;
}
.interaction-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 8px;
  margin-bottom: 8px;
  background: #f9f9fb;
  border-radius: 6px;
}

@media (max-width: 1280px) {
  .editor-toolbar {
    height: auto;
    min-height: 48px;
    flex-wrap: wrap;
    gap: 8px;
    padding: 8px 12px;
  }
  .toolbar-left,
  .toolbar-right {
    min-width: 0;
    flex-wrap: wrap;
  }
  .toolbar-right {
    justify-content: flex-end;
  }
  .left-panel {
    width: 180px;
  }
  .right-panel {
    width: 280px;
  }
}

@media (max-width: 760px) {
  .editor-toolbar {
    align-items: flex-start;
  }
  .toolbar-left,
  .toolbar-right {
    width: 100%;
  }
  .toolbar-right {
    justify-content: flex-start;
  }
  .editor-body {
    overflow-y: auto;
    flex-direction: column;
  }
  .left-panel {
    width: auto;
    max-height: 180px;
    flex-shrink: 0;
  }
  .canvas-area {
    min-height: 360px;
    flex: 1 0 360px;
  }
  .right-panel {
    width: auto;
    max-height: 360px;
    flex-shrink: 0;
  }
}

/*AI-GEN:2026-10-15 [NEW] by [GLM] ZR（静态组件卡片工具条）*/
.component-canvas-card {
  border: 1px dashed transparent;
  position: absolute;
}
.component-canvas-card.selected {
  border-color: var(--ai-color-primary);
}
.component-card-toolbar {
  height: 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  cursor: grab;
  user-select: none;
  color: #cfd8e3;
}
.component-card-toolbar:active {
  cursor: grabbing;
}
.comp-group {
  margin-bottom: 4px;
}
.comp-group-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 6px 4px;
  cursor: pointer;
  border-radius: 4px;
  user-select: none;
}
.comp-group-head:hover {
  background: rgba(22, 163, 74, 0.08);
}
.group-title {
  font-weight: 600;
  font-size: 13px;
}
/* @AI-GEN:2026-11-18 [NEW] by [GLM] ZR 可操作区间可视化：hover 时高亮拖拽区并显示缩放手柄 */
.chart-card:hover .chart-card-header {
  outline: 1px dashed var(--ai-color-primary);
  outline-offset: -2px;
  background-image: none;
}
.component-canvas-card:hover .component-card-toolbar {
  background: var(--el-color-primary-light-9, rgba(64, 158, 255, 0.12));
  outline: 1px dashed var(--ai-color-primary);
  outline-offset: -1px;
  border-radius: 3px;
}
.resize-handle,
.rotate-handle {
  opacity: 0;
  pointer-events: none;
  transition: opacity 0.15s ease;
}
.chart-card:hover > .resize-handle,
.chart-card.selected > .resize-handle,
.chart-card:hover > .rotate-handle,
.chart-card.selected > .rotate-handle {
  opacity: 1;
  pointer-events: auto;
}
/* Tab 容器内的图表锁定位置/尺寸，不展示缩放手柄 */
.chart-in-container .resize-handle {
  display: none;
}
/* @AI-GEN:2026-11-18 [NEW] by [GLM] ZR 表单项问号提示：悬浮说明功能用途 */
.label-with-help {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.form-help-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  border: 1px solid currentColor;
  font-size: 10px;
  line-height: 1;
  color: var(--ai-text-secondary, #909399);
  cursor: help;
  user-select: none;
}
.form-help-icon:hover {
  color: var(--ai-color-primary);
  border-color: var(--ai-color-primary);
}
</style>
