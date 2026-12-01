<template>
  <div class="standalone-app">
    <router-view v-slot="{ Component }">
      <transition
        name="ai-fade-slide"
        mode="out-in"
      >
        <component :is="Component" />
      </transition>
    </router-view>
  </div>
</template>

<style>
.standalone-app {
  min-height: 100vh;
  padding: 24px;
  background: var(--ai-bg-page);
}
</style>
