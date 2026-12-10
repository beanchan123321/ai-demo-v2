<template>
  <span
    ref="rootRef"
    class="ai-table-actions"
    :class="{ 'is-menu-open': menuOpen }"
  >
    <template
      v-for="item in layout.visible"
      :key="keyOf(item)"
    >
      <el-tooltip
        v-if="item.disabled && item.disabledReason"
        :content="item.disabledReason"
        placement="top"
      >
        <el-button
          class="ai-btn-ghost"
          :class="buttonToneClass(item)"
          :disabled="true"
          :loading="!!item.loading"
          @click="emitAction(item)"
        >
          <el-icon v-if="item.icon"><component :is="item.icon" /></el-icon>
          {{ item.label }}
        </el-button>
      </el-tooltip>
      <el-button
        v-else
        class="ai-btn-ghost"
        :class="buttonToneClass(item)"
        :disabled="!!item.disabled"
        :loading="!!item.loading"
        @click="emitAction(item)"
      >
        <el-icon v-if="item.icon"><component :is="item.icon" /></el-icon>
        {{ item.label }}
      </el-button>
    </template>
    <el-dropdown
      v-if="layout.hasMenu && !isMobile"
      trigger="click"
      popper-class="ai-table-actions__menu"
      @command="onCommand"
      @visible-change="onVisibleChange"
    >
      <el-button
        class="ai-btn-ghost ai-btn-ghost--primary ai-table-actions__more"
        aria-haspopup="menu"
        :aria-expanded="menuOpen"
      >
        <span>更多</span>
      </el-button>
      <template #dropdown>
        <el-dropdown-menu>
          <template
            v-for="(group, groupIndex) in layout.menuGroups"
            :key="group.key"
          >
            <el-dropdown-item
              v-for="item in group.items"
              :key="keyOf(item)"
              :command="keyOf(item)"
              :disabled="!!item.disabled"
              :class="{ 'is-danger': item.danger }"
            >
              <el-tooltip
                v-if="item.disabled && item.disabledReason"
                :content="item.disabledReason"
                placement="top"
              >
                <span class="ai-table-actions__menu-item">
                  {{ item.label }}
                </span>
              </el-tooltip>
              <span
                v-else
                class="ai-table-actions__menu-item"
              >
                {{ item.label }}
              </span>
            </el-dropdown-item>
            <div
              v-if="groupIndex < layout.menuGroups.length - 1"
              class="ai-table-actions__separator"
            />
          </template>
        </el-dropdown-menu>
      </template>
    </el-dropdown>
    <el-button
      v-else-if="layout.hasMenu && isMobile"
      class="ai-btn-ghost ai-btn-ghost--primary ai-table-actions__more"
      @click="sheetOpen = true"
    >
      <span>更多</span>
    </el-button>
    <AiMobileActionSheet
      v-if="isMobile"
      v-model="sheetOpen"
      :actions="layout.menu"
      @select="emitAction"
    />
  </span>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { ElButton, ElDropdown, ElDropdownItem, ElDropdownMenu, ElIcon, ElTooltip } from 'element-plus';
import { computeTableActionLayout } from '../utils/tableActions';
import { useIsMobile } from '../composables/useIsMobile';
import AiMobileActionSheet from './AiMobileActionSheet.vue';

const props = defineProps({
  actions: { type: Array, default: () => [] },
  viewportWidth: { type: Number, default: null },
  maxVisible: { type: [Number, String], default: 'auto' }
});

const emit = defineEmits(['action', 'menu-open-change']);

const rootRef = ref(null);
const windowWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1280);
const menuOpen = ref(false);
const sheetOpen = ref(false);
const { isMobile } = useIsMobile();
let resizeTimer = null;

const layout = computed(() => computeTableActionLayout(props.actions, {
  viewportWidth: props.viewportWidth ?? windowWidth.value,
  maxVisible: isMobile.value ? 2 : props.maxVisible
}));

const itemIndex = computed(() => new Map(
  [...layout.value.visible, ...layout.value.menu].map(item => [keyOf(item), item])
));

function keyOf(item) {
  return item?.key ?? item?.id ?? item?.label ?? item?.handler?.name ?? '';
}

const MUTABLE_ACTION_RE = /^(编辑|修改|更新|通过|提交|上传|新建|新增|分配|设置|绑定|启用|停用|发布|同步|测连|测试|保存|重置|导出|导入|回滚|配置|处理|标记|解锁|重跑|启动|停止)/;

function buttonToneClass(item) {
  if (item?.danger || item?.tone === 'danger') return 'ai-btn-ghost--danger';
  if (item?.tone === 'primary' || item?.editable === true || MUTABLE_ACTION_RE.test(String(item?.label || '').trim())) {
    return 'ai-btn-ghost--primary';
  }
  return '';
}

function onCommand(key) {
  const item = itemIndex.value.get(key);
  if (item && !item.disabled) emitAction(item);
}

function emitAction(item) {
  if (item.disabled) return;
  emit('action', item);
  item.handler?.(item);
}

function onVisibleChange(open) {
  menuOpen.value = open;
  emit('menu-open-change', open);
}

function handleResize() {
  if (resizeTimer) clearTimeout(resizeTimer);
  resizeTimer = setTimeout(() => {
    windowWidth.value = window.innerWidth;
  }, 150);
}

onMounted(() => {
  if (typeof window === 'undefined') return;
  window.addEventListener('resize', handleResize);
});

onBeforeUnmount(() => {
  if (typeof window === 'undefined') return;
  window.removeEventListener('resize', handleResize);
  if (resizeTimer) clearTimeout(resizeTimer);
});
</script>
