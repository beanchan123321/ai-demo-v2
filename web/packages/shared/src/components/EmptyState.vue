<template>
  <div class="empty-state">
    <div class="empty-state__orb">
      <el-icon :size="26">
        <Files />
      </el-icon>
    </div>
    <p class="empty-state__title">
      {{ title }}
    </p>
    <p class="empty-state__desc">
      {{ description }}
    </p>
    <slot />
  </div>
</template>

<script setup>
import { Files } from '@element-plus/icons-vue'

defineProps({
  title: { type: String, default: '暂无数据' },
  description: { type: String, default: '调整筛选条件后重试，或先创建一条记录。' }
})
</script>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 48px 16px;
  text-align: center;
}

.empty-state__orb {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 64px;
  height: 64px;
  margin-bottom: 8px;
  border-radius: 50%;
  color: var(--brand-500);
  background: radial-gradient(circle at 30% 30%, #fff, var(--brand-50));
  box-shadow: 0 12px 30px -18px rgb(37 99 235 / 55%);
}

.empty-state__title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}

.empty-state__desc {
  margin: 0;
  font-size: 12px;
  color: var(--ink-500);
}
</style>
