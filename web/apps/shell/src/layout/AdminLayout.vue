<template>
  <div
    class="admin-layout"
    :class="{ 'is-collapsed': collapsed, 'is-home': isHome, 'is-warehouse': isWarehouse }"
  >
    <aside class="sidebar">
      <div
        class="brand"
        @click="router.push('/home')"
      >
        <span
          class="brand__logo"
          :class="{ 'is-mark': collapsed }"
        >
          <img
            :src="logoUrl"
            alt="企业智能中枢"
          >
        </span>
      </div>

      <nav class="nav">
        <div
          v-for="group in visibleGroups"
          :key="group.key"
          class="nav__group"
        >
          <button
            class="nav__group-title"
            :class="{ active: isGroupActive(group) }"
            :title="group.name"
            @click="toggle(group.key)"
          >
            <span class="nav__icon">
              <el-icon :size="16"><component :is="icons[group.icon]" /></el-icon>
            </span>
            <span
              v-show="!collapsed"
              class="nav__label"
            >{{ group.name }}</span>
            <el-icon
              v-show="!collapsed"
              class="nav__chevron"
              :class="{ open: opened[group.key] }"
              :size="16"
            >
              <ArrowDown />
            </el-icon>
          </button>
          <transition name="nav-expand">
            <div
              v-show="opened[group.key] || collapsed"
              class="nav__items"
            >
              <button
                v-for="item in group.items"
                :key="item.path"
                class="nav__item"
                :class="{ active: route.path === item.path }"
                :title="item.name"
                @click="router.push(item.path)"
              >
                <span class="nav__icon">
                  <el-icon :size="16"><component :is="itemIcon(item)" /></el-icon>
                </span>
                <span
                  v-show="!collapsed"
                  class="nav__label"
                >{{ item.name }}</span>
                <span
                  v-if="!collapsed && item.badge"
                  class="nav__badge"
                >{{ item.badge }}</span>
              </button>
            </div>
          </transition>
        </div>
      </nav>
    </aside>

    <div class="main-area">
      <header class="topbar">
        <div class="topbar__left">
          <button
            class="fold-btn"
            aria-label="折叠菜单"
            @click="collapsed = !collapsed"
          >
            <el-icon :size="20">
              <Expand v-if="collapsed" />
              <Fold v-else />
            </el-icon>
          </button>
          <nav
            class="crumb"
            aria-label="面包屑"
          >
            <span class="crumb__item">首页</span>
            <template v-if="!isHome">
              <span class="crumb__sep">/</span>
              <span class="crumb__item">{{ groupName }}</span>
              <span class="crumb__sep">/</span>
              <span class="crumb__item">{{ route.meta?.title || '概览' }}</span>
            </template>
          </nav>
        </div>

        <div class="topbar__right">
          <el-popover
            placement="bottom-end"
            :width="260"
            trigger="click"
          >
            <template #reference>
              <button
                class="icon-btn icon-btn--launcher"
                aria-label="应用切换"
              >
                <el-icon :size="18">
                  <Grid />
                </el-icon>
              </button>
            </template>
            <div class="launcher">
              <div
                v-for="group in visibleGroups"
                :key="group.key"
                class="launcher__group"
              >
                <p class="launcher__title">
                  {{ group.name }}
                </p>
                <button
                  v-for="item in group.items"
                  :key="item.path"
                  class="launcher__item"
                  @click="router.push(item.path)"
                >
                  {{ item.name }}
                </button>
              </div>
            </div>
          </el-popover>

          <el-popover
            placement="bottom-end"
            :width="340"
            trigger="click"
            @show="loadMessages"
          >
            <template #reference>
              <button
                class="icon-btn icon-btn--bell"
                aria-label="系统消息"
              >
                <el-icon :size="18">
                  <Bell />
                </el-icon>
                <span
                  v-if="unread"
                  class="badge"
                >{{ unread }}</span>
              </button>
            </template>
            <div class="message-pop">
              <div class="message-pop__head">
                <strong>系统消息</strong>
                <el-button
                  link
                  type="primary"
                  @click="readAll"
                >
                  全部已读
                </el-button>
              </div>
              <div
                v-for="m in messageList"
                :key="m.id"
                class="message-item"
                :class="{ unread: !m.read }"
              >
                <span
                  class="message-item__dot"
                  :class="'tone-' + m.type"
                />
                <div>
                  <p>{{ m.title }}</p>
                  <small>{{ m.createTime }}</small>
                </div>
              </div>
            </div>
          </el-popover>

          <el-dropdown
            trigger="click"
            @command="onUserCommand"
          >
            <button class="user-chip">
              <span class="user-chip__avatar">{{ initials }}</span>
              <span class="user-chip__name">{{ user?.realName || '未登录' }}</span>
              <el-icon
                class="user-chip__caret"
                :size="14"
              >
                <ArrowDown />
              </el-icon>
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile">
                  个人信息
                </el-dropdown-item>
                <el-dropdown-item command="config">
                  系统配置
                </el-dropdown-item>
                <el-dropdown-item
                  command="logout"
                  divided
                >
                  退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main class="content">
        <router-view
          v-slot="{ Component }"
          :key="route.fullPath"
        >
          <transition
            name="page"
            mode="out-in"
          >
            <component :is="Component" />
          </transition>
        </router-view>
      </main>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowDown,
  Bell,
  Coin,
  DataAnalysis,
  Document,
  Expand,
  Fold,
  Grid,
  Menu as MenuIcon,
  Monitor,
  Notebook,
  Setting,
  Tools,
  User
} from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { clearAuth, getUser } from '@web/shared/src/auth'
import { loadedModules } from '@/registry/micro'
import { getMessages, getUnreadCount, logout, markMessagesRead } from '@/api/shell'
import logoUrl from '@web/shared/src/assets/logo.svg'

const route = useRoute()
const router = useRouter()
const collapsed = ref(false)
const isNarrow = () => window.innerWidth <= 900

function syncNarrow() {
  if (isNarrow()) collapsed.value = true
}

onMounted(() => {
  syncNarrow()
  window.addEventListener('resize', syncNarrow)
})

onUnmounted(() => {
  window.removeEventListener('resize', syncNarrow)
})

const user = ref(getUser())
const unread = ref(0)
const messageList = ref([])

const icons = { Tools, Notebook, Coin, DataAnalysis, User, Setting, MenuIcon, Document, Grid, Monitor }

const groups = [
  {
    key: 'system',
    name: '系统管理',
    icon: 'Tools',
    appCode: 'admin-api',
    prefix: '/system',
    items: [
      { name: '用户管理', path: '/system/user', icon: 'User' },
      { name: '角色管理', path: '/system/role', icon: 'User' },
      { name: '角色组管理', path: '/system/role-group', icon: 'User' },
      { name: '菜单管理', path: '/system/menu', icon: 'MenuIcon' },
      { name: '权限管理', path: '/system/permission', icon: 'Setting' },
      { name: '组织管理', path: '/system/dept', icon: 'Document' },
      { name: '系统配置', path: '/system/config', icon: 'Setting' },
      { name: '系统消息', path: '/system/message', icon: 'Bell' },
      { name: '微服务管理', path: '/system/micro-app', icon: 'Tools', badge: 'NEW' }
    ]
  },
  {
    key: 'log',
    name: '日志管理',
    icon: 'Notebook',
    appCode: 'admin-log',
    prefix: '/log',
    items: [
      { name: '操作日志', path: '/log/operation', icon: 'Document' },
      { name: '异常日志', path: '/log/exception', icon: 'Document' },
      { name: '访问审计', path: '/log/access', icon: 'Document' }
    ]
  },
  {
    key: 'warehouse',
    name: '数据仓库',
    icon: 'Coin',
    appCode: 'data-warehouse',
    prefix: '/warehouse',
    items: [
      { name: '数据源', path: '/warehouse/datasource', icon: 'Coin' },
      { name: '数据集', path: '/warehouse/dataset', icon: 'Coin' },
      { name: '数据同步', path: '/warehouse/sync', icon: 'Coin' },
      { name: 'SeaTunnel 监控', path: '/warehouse/seatunnel', icon: 'Coin' },
      { name: '物化表', path: '/warehouse/materialized', icon: 'Coin' }
    ]
  },
  {
    key: 'bi',
    name: '驾驶舱',
    icon: 'DataAnalysis',
    appCode: 'data-bi',
    prefix: '/bi',
    items: [
      { name: '驾驶舱管理', path: '/bi/dashboard', icon: 'DataAnalysis' },
      { name: '模板管理', path: '/bi/template', icon: 'DataAnalysis' }
    ]
  },
  {
    key: 'monitor',
    name: '监控管理',
    icon: 'Monitor',
    appCode: 'monitor',
    prefix: '/monitor',
    items: [
      { name: '监控规则', path: '/monitor/rule', icon: 'Monitor' },
      { name: '通知渠道', path: '/monitor/channel', icon: 'Monitor' },
      { name: '告警事件', path: '/monitor/alert', icon: 'Bell' },
      { name: '通知历史', path: '/monitor/history', icon: 'Document' },
      { name: '监控日志', path: '/monitor/log', icon: 'Notebook' }
    ]
  }
]

const opened = reactive({
  system: route.path.startsWith('/system'),
  log: route.path.startsWith('/log'),
  warehouse: route.path.startsWith('/warehouse'),
  bi: route.path.startsWith('/bi'),
  monitor: route.path.startsWith('/monitor')
})

const isHome = computed(() => route.path === '/home')

/* Figma 60:2 数据仓库 Main 内容内边距 24；系统管理 47:2 等保持 32 */
const isWarehouse = computed(() => route.path.startsWith('/warehouse'))

function toggle(key) {
  if (collapsed.value) {
    collapsed.value = false
    opened[key] = true
    return
  }
  opened[key] = !opened[key]
}

function isGroupActive(group) {
  return group.items.some((i) => i.path === route.path)
}

function itemIcon(item) {
  return icons[item.icon] || Document
}

const readyApps = computed(() => new Set(loadedModules.filter((m) => m.state === 'ready').map((m) => m.appCode)))
const visibleGroups = computed(() => {
  if (!loadedModules.length) return groups
  return groups.filter((g) => readyApps.value.has(g.appCode))
})

const groupName = computed(() => {
  const hit = groups.find((g) => g.items.some((i) => i.path === route.path))
  return hit ? hit.name : '企业智能中枢'
})

const initials = computed(() => (user.value?.realName || 'B').slice(0, 1).toUpperCase())

watch(
  () => route.path,
  (path) => {
    const group = groups.find((g) => g.items.some((i) => i.path === path))
    if (group) opened[group.key] = true
  },
  { immediate: true }
)

async function loadUnread() {
  try {
    const res = await getUnreadCount()
    unread.value = res.data?.count || 0
  } catch {
    unread.value = 0
  }
}

async function loadMessages() {
  try {
    const res = await getMessages({ pageNum: 1, pageSize: 5 })
    messageList.value = res.data?.records || []
  } catch {
    messageList.value = []
  }
}

async function readAll() {
  await markMessagesRead()
  unread.value = 0
  messageList.value = messageList.value.map((m) => ({ ...m, read: true }))
  ElMessage.success('已全部标记为已读')
}

async function onUserCommand(command) {
  if (command === 'logout') {
    try {
      await ElMessageBox.confirm('确定退出当前账号？', '退出登录', { type: 'warning' })
    } catch {
      return
    }
    try {
      await logout()
    } catch {
      // 退出接口失败也清理本地登录态
    }
    clearAuth()
    router.replace('/login')
    return
  }
  if (command === 'config') {
    router.push('/system/config')
    return
  }
  ElMessage.info('个人信息面板由系统管理微应用提供（演示入口）')
}

loadUnread()
</script>

<style scoped>
/* Figma 47:21 侧栏 / 47:147 顶栏 / 35:6 首页：248 侧栏、logo 区 80、菜单 36/圆角 10、顶栏 64（首页 56） */
.admin-layout {
  display: flex;
  min-height: 100vh;
  background: var(--surface-page);
}

.sidebar {
  position: sticky;
  top: 0;
  height: 100vh;
  display: flex;
  flex-direction: column;
  width: 248px;
  flex-shrink: 0;
  padding: 0 16px 16px;
  background: var(--surface-card);
  border-right: 1px solid var(--border-default);
  overflow: hidden;
  transition: width 0.24s ease;
}

.is-collapsed .sidebar {
  width: 84px;
  padding-inline: 12px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 12px;
  height: 80px;
  flex-shrink: 0;
  padding: 0 2px;
  cursor: pointer;
}

.brand__logo {
  display: inline-flex;
  align-items: center;
  width: 134px;
  overflow: hidden;
}

.brand__logo img {
  display: block;
  width: 134px;
  height: 28px;
}

.brand__logo.is-mark {
  width: 28px;
}

.nav {
  display: flex;
  flex-direction: column;
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
}

.nav::-webkit-scrollbar {
  width: 4px;
}

.nav::-webkit-scrollbar-thumb {
  background: var(--border-strong);
  border-radius: 4px;
}

.nav__group + .nav__group {
  margin-top: 2px;
}

.nav__group-title,
.nav__item {
  display: flex;
  align-items: center;
  width: 100%;
  height: 36px;
  border: 0;
  border-radius: 10px;
  background: transparent;
  color: inherit;
  font: inherit;
  cursor: pointer;
  text-align: left;
  transition: background 0.18s ease, color 0.18s ease;
}

.nav__group-title {
  padding: 0 8px;
  font-size: 14px;
  color: var(--ink-900);
}

.nav__group-title:hover {
  background: var(--neutral-soft);
}

.nav__group-title.active {
  color: var(--brand-600);
}

.nav__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 16px;
  padding-right: 8px;
  box-sizing: content-box;
  flex-shrink: 0;
  color: var(--ink-500);
}

.nav__group-title.active .nav__icon,
.nav__item.active .nav__icon {
  color: var(--brand-600);
}

.nav__label {
  font-size: 14px;
  line-height: 36px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.nav__chevron {
  margin-left: auto;
  color: var(--ink-400);
  transition: transform 0.2s ease;
}

.nav__chevron.open {
  transform: rotate(180deg);
}

.nav__items {
  display: flex;
  flex-direction: column;
  padding-top: 2px;
}

.nav__item {
  padding: 0 8px 0 24px;
  color: var(--ink-700);
}

.nav__item + .nav__item {
  margin-top: 2px;
}

.nav__item:hover {
  background: var(--neutral-soft);
  color: var(--ink-900);
}

.nav__item.active {
  background: var(--brand-50);
  color: var(--brand-600);
}

.nav__badge {
  margin-left: auto;
  padding: 0 6px;
  border-radius: 999px;
  font-size: 10px;
  line-height: 16px;
  color: var(--brand-600);
  background: var(--brand-50);
  border: 1px solid var(--brand-100);
}

.main-area {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
}

.topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-width: 0;
  height: 64px;
  padding: 0 20px;
  background: var(--surface-card);
  border-bottom: 1px solid var(--border-default);
  position: sticky;
  top: 0;
  z-index: 20;
}

.is-home .topbar {
  height: 56px;
}

.topbar__left,
.topbar__right {
  display: flex;
  align-items: center;
}

.topbar__left {
  gap: 16px;
}

.fold-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--neutral-strong);
  cursor: pointer;
  transition: color 0.18s ease;
}

.fold-btn:hover {
  color: var(--brand-600);
}

.crumb {
  display: flex;
  align-items: center;
  font-size: 14px;
  line-height: 14px;
  color: var(--neutral-strong);
}

.crumb__item {
  white-space: nowrap;
}

.crumb__sep {
  padding: 0 9px;
  font-weight: 500;
  color: var(--ink-400);
}

.icon-btn {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  padding: 0;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--neutral-strong);
  cursor: pointer;
  transition: background 0.18s ease, color 0.18s ease;
}

.icon-btn:hover {
  color: var(--brand-600);
  background: var(--brand-50);
}

.icon-btn--launcher {
  margin-right: 16px;
}

.icon-btn--bell {
  width: 42px;
}

.badge {
  position: absolute;
  top: 0;
  right: 8px;
  min-width: 15px;
  height: 15px;
  padding: 0 4px;
  border-radius: 999px;
  font-size: 10px;
  line-height: 15px;
  color: #fff;
  background: var(--danger-strong);
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0;
  border: 0;
  background: transparent;
  cursor: pointer;
}

.user-chip__avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 50%;
  font-size: 13px;
  line-height: 13px;
  color: #fff;
  background: var(--brand-500);
}

.is-home .user-chip__avatar {
  background: #16a34a;
}

.user-chip__name {
  max-width: 120px;
  overflow: hidden;
  font-size: 14px;
  line-height: 14px;
  color: var(--neutral-strong);
  white-space: nowrap;
  text-overflow: ellipsis;
}

.user-chip__caret {
  color: var(--neutral-strong);
}

.content {
  flex: 1;
  min-height: 0;
  /* Figma 47:2 系统管理内容区：上 24 / 左右 32 */
  padding: 24px 32px 32px;
  background: var(--surface-page);
}

.is-warehouse .content {
  padding: 24px;
}

.is-home .content {
  padding: 24px;
}

.launcher {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.launcher__title {
  margin: 0 0 4px;
  font-size: 12px;
  color: var(--ink-400);
}

.launcher__item {
  padding: 6px 8px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  font-size: 13px;
  color: var(--ink-700);
  text-align: left;
  cursor: pointer;
}

.launcher__item:hover {
  color: var(--brand-600);
  background: var(--brand-50);
}

.message-pop__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--border-default);
}

.message-item {
  display: flex;
  gap: 10px;
  padding: 10px 2px;
  border-bottom: 1px dashed var(--border-default);
}

.message-item p {
  margin: 0 0 2px;
  font-size: 12px;
  color: var(--ink-700);
}

.message-item small {
  font-size: 11px;
  color: var(--ink-400);
}

.message-item.unread p {
  font-weight: 600;
  color: var(--ink-900);
}

.message-item__dot {
  width: 7px;
  height: 7px;
  margin-top: 5px;
  border-radius: 50%;
  background: var(--brand-500);
}

.message-item__dot.tone-success { background: var(--success-strong); }
.message-item__dot.tone-warning { background: var(--warning-strong); }
.message-item__dot.tone-danger { background: var(--danger-strong); }

.nav-expand-enter-active,
.nav-expand-leave-active {
  transition: opacity 0.18s ease, transform 0.18s ease;
}

.nav-expand-enter-from,
.nav-expand-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}

@media (width <= 1100px) {
  .crumb__item:first-child {
    display: none;
  }

  .crumb__sep:first-of-type {
    display: none;
  }
}

@media (width <= 900px) {
  .topbar {
    gap: 8px;
    padding: 0 12px;
  }

  .topbar__left {
    flex: 1 1 auto;
    gap: 10px;
    min-width: 0;
  }

  .topbar__right {
    flex: 0 0 auto;
    gap: 2px;
  }

  .crumb {
    flex: 1 1 auto;
    min-width: 0;
    overflow: hidden;
  }

  .crumb__item:not(:last-child),
  .crumb__sep {
    display: none;
  }

  .crumb__item:last-child {
    overflow: hidden;
    white-space: nowrap;
    text-overflow: ellipsis;
  }

  .icon-btn--launcher {
    display: none;
    margin-right: 0;
  }

  .icon-btn--bell {
    width: 34px;
  }

  .user-chip__name,
  .user-chip__caret {
    display: none;
  }

  .content,
  .is-home .content,
  .is-warehouse .content {
    padding: 16px;
  }

  .is-collapsed .sidebar {
    width: 64px;
    padding-inline: 8px;
  }

  .sidebar {
    position: sticky;
  }
}
</style>

