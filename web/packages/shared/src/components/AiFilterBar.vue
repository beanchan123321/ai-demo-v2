<template>
  <el-card
    shadow="never"
    class="ai-filter-bar tm-card ai-card-tech"
  >
    <!-- 桌面端（>= 768px）：保持原有纯条件驱动 + 300ms 自动防抖 -->
    <div v-if="!isMobile" class="ai-filter-bar__row">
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

    <!-- 移动端（< 768px）：顶部仅保留搜索框 + 筛选按钮（带已选角标），其余进底部弹层确认再查询 -->
    <div v-else class="ai-filter-bar__mobile">
      <div class="ai-filter-bar__mobile-top">
        <div class="ai-filter-bar__mobile-search">
          <slot name="mobile-search">
            <el-input
              v-if="hasSearchKey"
              :model-value="model[mobileSearchKey]"
              :placeholder="mobileSearchPlaceholder"
              clearable
              @update:model-value="onMobileSearchInput"
              @keyup.enter="emit('search')"
              @clear="emit('search')"
            />
          </slot>
        </div>
        <el-badge
          v-if="hasExtraFilters"
          :value="activeFilterCount"
          :hidden="!activeFilterCount"
        >
          <el-button class="ai-btn-secondary" @click="filterSheetOpen = true">
            筛选
          </el-button>
        </el-badge>
      </div>
      <div v-if="$slots.actions" class="ai-filter-bar__mobile-actions">
        <slot name="actions" />
      </div>
      <AiMobileFilterSheet
        v-if="hasExtraFilters"
        v-model="filterSheetOpen"
        :title="mobileTitle"
        @reset="onMobileReset"
        @confirm="emit('search')"
      >
        <el-form
          :model="model"
          label-position="top"
          class="ai-filter-bar__sheet-form"
          @submit.prevent="onMobileSheetSubmit"
        >
          <slot name="mobile-filters">
            <slot :collapsed="false" />
          </slot>
        </el-form>
      </AiMobileFilterSheet>
    </div>

    <Transition name="ai-collapse">
      <div
        v-if="$slots.chips"
        class="ai-filter-chips ai-filter-bar__chips"
      >
        <slot name="chips" />
        <el-button
          v-if="isMobile && activeFilterCount > 0"
          link
          type="primary"
          size="small"
          @click="onMobileReset"
        >
          清空
        </el-button>
      </div>
    </Transition>
  </el-card>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, useSlots, watch } from 'vue';
import { useIsMobile } from '../composables/useIsMobile';
import AiMobileFilterSheet from './AiMobileFilterSheet.vue';

const props = defineProps({
  model: { type: Object, default: () => ({}) },
  collapsible: { type: Boolean, default: false },
  defaultCollapsed: { type: Boolean, default: true },
  autoSearchDelay: { type: Number, default: 300 },
  mobileSearchKey: { type: String, default: 'keyword' },
  mobileSearchPlaceholder: { type: String, default: '搜索关键词' },
  activeFilterCount: { type: Number, default: 0 },
  mobileTitle: { type: String, default: '筛选条件' }
});

const emit = defineEmits(['search', 'reset', 'update:collapsed']);
const slots = useSlots();
const { isMobile } = useIsMobile();
const collapsed = ref(props.defaultCollapsed);
const filterSheetOpen = ref(false);
let debounceTimer = null;

const hasSearchKey = computed(() => props.model && props.mobileSearchKey in props.model);
const hasExtraFilters = computed(() => Boolean(slots['mobile-filters'] || slots.default));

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
    if (isMobile.value) return;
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

function onMobileSearchInput(val) {
  if (props.model && typeof props.model === 'object') {
    Reflect.set(props.model, props.mobileSearchKey, val);
  }
}

function onMobileReset() {
  emit('reset');
  emit('search');
}

function onMobileSheetSubmit() {
  filterSheetOpen.value = false;
  emit('search');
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

.ai-filter-bar__mobile {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.ai-filter-bar__mobile-top {
  display: flex;
  align-items: center;
  gap: 8px;
}

.ai-filter-bar__mobile-search {
  flex: 1;
  min-width: 0;
}

.ai-filter-bar__mobile-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.ai-filter-bar__sheet-form :deep(.el-form-item) {
  margin-bottom: 14px;
  width: 100%;
}

.ai-filter-bar__sheet-form :deep(.el-select),
.ai-filter-bar__sheet-form :deep(.el-input),
.ai-filter-bar__sheet-form :deep(.el-date-editor) {
  width: 100% !important;
}
</style>
