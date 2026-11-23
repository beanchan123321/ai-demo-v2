<template>
  <div class="standalone-app">
    <router-view />
  </div>
</template>

<style>
.standalone-app {
  min-height: 100vh;
  padding: 24px;
  background: var(--surface-page);
}

@media (width <= 900px) {
  .standalone-app {
    padding: 12px;
  }
}
</style>
