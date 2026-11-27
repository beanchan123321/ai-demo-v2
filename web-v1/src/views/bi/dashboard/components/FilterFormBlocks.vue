<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S3776 loadDistinctOptions 拆行键解析/选项构建纯函数-->
<!--@AI-GEN:2026-11-17 [FIX] by [GLM] CHB OCR：distinct 取数补请求序号，切换字段/数据集丢弃过期响应，loading 只由最新请求复位-->
<!--AI-GEN:2026-10-22 [NEW] by [GLM] ZR（表单类过滤组件：下拉查询/日期范围/数据钻取，画布可拖放）-->
<template>
  <div class="filter-form-block" :style="{ pointerEvents: 'auto' }">
    <!-- 下拉查询 -->
    <template v-if="comp.type === 'filter-select'">
      <div class="ffb-label">{{ comp.props.label }}</div>
      <el-select
        :model-value="modelValue"
        :multiple="!!comp.props.multiple"
        collapse-tags
        clearable
        filterable
        size="small"
        :loading="optionsLoading"
        :placeholder="comp.props.label || '请选择'"
        style="width: 100%"
        @update:model-value="v => emitValue(v)"
      >
        <el-option
          v-for="opt in resolvedOptions"
          :key="String(opt.value)"
          :label="opt.label || opt.value"
          :value="opt.value"
        />
      </el-select>
    </template>

    <!-- 日期范围 -->
    <template v-else-if="comp.type === 'filter-daterange'">
      <div class="ffb-label">{{ comp.props.label }}</div>
      <!--@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 时间组件全站统一：占位改「开始时间/结束时间」（CTL-04）-->
      <el-date-picker
        :model-value="modelValue"
        type="daterange"
        value-format="YYYY-MM-DD"
        size="small"
        range-separator="至"
        start-placeholder="开始时间"
        end-placeholder="结束时间"
        style="width: 100%"
        @update:model-value="v => emitValue(v)"
      />
    </template>

    <!-- 数据钻取 -->
    <template v-else-if="comp.type === 'filter-drill'">
      <div class="ffb-label">{{ comp.props.label }}</div>
      <el-select
        :model-value="drillLevel"
        size="small"
        style="width: 100%; margin-bottom: 4px"
        placeholder="下钻层级"
        @update:model-value="v => (drillLevel = v)"
      >
        <el-option v-for="(lv, li) in levelOptions" :key="li" :label="lv.label || '层级 ' + (li + 1)" :value="li" />
      </el-select>
      <el-input v-model="drillValue" size="small" placeholder="层级值" style="margin-bottom: 4px" />
      <el-button
        type="primary"
        size="small"
        style="width: 100%"
        :disabled="!targetChart || drillValue === ''"
        @click="triggerDrill"
      >
        应用下钻
      </el-button>
    </template>
  </div>
</template>

<script setup>
//@AI-GEN:2026-10-22 [NEW] by [GLM] ZR（画布表单过滤组件：选值 emit filter-change 由父容器应用；数据钻取直调目标图表下钻）
import { ref, computed, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { getDatasetFields, getDatasetById } from '@/api/warehouse';

const props = defineProps({
  comp: { type: Object, required: true },
  panelId: { type: [String, Number], default: null },
  // 父容器受控值（filter-select/filter-daterange）
  modelValue: { type: [String, Number, Array], default: undefined },
  // 数据钻取：目标图表对象（含 drillConfig），由父容器传入
  targetChart: { type: Object, default: null }
});
const emit = defineEmits(['update:modelValue', 'filter-change', 'drill-trigger']);

// ── 下拉选项：manual=手动枚举；distinct=数据集字段去重值 ──
const distinctOptions = ref([]);
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈（distinct 取数期间下拉自带 :loading，消费方含 ViewPanel/ComponentBlock/Editor，不能只靠父级容器）
const optionsLoading = ref(false);
/** distinct 取数请求序号：快速切换字段/数据集时丢弃过期响应，loading 只由最新请求复位（OCR medium） */
let distinctReqSeq = 0;
//@AI-GEN:2026-11-10 [FIX] by [GLM] ZR（字段去重选项改 watch 即时重载：此前仅 onMounted 读取一次，属性面板切换选项模式/换绑数据集/换字段后下拉永远空白）
// @AI-GEN:2026-11-18 [FIX] Sonar S3776 loadDistinctOptions 认知复杂度超限：行键解析/选项构建拆为纯函数（行为不变）
/**
 * 去重取值键回退匹配（自 loadDistinctOptions 拆出）：预览行键可能是别名(name)/源字段名(originName)，
 * 固定取 row[fieldName] 在两者不一致时全部 miss → 下拉"无数据"；改为按候选键在行键中回退匹配。
 * //@AI-GEN:2026-11-10 [FIX] by [GLM] ZR
 */
const resolveDistinctRowKey = (rows, keyCandidates) => {
  const firstRow = rows[0] || {};
  const rowKey =
    Object.keys(firstRow).find(k =>
      keyCandidates.some(c => String(c).toLowerCase() === String(k).toLowerCase())
    ) ||
    keyCandidates.find(c => c in firstRow) ||
    null;
  if (!rowKey && rows.length > 0) {
    console.warn('[FilterSelect] 去重字段键未命中预览行键', {
      keyCandidates,
      rowKeys: Object.keys(firstRow).slice(0, 12)
    });
  }
  return rowKey;
};

/** 按取值键构建去重选项（自 loadDistinctOptions 拆出） */
const buildDistinctOptions = (rows, rowKey) => {
  const seen = new Set();
  return rowKey
    ? rows
        .map(r => r[rowKey])
        .filter(v => v != null && v !== '' && !seen.has(String(v)))
        .map(v => {
          seen.add(String(v));
          return { label: String(v), value: v };
        })
    : [];
};

const loadDistinctOptions = async () => {
  if (props.comp.type !== 'filter-select') return;
  if (props.comp.props?.optionsMode === 'distinct' && props.comp.props?.datasetId && props.comp.props?.fieldName) {
    const seq = ++distinctReqSeq;
    optionsLoading.value = true;
    try {
      const [dsRes, fieldRes] = await Promise.all([
        getDatasetById(props.comp.props.datasetId),
        getDatasetFields(props.comp.props.datasetId)
      ]);
      const ds = dsRes.data || {};
      const field = (fieldRes.data || []).find(f => (f.originName || f.name) === props.comp.props.fieldName);
      if (ds.datasourceId && ds.type && field) {
        const { default: request } = await import('@/utils/request');
        //@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（裸调取数预览豁免遮罩，反馈=本组件下拉 optionsLoading + 父级容器 loading）
        const res = await request({
          url: '/warehouse/dataset/preview',
          method: 'post',
          processing: false,
          data: {
            datasourceId: ds.datasourceId,
            type: ds.type,
            info: ds.info,
            dorisTable: ds.dorisTable,
            tableId: props.comp.props.datasetId,
            pageNum: 1,
            pageSize: 1000
          }
        });
        const rows = res.data?.rows || [];
        const keyCandidates = [
          ...new Set([props.comp.props.fieldName, field?.originName, field?.name].filter(Boolean))
        ];
        const rowKey = resolveDistinctRowKey(rows, keyCandidates);
        if (seq !== distinctReqSeq) return; // 已切换字段/数据集：丢弃过期响应
        distinctOptions.value = buildDistinctOptions(rows, rowKey);
      }
    } catch (e) {
      console.error('[FilterSelect] distinct options failed', e);
    } finally {
      if (seq === distinctReqSeq) optionsLoading.value = false;
    }
  }
};
watch(
  () => [props.comp.props?.optionsMode, props.comp.props?.datasetId, props.comp.props?.fieldName],
  () => {
    distinctOptions.value = [];
    loadDistinctOptions();
  },
  { immediate: true }
);

const resolvedOptions = computed(() => {
  if (props.comp.props?.optionsMode === 'distinct') return distinctOptions.value;
  return (props.comp.props?.options || []).filter(o => o.label || o.value);
});

const emitValue = v => {
  emit('update:modelValue', v);
  emit('filter-change', {
    datasetId: props.comp.props?.datasetId,
    fieldName: props.comp.props?.fieldName,
    operator: Array.isArray(v) ? 'in' : '=',
    value: Array.isArray(v) ? v : (v ?? '')
  });
};

// ── 数据钻取 ──
const drillLevel = ref(0);
const drillValue = ref('');
const levelOptions = computed(() => {
  if (!props.targetChart) return [];
  try {
    const arr = props.targetChart.drillConfig ? JSON.parse(props.targetChart.drillConfig) : [];
    return (Array.isArray(arr) ? arr : []).filter(d => d.field);
  } catch {
    return [];
  }
});
const targetChart = computed(() => props.targetChart);
const triggerDrill = () => {
  const field = levelOptions.value[drillLevel.value]?.field;
  if (!field || drillValue.value === '') {
    ElMessage.warning('请填写层级值');
    return;
  }
  emit('drill-trigger', {
    chartId: props.targetChart?.id,
    field,
    value: drillValue.value,
    label: levelOptions.value[drillLevel.value]?.label || field
  });
};
</script>

<style scoped>
.filter-form-block {
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 4px;
  padding: 6px 8px;
  box-sizing: border-box;
}
.ffb-label {
  font-size: 12px;
  color: #909399;
}
</style>
