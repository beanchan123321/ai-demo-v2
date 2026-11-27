<!-- @AI-GEN:2026-11-24 [NEW] by [Codex] ADV-129 - 页头组件（V1 风格，供微服务管理页复用） -->
<template>
  <header class="page-header">
    <div class="page-header__main">
      <nav v-if="breadcrumb && breadcrumb.length" class="page-header__breadcrumb" aria-label="面包屑">
        <span v-for="(item, idx) in breadcrumb" :key="idx" class="crumb">
          {{ item }}<span v-if="idx < breadcrumb.length - 1" class="crumb-sep">/</span>
        </span>
      </nav>
      <div class="page-header__title-row">
        <h1 class="page-header__title">{{ title }}</h1>
        <span v-if="badge" class="page-header__badge">{{ badge }}</span>
      </div>
      <p v-if="subtitle" class="page-header__subtitle">{{ subtitle }}</p>
    </div>
    <div class="page-header__actions">
      <slot name="actions" />
    </div>
  </header>
</template>

<script setup>
defineProps({
  title: { type: String, required: true },
  subtitle: { type: String, default: '' },
  badge: { type: String, default: '' },
  breadcrumb: { type: Array, default: () => [] }
});
</script>

<style scoped>
.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
}

.page-header__main {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.page-header__breadcrumb {
  display: flex;
  align-items: center;
  font-size: 13px;
  color: var(--ai-text-secondary);
}

.crumb-sep {
  margin: 0 6px;
  color: var(--ai-text-faint);
}

.page-header__title-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.page-header__title {
  margin: 0;
  font-size: 22px;
  font-weight: 700;
  color: var(--ai-text-primary);
}

.page-header__badge {
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 12px;
  color: var(--ai-color-primary-strong);
  background: var(--ai-color-primary-bg);
  border: 1px solid var(--ai-color-primary-soft);
}

.page-header__subtitle {
  margin: 0;
  font-size: 14px;
  color: var(--ai-text-secondary);
}
</style>
