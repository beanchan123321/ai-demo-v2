<template>
  <section class="filter-bar panel-card">
    <div class="filter-bar__fields">
      <slot />
      <div class="filter-bar__actions">
        <el-button
          type="primary"
          class="filter-bar__search"
          :loading="loading"
          @click="$emit('search')"
        >
          <el-icon :size="16">
            <Search />
          </el-icon>
          <span>搜索</span>
        </el-button>
        <el-button
          class="filter-bar__reset"
          @click="$emit('reset')"
        >
          <el-icon :size="16">
            <RefreshLeft />
          </el-icon>
          <span>重置</span>
        </el-button>
        <slot name="extra" />
      </div>
    </div>
  </section>
</template>

<script setup>
import { Search, RefreshLeft } from '@element-plus/icons-vue'

defineProps({ loading: { type: Boolean, default: false } })
defineEmits(['search', 'reset'])
</script>

<style scoped>
/* Figma 47:193：白底 / 边框 #e2e8f0 / 圆角 14 / padding 16 / 高 68，按钮紧跟末个字段 */
.filter-bar {
  min-height: 68px;
  padding: 16px;
}

.filter-bar__fields {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px 16px;
}

.filter-bar__fields :deep(.el-input),
.filter-bar__fields :deep(.el-select) {
  width: 200px;
}

.filter-bar__fields :deep(.el-form-item) {
  margin: 0;
}

.filter-bar__fields :deep(.el-form-item__label) {
  font-size: 14px;
  color: var(--neutral-strong);
  padding-right: 12px;
}

.filter-bar__actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.filter-bar__search,
.filter-bar__reset {
  height: 32px;
  padding: 0 12px;
  font-size: 14px;
  font-weight: 500;
  border-radius: var(--radius-sm);
}

.filter-bar__search {
  min-width: 102px;
  gap: 6px;
  color: #fff;
  background: var(--brand-500);
  border: 1px solid var(--brand-500);
  box-shadow: none;
}

.filter-bar__search:hover {
  background: var(--brand-600);
  border-color: var(--brand-600);
}

.filter-bar__reset {
  min-width: 76px;
  gap: 6px;
  font-weight: 400;
  color: var(--neutral-strong);
  background: #fff;
  border: 1px solid var(--border-strong);
}

.filter-bar__reset:hover {
  color: var(--brand-600);
  background: var(--brand-50);
  border-color: var(--brand-500);
}

@media (width <= 900px) {
  .filter-bar__fields :deep(.el-input),
  .filter-bar__fields :deep(.el-select) {
    width: 100%;
  }
}
</style>

