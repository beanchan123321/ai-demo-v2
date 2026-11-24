<!-- //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 大屏预览弹窗：驾驶舱列表"眼睛"与详情弹窗"预览"共用，
     真实渲染画布（PanelCanvasRenderer fit 模式 + 图表取数），不再跳转编辑器界面 -->
<template>
  <el-dialog
    v-model="visible"
    :title="'预览 - ' + (panel?.name || '')"
    fullscreen
    append-to-body
    destroy-on-close
    class="panel-preview-dialog"
  >
    <div class="preview-stage" v-loading="loading">
      <PanelCanvasRenderer v-if="panelData" :panel="panelData" mode="fit" :fetch-data="true" />
      <el-empty v-else-if="!loading" description="暂无画布内容" />
    </div>
  </el-dialog>
</template>

<script setup>
/**
 * 大屏预览弹窗 —— 不进编辑器的真实渲染预览。
 *
 * 通过 /bi/panel/detail 加载（后端读守卫：已发布按发布范围、草稿仅创建者），图表数据
 * 由 PanelCanvasRenderer 内部走 /bi/chart/data（同首页驾驶舱取数链路）。
 */
import { computed, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { getPanelById } from '@/api/bi';
import PanelCanvasRenderer from './PanelCanvasRenderer.vue';

const props = defineProps({
  /** 列表卡片/详情行数据（含 id/name/status/canEdit） */
  panel: { type: Object, default: null }
});
const emit = defineEmits(['update:panel']);

const visible = computed({
  get: () => !!props.panel,
  set: value => {
    if (!value) emit('update:panel', null);
  }
});

const loading = ref(false);
const panelData = ref(null);

const load = async () => {
  if (!props.panel?.id) return;
  loading.value = true;
  panelData.value = null;
  try {
    const res = await getPanelById(props.panel.id);
    panelData.value = res.data;
  } catch (e) {
    console.error(e);
    ElMessage.error('加载驾驶舱预览失败');
  } finally {
    loading.value = false;
  }
};

watch(
  () => props.panel?.id,
  id => {
    if (id) load();
  }
);
</script>

<style scoped>
.preview-stage {
  height: 100%;
  overflow: auto;
  background: #131e3a;
}
</style>
