/**
 * 统一 ECharts 入口：只注册项目用到的图表类型与组件。
 *
 * 背景：此前 7 处 `import * as echarts from 'echarts'` / `await import('echarts')`
 * 引入完整包（约 1.1MB，无法 tree-shake）。这里改走 echarts/core 按需注册，
 * 新增图表类型时必须同步在下方 use() 中补充，否则运行时该系列不渲染。
 */
import * as echarts from 'echarts/core';
import {
  BarChart,
  LineChart,
  PieChart,
  GaugeChart,
  ScatterChart,
  FunnelChart,
  RadarChart,
  MapChart,
  TreemapChart,
  SunburstChart,
  GraphChart
} from 'echarts/charts';
import {
  GridComponent,
  TooltipComponent,
  LegendComponent,
  TitleComponent,
  DatasetComponent,
  TransformComponent,
  MarkLineComponent,
  MarkPointComponent,
  VisualMapComponent,
  GeoComponent,
  GraphicComponent,
  RadarComponent
} from 'echarts/components';
import { CanvasRenderer } from 'echarts/renderers';

echarts.use([
  BarChart,
  LineChart,
  PieChart,
  GaugeChart,
  ScatterChart,
  FunnelChart,
  RadarChart,
  MapChart,
  TreemapChart,
  SunburstChart,
  GraphChart,
  GridComponent,
  TooltipComponent,
  LegendComponent,
  TitleComponent,
  DatasetComponent,
  TransformComponent,
  MarkLineComponent,
  MarkPointComponent,
  VisualMapComponent,
  GeoComponent,
  GraphicComponent,
  RadarComponent,
  CanvasRenderer
]);

export default echarts;
export { echarts };
