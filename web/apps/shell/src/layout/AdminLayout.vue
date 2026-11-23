<template>
  <div
    class="admin-layout"
    :class="{ 'is-collapsed': collapsed }"
  >
    <aside class="sidebar">
      <div
        class="brand"
        @click="router.push('/home')"
      >
        <span class="brand__mark">
          <svg
            viewBox="0 0 28 28"
            aria-hidden="true"
          >
            <rect
              x="3.5"
              y="3.5"
              width="21"
              height="21"
              rx="6"
              fill="none"
              stroke="currentColor"
              stroke-width="2"
            />
            <path
              d="M14 8.5v11M8.5 14h11"
              stroke="currentColor"
              stroke-width="2"
              stroke-linecap="round"
            />
            <circle
              cx="14"
              cy="14"
              r="2.4"
              fill="currentColor"
            />
          </svg>
        </span>
        <span
          v-show="!collapsed"
          class="brand__text"
        >
          <strong>企业智能中枢</strong>
          <small>Enterprise Intelligence Hub</small>
        </span>
      </div>

      <nav class="nav">
        <button
          class="nav__home"
          :class="{ active: route.path === '/home' }"
          @click="router.push('/home')"
        >
          <el-icon><HomeFilled /></el-icon>
          <span v-show="!collapsed">概览</span>
        </button>

        <div
          v-for="group in visibleGroups"
          :key="group.key"
          class="nav__group"
        >
          <button
            class="nav__group-title"
            :class="{ active: route.path.startsWith(groupPrefix(group)) }"
            @click="toggle(group.key)"
          >
            <el-icon><component :is="icons[group.icon]" /></el-icon>
            <span v-show="!collapsed">{{ group.name }}</span>
            <el-icon
              v-show="!collapsed"
              class="nav__chevron"
              :class="{ open: opened[group.key] }"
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
                <span class="nav__icon"><el-icon><component :is="itemIcon(item)" /></el-icon></span>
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

      <div class="sidebar__footer">
        <strong v-show="!collapsed">AI · 企业智能中枢</strong>
        <small v-show="!collapsed">连接 · 理解 · 协同</small>
        <span
          v-show="!collapsed"
          class="sidebar__status"
        >
          <span class="pulse-dot" />
          {{ readyCount }}/{{ totalApps }} 微应用在线
        </span>
      </div>
    </aside>

    <div class="main-area">
      <header class="topbar">
        <div class="topbar__left">
          <button
            class="icon-btn"
            aria-label="折叠菜单"
            @click="collapsed = !collapsed"
          >
            <el-icon><Expand v-if="collapsed" /><Fold v-else /></el-icon>
          </button>
          <nav
            class="crumb"
            aria-label="面包屑"
          >
            <span class="crumb__parent">{{ groupName }}</span>
            <span class="crumb__sep">/</span>
            <span class="crumb__current">{{ route.meta?.title || '概览' }}</span>
          </nav>
        </div>

        <div class="topbar__right">
          <span
            class="env-pill"
            :class="isMock ? 'is-mock' : 'is-live'"
          >
            {{ isMock ? 'MOCK' : 'LIVE' }}
          </span>

          <el-popover
            placement="bottom-end"
            :width="340"
            trigger="click"
            @show="loadMessages"
          >
            <template #reference>
              <button
                class="icon-btn badge-btn"
                aria-label="系统消息"
              >
                <el-icon><Bell /></el-icon>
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
                  :class="`tone-${m.type}`"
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
              <span class="user-chip__meta">
                <strong>{{ user?.realName || '未登录' }}</strong>
              </span>
              <el-icon class="user-chip__caret">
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
  HomeFilled,
  Menu as MenuIcon,
  Notebook,
  Setting,
  Tools,
  User
} from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { clearAuth, getUser } from '@web/shared/src/auth'
import { loadedModules } from '@/registry/micro'
import { getMessages, getUnreadCount, logout, markMessagesRead } from '@/api/shell'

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
const isMock = import.meta.env.VITE_USE_MOCK !== 'false'

const icons = { Tools, Notebook, Coin, DataAnalysis, User, Setting, MenuIcon }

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
      { name: '菜单管理', path: '/system/menu', icon: 'MenuIcon' },
      { name: '权限管理', path: '/system/permission', icon: 'Setting' },
      { name: '组织管理', path: '/system/dept', icon: 'Document' },
      { name: '系统配置', path: '/system/config', icon: 'Setting' },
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
      { name: '物化表', path: '/warehouse/materialized', icon: 'Coin' }
    ]
  },
  {
    key: 'bi',
    name: '数据分析',
    icon: 'DataAnalysis',
    appCode: 'data-bi',
    prefix: '/bi',
    items: [
      { name: '驾驶舱管理', path: '/bi/dashboard', icon: 'DataAnalysis' },
      { name: '模板管理', path: '/bi/template', icon: 'DataAnalysis' }
    ]
  }
]

const opened = reactive({
  system: route.path.startsWith('/system'),
  log: route.path.startsWith('/log'),
  warehouse: route.path.startsWith('/warehouse'),
  bi: route.path.startsWith('/bi')
})

function toggle(key) {
  if (collapsed.value) {
    collapsed.value = false
    opened[key] = true
    return
  }
  opened[key] = !opened[key]
}

function groupPrefix(group) {
  return group.prefix
}

function itemIcon(item) {
  return icons[item.icon] || Document
}

const readyApps = computed(() => new Set(loadedModules.filter((m) => m.state === 'ready').map((m) => m.appCode)))
const totalApps = computed(() => Math.max(loadedModules.length, 4))
const readyCount = computed(() => readyApps.value.size)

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
/* Figma 47:2：侧栏 248 白底、logo 区 80、菜单项 36/圆角 10、顶栏 64、内容 padding 24/32 */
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
  gap: 10px;
  height: 80px;
  flex-shrink: 0;
  cursor: pointer;
}

.brand__mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  flex-shrink: 0;
  color: var(--brand-600);
  background: var(--brand-50);
  border: 1px solid var(--brand-100);
  border-radius: 8px;
}

.brand__mark svg {
  width: 20px;
  height: 20px;
}

.brand__text {
  display: flex;
  flex-direction: column;
  line-height: 1.3;
  white-space: nowrap;
}

.brand__text strong {
  font-size: 15px;
  font-weight: 600;
  color: var(--ink-900);
  letter-spacing: 0.01em;
}

.brand__text small {
  font-size: 10px;
  color: var(--ink-400);
  letter-spacing: 0.02em;
}

.nav {
  display: flex;
  flex-direction: column;
  gap: 2px;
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

.nav__home,
.nav__group-title,
.nav__item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  border: 0;
  background: transparent;
  color: inherit;
  font: inherit;
  cursor: pointer;
  text-align: left;
}

.nav__home {
  height: 36px;
  padding: 0 8px;
  border-radius: 10px;
  font-size: 14px;
  color: var(--ink-700);
  transition: background 0.18s ease, color 0.18s ease;
}

.nav__home:hover {
  background: var(--neutral-soft);
}

.nav__home.active {
  color: var(--brand-600);
  background: var(--brand-50);
  font-weight: 500;
}

.nav__group {
  margin-top: 2px;
}

.nav__group-title {
  height: 36px;
  padding: 0 8px;
  border-radius: 10px;
  font-size: 14px;
  color: var(--ink-700);
}

.nav__group-title:hover {
  background: var(--neutral-soft);
}

.nav__group-title.active {
  color: var(--brand-600);
}

.nav__chevron {
  margin-left: auto;
  font-size: 12px;
  color: var(--ink-400);
  transition: transform 0.2s ease;
}

.nav__chevron.open {
  transform: rotate(180deg);
}

.nav__items {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 2px 0 6px;
}

.nav__item {
  height: 36px;
  padding: 0 8px;
  border-radius: 10px;
  font-size: 14px;
  color: var(--ink-500);
  transition: background 0.18s ease, color 0.18s ease;
}

.nav__item:hover {
  color: var(--ink-700);
  background: var(--neutral-soft);
}

.nav__item.active {
  color: var(--brand-600);
  background: var(--brand-50);
  font-weight: 500;
}

.nav__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 16px;
  flex-shrink: 0;
  font-size: 16px;
}

.nav__label {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.nav__badge {
  margin-left: auto;
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 10px;
  line-height: 14px;
  color: var(--brand-600);
  background: var(--brand-50);
  border: 1px solid var(--brand-100);
}

.sidebar__footer {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 8px;
  padding: 14px 8px;
  border-top: 1px solid var(--border-default);
}

.sidebar__footer strong {
  font-size: 14px;
  font-weight: 600;
  color: var(--ink-900);
}

.sidebar__footer small {
  font-size: 12px;
  color: var(--ink-500);
}

.sidebar__status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-top: 6px;
  font-size: 11px;
  color: var(--ink-400);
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
  height: 64px;
  padding: 0 20px;
  background: var(--surface-card);
  border-bottom: 1px solid var(--border-default);
  position: sticky;
  top: 0;
  z-index: 20;
}

.topbar__left,
.topbar__right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border: 1px solid transparent;
  border-radius: 6px;
  background: transparent;
  color: var(--ink-500);
  cursor: pointer;
  transition: background 0.18s ease, color 0.18s ease;
}

.icon-btn:hover {
  color: var(--brand-600);
  background: var(--brand-50);
}

.crumb {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--ink-500);
}

.crumb__sep {
  color: var(--ink-400);
}

.crumb__current {
  color: var(--ink-900);
}

.env-pill {
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.06em;
}

.env-pill.is-mock {
  color: var(--ai-strong);
  background: var(--ai-soft);
}

.env-pill.is-live {
  color: var(--success-strong);
  background: var(--success-soft);
}

.badge-btn {
  position: relative;
}

.badge {
  position: absolute;
  top: 0;
  right: 0;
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
  gap: 8px;
  height: 30px;
  padding: 0 8px 0 2px;
  border: 0;
  border-radius: 999px;
  background: transparent;
  cursor: pointer;
  transition: background 0.18s ease;
}

.user-chip:hover {
  background: var(--neutral-soft);
}

.user-chip__avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 50%;
  font-size: 12px;
  font-weight: 600;
  color: #fff;
  background: var(--brand-500);
}

.user-chip__meta strong {
  font-size: 14px;
  font-weight: 400;
  color: var(--ink-700);
}

.user-chip__caret {
  font-size: 12px;
  color: var(--ink-400);
}

.content {
  flex: 1;
  min-height: 0;
  padding: 24px 32px 32px;
  background: var(--surface-page);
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
  .env-pill {
    display: none;
  }
}

@media (width <= 900px) {
  .content {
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

