<template>
  <!-- Leaf menu item (no children or empty children) -->
  <el-menu-item v-if="!hasChildren" :index="menu.path">
    <el-icon v-if="menu.icon"><component :is="iconOf(menu.icon)" /></el-icon>
    <template #title>{{ menu.menuName }}</template>
  </el-menu-item>
  <!-- Sub menu with children -->
  <el-sub-menu v-else :index="menu.path || String(menu.id)">
    <template #title>
      <el-icon v-if="menu.icon"><component :is="iconOf(menu.icon)" /></el-icon>
      <span>{{ menu.menuName }}</span>
    </template>
    <sidebar-menu-item v-for="child in menu.children" :key="child.id" :menu="child" />
  </el-sub-menu>
</template>

<script setup>
import { computed } from 'vue';
import { resolveIcon } from '@web/shared/src/icons';

// sys_menu.icon 为字符串，按名称解析已注册图标；未注册时回退 Menu，避免菜单图标空白
const iconOf = name => resolveIcon(name);

const props = defineProps({
  menu: {
    type: Object,
    required: true
  }
});

const hasChildren = computed(() => {
  return props.menu.children && props.menu.children.length > 0;
});
</script>
