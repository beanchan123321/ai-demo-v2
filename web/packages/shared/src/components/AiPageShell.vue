<template>
  <div
    class="ai-page-shell tm-page"
    :class="{ 'tm-page--analysis': analysis }"
  >
    <PageHeader
      v-if="title"
      :title="title"
      :subtitle="subtitle"
      :badge="badge"
      :breadcrumb="breadcrumb"
    >
      <template #actions>
        <slot name="header-actions" />
      </template>
    </PageHeader>
    <slot />
  </div>
</template>

<script setup>
import PageHeader from './PageHeader.vue';

defineProps({
  title: { type: String, default: '' },
  subtitle: { type: String, default: '' },
  badge: { type: String, default: '' },
  breadcrumb: { type: Array, default: () => [] },
  analysis: { type: Boolean, default: false }
});
</script>

<style scoped>
.ai-page-shell :deep(.tm-card),
.ai-page-shell :deep(.ai-card-tech) {
  border-radius: var(--ai-radius-card, 0);
}
</style>
