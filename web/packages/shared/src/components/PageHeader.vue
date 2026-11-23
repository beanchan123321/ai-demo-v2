<template>
  <header class="page-header">
    <div class="page-header__main">
      <div class="page-header__title-row">
        <h1 class="page-header__title">
          {{ title }}
        </h1>
        <span
          v-if="badge"
          class="page-header__badge"
        >{{ badge }}</span>
      </div>
      <p
        v-if="subtitle"
        class="page-header__subtitle"
      >
        {{ subtitle }}
      </p>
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
})
</script>

<style scoped>
/* Figma 108:82：标题 24/34 Bold、副标题 14/22、间距 6、块高 68 */
.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  min-height: 68px;
}

.page-header__main {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.page-header__title-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.page-header__title {
  margin: 0;
  font-size: 24px;
  line-height: 34px;
  font-weight: 700;
  letter-spacing: 0;
  color: var(--ink-900);
}

.page-header__badge {
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 12px;
  line-height: 18px;
  color: var(--brand-600);
  background: var(--brand-50);
  border: 1px solid var(--brand-100);
}

.page-header__subtitle {
  margin: 0;
  font-size: 14px;
  line-height: 22px;
  color: var(--ink-500);
}

.page-header__actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

@media (width <= 900px) {
  .page-header {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>

