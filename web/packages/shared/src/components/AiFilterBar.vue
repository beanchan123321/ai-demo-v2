<template>
  <el-card
    shadow="never"
    class="ai-filter-bar tm-card ai-card-tech"
  >
    <div class="ai-filter-bar__row">
      <el-form
        :inline="true"
        :model="model"
        class="filter-bar filter-bar--form"
        @submit.prevent="emit('search')"
      >
        <slot :collapsed="collapsed" />
        <el-form-item v-if="collapsible">
          <el-button
            link
            type="primary"
            @click="toggleCollapsed"
          >
            {{ collapsed ? '展开' : '收起' }}
          </el-button>
        </el-form-item>
      </el-form>
      <div
        v-if="$slots.actions"
        class="ai-filter-bar__actions"
      >
        <slot name="actions" />
      </div>
    </div>
    <Transition name="ai-collapse">
      <div
        v-if="$slots.chips"
        class="ai-filter-chips ai-filter-bar__chips"
      >
        <slot name="chips" />
      </div>
    </Transition>
  </el-card>
</template>

<script setup>
import { onBeforeUnmount, ref, watch } from 'vue';

const props = defineProps({
  model: { type: Object, default: () => ({}) },
  collapsible: { type: Boolean, default: false },
  defaultCollapsed: { type: Boolean, default: true },
  autoSearchDelay: { type: Number, default: 300 }
});

const emit = defineEmits(['search', 'reset', 'update:collapsed']);
const collapsed = ref(props.defaultCollapsed);
let debounceTimer = null;

function serializeFilterFields(obj) {
  if (!obj || typeof obj !== 'object') return '';
  const filtered = {};
  for (const [k, v] of Object.entries(obj)) {
    if (k === 'pageNum' || k === 'pageSize' || k === 'page' || k === 'size') continue;
    filtered[k] = v;
  }
  return JSON.stringify(filtered);
}

watch(
  () => serializeFilterFields(props.model),
  (nextVal, prevVal) => {
    if (prevVal === undefined || nextVal === prevVal) return;
    if (debounceTimer) clearTimeout(debounceTimer);
    debounceTimer = setTimeout(() => {
      emit('search');
    }, props.autoSearchDelay);
  }
);

onBeforeUnmount(() => {
  if (debounceTimer) clearTimeout(debounceTimer);
});

function toggleCollapsed() {
  collapsed.value = !collapsed.value;
  emit('update:collapsed', collapsed.value);
}
</script>

<style scoped>
.ai-filter-bar__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.ai-filter-bar__row :deep(.el-form-item) {
  margin-bottom: 0;
}

.ai-filter-bar__actions {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.ai-filter-bar__chips {
  margin-top: 8px;
}
</style>
