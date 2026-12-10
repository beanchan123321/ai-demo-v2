<template>
  <el-container
    class="layout-container"
    :class="{ 'flush-main-layout': isFlushMain }"
  >
    <!-- 侧边栏 -->
    
    <el-aside v-if="!isMobile" :width="isCollapse ? '64px' : sidebarExpandedWidth" class="layout-aside">
      
      <div
        class="logo-area logo-clickable"
        :class="{ 'logo-area-collapsed': isCollapse }"
        role="button" tabindex="0"
        @click="goHome"
        @keydown.enter="goHome"
        title="返回首页"
      >
        <span class="logo-img" aria-hidden="true" :style="logoStyle"></span>
        <!-- 2026-11-16 品牌名改由系统配置（系统配置→系统名称）驱动，不再写死 -->
        <span v-if="!isCollapse" class="logo-text">{{ sysConfigStore.name }}</span>
      </div>
      <el-menu
        :default-active="activeMenu"
        :collapse="isCollapse"
        :unique-opened="true"
        class="sidebar-menu"
        :style="{ '--sidebar-menu-inset': desktopMenuInset }"
        background-color="transparent"
        router
      >
        <sidebar-menu-item v-for="item in menuTree" :key="item.id" :menu="item" />
      </el-menu>
    </el-aside>

    
    <el-drawer
      v-if="isMobile"
      v-model="mobileMenuVisible"
      direction="ltr"
      :size="mobileDrawerWidth"
      :with-header="false"
      class="mobile-menu-drawer"
    >
      <div class="mobile-menu-inner">
        
        <div class="logo-area logo-clickable" role="button" tabindex="0" @click="goHome" @keydown.enter="goHome" title="返回首页">
          <span class="logo-img" aria-hidden="true" :style="logoStyle"></span>
          <span class="logo-text">{{ sysConfigStore.name }}</span>
        </div>
        <el-menu
          :default-active="activeMenu"
          :unique-opened="true"
          class="sidebar-menu"
          :style="{ '--sidebar-menu-inset': mobileMenuInset }"
          background-color="transparent"
          router
          @select="onMobileMenuSelect"
        >
          <sidebar-menu-item v-for="item in menuTree" :key="item.id" :menu="item" />
        </el-menu>
      </div>
    </el-drawer>

    <!-- 右侧内容 -->
    <el-container>
      
      <SiteAlertNotification />
      
      <!-- 顶部栏 -->
      <el-header class="layout-header">
        <div class="header-left">
          <el-icon class="collapse-btn" @click="toggleCollapse">
            <Fold v-if="!isCollapse && !isMobile" />
            <Expand v-else />
          </el-icon>
          
          <el-breadcrumb v-if="!isMobile" separator="/" class="header-breadcrumb">
            <el-breadcrumb-item v-for="item in breadcrumbs" :key="item.path">
              {{ item.title }}
            </el-breadcrumb-item>
          </el-breadcrumb>
          <span v-else class="mobile-page-title">{{ currentPageTitle }}</span>
        </div>
        <div class="header-right">
          
          <el-button v-if="isFlushMain" size="small" style="margin-right: 8px" @click="exitCockpitTick++">
            进入工作台
          </el-button>
          <!-- 语言切换 -->
          
          <el-dropdown v-if="!isMobile" trigger="hover" @command="goShortcut" style="margin-right: 16px">
            <span class="quick-entry-trigger" title="快捷功能">
              <el-icon :size="18"><Menu /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-for="s in quickShortcuts" :key="s.path" :command="s.path">
                  <el-icon :color="s.color"><component :is="s.icon" /></el-icon>
                  {{ s.label }}
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
          
          <SysMessageBell />
          
          <el-dropdown @command="handleCommand">
            <span class="user-info">
              <el-avatar :size="26" class="user-avatar">{{
                (userStore.userInfo?.realName || userStore.userInfo?.username || '?').slice(0, 1)
              }}</el-avatar>
              <span class="user-name">{{
                userStore.userInfo?.realName || userStore.userInfo?.username || '未知'
              }}</span>
              <el-icon class="el-icon--right"><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile">个人信息</el-dropdown-item>
                
                <el-dropdown-item command="myCockpit">设置个人驾驶舱</el-dropdown-item>
                <el-dropdown-item command="password">修改密码</el-dropdown-item>
                
                <el-dropdown-item command="totp">双因素认证</el-dropdown-item>
                
                <el-dropdown-item command="about">关于系统</el-dropdown-item>
                <!-- 多皮肤规范 §5：外观切换入口（Phase 1） -->
                <el-dropdown-item command="appearance">外观设置</el-dropdown-item>
                <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <!-- 主内容 -->
      <el-main class="layout-main">
        <router-view />
      </el-main>
    </el-container>

    
    <OnboardingGuide v-if="showGuide" @finish="guideFinish" />

    <!-- 个人信息弹窗：查看 / 密码校验 / 编辑三步态，含性别展示与本人资料修改 -->
    <ProfileDialog v-model="profileDialogVisible" />

    
    <el-drawer v-model="cockpitDialogVisible" title="设置个人驾驶舱" size="min(92vw, 480px)" class="ai-drawer">
      
      <el-alert
        v-if="cockpitEffectiveHint"
        :title="cockpitEffectiveHint"
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
      />
      <el-radio-group v-model="cockpitSelection" class="cockpit-radio-list">
        <el-radio :value="''" border style="width: 100%; margin: 0 0 8px">默认门户（不指定驾驶舱）</el-radio>
        <el-radio
          v-for="p in cockpitPanels"
          :key="p.id"
          :value="String(p.id)"
          border
          style="width: 100%; margin: 0 0 8px"
        >
          {{ p.name }}
          <el-tag v-if="cockpitCurrentId === String(p.id)" size="small" type="success" style="margin-left: 8px"
            >我的首页</el-tag
          >
        </el-radio>
      </el-radio-group>
      <template #footer>
        
        <el-button type="primary" :loading="cockpitSaving" @click="saveCockpit" :disabled="cockpitSelection === null"
          >保存</el-button>
      </template>
    </el-drawer>

    <!-- 修改密码弹窗 -->
    <el-drawer v-model="pwdDialogVisible" title="修改密码" size="min(92vw, 420px)" class="ai-drawer">
      <el-form @submit.prevent ref="pwdFormRef" :model="pwdForm" :rules="pwdRules" label-width="90px">
        <el-form-item label="旧密码" prop="oldPassword">
          <el-input v-model="pwdForm.oldPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="pwdForm.newPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input v-model="pwdForm.confirmPassword" type="password" show-password />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pwdDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="pwdLoading" @click="submitPassword">确定</el-button>
      </template>
    </el-drawer>
    
    <TotpDialog v-model="totpDialogVisible" />

    <!-- 多皮肤规范 §5：外观切换（即时生效；持久化在 store/skin.js，FS-11） -->
    <el-drawer v-model="skinDialogVisible" title="外观设置" size="min(92vw, 360px)" class="ai-drawer">
      <el-radio-group :model-value="skinStore.skinId" @change="id => skinStore.setSkin(id)" class="skin-radio-list">
        
        <el-radio v-for="s in skinStore.SKINS" :key="s.id" :value="s.id" class="skin-radio-item">
          {{ s.label }}
        </el-radio>
      </el-radio-group>
      <template #footer>
        <el-button type="primary" @click="skinDialogVisible = false">完成</el-button>
      </template>
    </el-drawer>

    
    <el-drawer v-model="aboutVisible" title="关于系统" size="min(92vw, 420px)" class="ai-drawer">
      <div class="about-body">
        <div class="about-name">{{ sysConfigStore.fullName }}</div>
        <div class="about-row">
          <span class="about-label">版本</span><span>{{ sysConfigStore.version || '—' }}</span>
        </div>
        <div class="about-row">
          <span class="about-label">后端构建</span
          ><span
            >{{ sysConfigStore.backendBuildTime || '—'
            }}<template v-if="sysConfigStore.backendVersion">（{{ sysConfigStore.backendVersion }}）</template></span
          >
        </div>
        <div class="about-row" v-if="sysConfigStore.hasCopyright">
          <span class="about-label">版权</span><span>{{ sysConfigStore.copyright }}</span>
        </div>
      </div>
      <template #footer>
        <el-button type="primary" @click="aboutVisible = false">知道了</el-button>
      </template>
    </el-drawer>
  </el-container>
</template>

<script setup>
import { ref, computed, reactive, onMounted, onUnmounted } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useUserStore } from '@web/shared/src/store/user';
import { getMustChangePwd } from '@web/shared/src/utils/authStorage';
import { useSystemConfigStore } from '@web/shared/src/store/systemConfig';
import { changePassword } from '@web/shared/src/api/user-manage';
import { getCurrentMenu } from '@web/shared/src/api/menu';
import { getMyPublishedPanels, getHomePanel, setPanelHomeScope, deleteHomeScope } from '@web/shared/src/api/bi';
import { notifySuccess, notifyWarning } from '@web/shared/utils/notify';
import SidebarMenuItem from '../components/SidebarMenuItem.vue';
// 个人信息弹窗（查看/验密/编辑）
import ProfileDialog from '../components/ProfileDialog.vue';
import TotpDialog from '../components/TotpDialog.vue';
import SiteAlertNotification from '../components/SiteAlertNotification.vue';
import SysMessageBell from '../components/SysMessageBell.vue';
import OnboardingGuide from '../components/OnboardingGuide.vue';
import { getGuideStatus, completeGuide } from '@web/shared/src/api/user';
import { hasApiAccess } from '@web/shared/src/utils/permission';
import { PASSWORD_PATTERN } from '@web/shared/src/utils/validators';
import { mainFlush, exitCockpitTick } from './mainFlush';
import { useSkinStore } from '@web/shared/src/store/skin';
// 多皮肤规范 §4/FS-07：品牌 logo 皮肤令牌提供兜底，系统配置 system.logo 优先（2026-11-17 可配置化）

const route = useRoute();
const router = useRouter();

const goHome = () => {
  router.push('/');
};
const userStore = useUserStore();
const sysConfigStore = useSystemConfigStore();
sysConfigStore.ensure();
const logoStyle = computed(() => ({ backgroundImage: `url("${sysConfigStore.logoSrc}")` }));
const aboutVisible = ref(false);
// 多皮肤规范 §5（Phase 1）：外观弹窗与皮肤 store
const skinDialogVisible = ref(false);
const skinStore = useSkinStore();
// 画布自身已配置留白，避免双份留空；侧边栏/顶栏保留。页面经 mainFlush 动态控制）
const isFlushMain = computed(() => route.meta?.flushMain === true || mainFlush.value);
const isCollapse = ref(false);
const screenWidth = ref(typeof window !== 'undefined' ? window.innerWidth : 1280);
const sidebarExpandedWidthValue = computed(() => Math.min(248, Math.max(208, screenWidth.value * 0.194)));
const sidebarExpandedWidth = computed(() => `${sidebarExpandedWidthValue.value}px`);
const desktopMenuInset = computed(() => `${Math.min(16, Math.max(10, sidebarExpandedWidthValue.value * 0.0645))}px`);
const mobileDrawerWidthValue = computed(() => Math.min(280, Math.round(screenWidth.value * 0.8)));
const mobileDrawerWidth = computed(() => `${mobileDrawerWidthValue.value}px`);
const mobileMenuInset = computed(() => `${Math.min(16, Math.max(10, mobileDrawerWidthValue.value * 0.0645))}px`);

// ── 动态菜单 ──────────────────────────────────────────
const menuTree = ref([]);
const menuLoading = ref(false);

// 从菜单树构建路径→名称映射，用于面包屑
const menuPathMap = computed(() => {
  const map = {};
  function traverse(items, parentNames = []) {
    for (const item of items) {
      if (item.path) {
        map[item.path] = [...parentNames, item.menuName];
      }
      if (item.children && item.children.length > 0) {
        traverse(item.children, [...parentNames, item.menuName]);
      }
    }
  }
  traverse(menuTree.value);
  return map;
});

async function fetchMenu() {
  menuLoading.value = true;
  try {
    const res = await getCurrentMenu();
    menuTree.value = res.data || [];
    // 移除前端原型菜单段；面包屑 groupMap/breadcrumbMap 兜底保留）
  } catch (e) {
    console.warn('动态菜单加载失败，使用空菜单', e);
    menuTree.value = [];
  } finally {
    menuLoading.value = false;
  }
}

onMounted(() => {
  window.addEventListener('resize', checkScreenWidth);
  fetchMenu();
  // 新人引导：未完成且非纯看板全屏模式时弹出
  // 仅放行本人改密/登出/本人菜单，此接口必 403 弹"没有操作权限"，改密页无引导展示需求；
  // 无 /api/admin/user 路径权限的角色同样跳过，避免必然 403 的请求）
  if (!getMustChangePwd() && hasApiAccess('/api/admin/user/guide/status')) {
    getGuideStatus()
      .then(res => {
        if (res.data === false) showGuide.value = true;
      })
      .catch(e => console.error('引导状态查询失败:', e));
  }
});

onUnmounted(() => {
  window.removeEventListener('resize', checkScreenWidth);
});

// 响应式侧边栏：1024px 以下自动折叠
// 1) 补 else 恢复展开：原逻辑只在 <1024 折叠，窗口变宽后永不恢复展开；
// 2) isMobile（<768px）驱动侧边栏改抽屉；离开移动宽度时自动收起抽屉。
const isMobile = ref(typeof window !== 'undefined' ? window.innerWidth < 768 : false);
const mobileMenuVisible = ref(false);
const onMobileMenuSelect = () => {
  mobileMenuVisible.value = false;
};
const checkScreenWidth = () => {
  screenWidth.value = window.innerWidth;
  isMobile.value = window.innerWidth < 768;
  if (!isMobile.value) mobileMenuVisible.value = false;
  if (window.innerWidth < 1024) {
    isCollapse.value = true;
  } else {
    isCollapse.value = false;
  }
};
if (typeof window !== 'undefined') {
  checkScreenWidth();
}

// 详情/子页（路径带动态参数或未挂菜单）用 meta.activeMenu 回指所属菜单，避免侧边栏失去选中态；
// 未声明 meta.activeMenu 时按菜单路径最长前缀兜底匹配（/a/b/123 → /a/b）
const activeMenu = computed(() => {
  if (route.meta?.activeMenu) return route.meta.activeMenu;
  const path = route.path;
  if (menuPathMap.value[path]) return path;
  const prefixes = Object.keys(menuPathMap.value)
    .filter(p => p && p !== '/' && path.startsWith(`${p}/`))
    .sort((a, b) => b.length - a.length);
  return prefixes.length ? prefixes[0] : path;
});

// 面包屑标题统一取自路由 meta.title（唯一事实源），不再维护一份与 router 重复的静态映射表；
// 动态菜单命中时优先用菜单层级（见 breadcrumbs）。
const routeTitleMap = computed(() => {
  const map = {};
  for (const record of router.getRoutes()) {
    const title = record.meta?.title;
    if (title && record.path && !record.path.includes(':')) {
      map[record.path] = title;
    }
  }
  return map;
});

// 基于动态菜单和路由 meta 生成面包屑
const breadcrumbs = computed(() => {
  const path = route.path;
  // 详情/子页回指所属菜单路径（meta.activeMenu），面包屑补齐「父级目录 / 所属菜单 / 当前页」
  const activePath = activeMenu.value;

  // 优先使用动态菜单路径映射
  const dynamicPath = menuPathMap.value[activePath];
  if (dynamicPath && dynamicPath.length > 0) {
    const items = dynamicPath.map((title, i) => ({
      title,
      path: i === dynamicPath.length - 1 ? activePath : ''
    }));
    // 详情页：菜单层级之后追加当前页标题
    if (activePath !== path) {
      items.push({ title: route.meta?.breadcrumb || route.meta?.title || '详情', path });
    }
    return items;
  }

  // 回退：静态分组映射
  const items = [];
  const groupMap = {
    '/system': '系统管理',
    '/log': '日志管理',
    '/warehouse': '数据仓库',
    // 2026-11-13 顶级目录「智能监控平台」更名「监控管理」；原键 /bi/report 已无对应路由，改用监控域实际前缀
    '/monitor': '监控管理',
    '/kb': '知识库',
    '/device': '设备管理',
    '/failover': '故障倒换',
    // '/system-management' 比 '/system' 更长，按前缀长度优先匹配，不影响系统管理分组）
    '/screen-alarm': '画面异常告警',
    '/analysis-settings': '画面分析设置',
    '/system-management': '画面分析设置',
    // 设备指标分析目录（菜单 path 为 /metric-analysis，子页实际在 /metric 下，兜底按前者命名）
    '/metric': '设备指标分析'
  };
  const sortedPrefixes = Object.entries(groupMap).sort((a, b) => b[0].length - a[0].length);
  for (const [prefix, title] of sortedPrefixes) {
    if (path.startsWith(prefix)) {
      items.push({ title, path: prefix });
      break;
    }
  }
  // 详情页兜底：动态菜单未就绪时，中间层用路由标题补出所属菜单
  if (activePath !== path) {
    const parentTitle = routeTitleMap.value[activePath];
    if (parentTitle) items.push({ title: parentTitle, path: activePath });
  }
  const currentTitle = route.meta?.breadcrumb || route.meta?.title;
  if (currentTitle) {
    items.push({ title: currentTitle, path });
  } else if (routeTitleMap.value[path]) {
    items.push({ title: routeTitleMap.value[path], path });
  }

  return items.length ? items : [{ title: '首页', path: '/dashboard' }];
});

const currentPageTitle = computed(() => {
  const title = route.meta?.breadcrumb || route.meta?.title;
  if (typeof title === 'string' && title) return title;
  const last = breadcrumbs.value[breadcrumbs.value.length - 1];
  return last?.title || sysConfigStore.name || '首页';
});

function toggleCollapse() {
  if (isMobile.value) {
    mobileMenuVisible.value = true;
    return;
  }
  isCollapse.value = !isCollapse.value;
}

// 修改密码
const pwdDialogVisible = ref(false);
const totpDialogVisible = ref(false);
const pwdLoading = ref(false);
const pwdFormRef = ref(null);
const pwdForm = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' });

const pwdRules = {
  oldPassword: [{ required: true, message: '请输入旧密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 8, max: 128, message: '密码长度应在8-128个字符之间', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        const pwdPattern = PASSWORD_PATTERN;
        if (!pwdPattern.test(value)) {
          callback(new Error('密码必须包含大写字母、小写字母、数字和特殊字符'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ],
  confirmPassword: [
    { required: true, message: '请确认新密码', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value !== pwdForm.newPassword) callback(new Error('两次密码不一致'));
        else callback();
      },
      trigger: 'blur'
    }
  ]
};

async function submitPassword() {
  // 校验失败时 validate() 会 reject 字段错误对象，须在此消化，避免冒泡到全局错误页
  const valid = await pwdFormRef.value.validate().catch(() => false);
  if (!valid) return;
  const uid = userStore.userInfo?.id;
  if (!uid) {
    notifyWarning('登录信息缺失，请重新登录后再修改密码');
    userStore.logout();
    return;
  }
  pwdLoading.value = true;
  try {
    await changePassword(uid, {
      oldPassword: pwdForm.oldPassword,
      newPassword: pwdForm.newPassword
    });
    notifySuccess('密码修改成功，请重新登录');
    pwdDialogVisible.value = false;
    userStore.logout();
  } catch {
    // interceptor handles error
  } finally {
    pwdLoading.value = false;
  }
}

// ── 新人引导──
const showGuide = ref(false);
const guideFinish = () => {
  showGuide.value = false;
  completeGuide().catch(e => console.error('引导完成标记写入失败:', e));
};

const profileDialogVisible = ref(false);
const quickShortcuts = [
  { label: '首页驾驶舱', path: '/', icon: 'Monitor', color: 'var(--el-color-primary)' },
  { label: 'BI看板管理', path: '/bi/dashboard', icon: 'DataBoard', color: 'var(--el-color-success)' },
  { label: '数据集', path: '/warehouse/dataset', icon: 'Coin', color: 'var(--el-color-warning)' },
  { label: '监控规则', path: '/monitor/rule', icon: 'Bell', color: 'var(--el-color-danger)' }
];
const goShortcut = path => {
  router.push(path);
};

// ── 设置个人驾驶舱──
const cockpitDialogVisible = ref(false);
const cockpitPanels = ref([]);
const cockpitSelection = ref(null);
const cockpitCurrentId = ref('');
// 个人未设置时首页由全局/角色组/角色/系统内置继承，弹窗需提示实际生效来源
const cockpitEffectiveHome = ref(null);
const COCKPIT_SOURCE_LABELS = { GLOBAL: '全局', ROLE_GROUP: '角色组', ROLE: '角色', DEFAULT: '系统内置', USER: '个人' };
const cockpitEffectiveHint = computed(() => {
  const home = cockpitEffectiveHome.value;
  if (!home || !home.id || home.source === 'USER') return '';
  const label = COCKPIT_SOURCE_LABELS[home.source] || '系统';
  return `当前实际生效首页为「${home.name || ''}」（来自${label}设置）；未指定个人驾驶舱时按全局/角色组/角色/系统内置规则展示。`;
});
const cockpitSaving = ref(false);
async function openCockpitDialog() {
  cockpitDialogVisible.value = true;
  cockpitSaving.value = false;
  try {
    const [panelsRes, homeRes] = await Promise.all([getMyPublishedPanels(), getHomePanel()]);
    cockpitPanels.value = panelsRes.data || [];
    cockpitCurrentId.value = homeRes.data?.personalHomeId ? String(homeRes.data.personalHomeId) : '';
    cockpitSelection.value = cockpitCurrentId.value;
    cockpitEffectiveHome.value = homeRes.data?.id
      ? { id: String(homeRes.data.id), name: homeRes.data.name, source: homeRes.data.homeSource || '' }
      : null;
  } catch (e) {
    console.error('加载个人驾驶舱数据失败:', e);
  }
}
async function saveCockpit() {
  if (cockpitSelection.value === null) return;
  cockpitSaving.value = true;
  try {
    if (cockpitSelection.value === '') {
      const uid = userStore.userInfo?.id;
      if (uid) await deleteHomeScope('USER', uid);
      notifySuccess('已取消个人驾驶舱设置');
    } else {
      await setPanelHomeScope(cockpitSelection.value, { scopeType: 'USER' });
      notifySuccess('个人驾驶舱设置成功，返回首页即可查看');
    }
    window.dispatchEvent(new CustomEvent('bi:home-changed'));
    cockpitDialogVisible.value = false;
  } catch (e) {
    console.error(e);
  } finally {
    cockpitSaving.value = false;
  }
}

function handleCommand(cmd) {
  if (cmd === 'logout') {
    userStore.logout();
  } else if (cmd === 'password') {
    pwdForm.oldPassword = '';
    pwdForm.newPassword = '';
    pwdForm.confirmPassword = '';
    pwdDialogVisible.value = true;
  } else if (cmd === 'totp') {
    totpDialogVisible.value = true;
  } else if (cmd === 'profile') {
    profileDialogVisible.value = true;
  } else if (cmd === 'myCockpit') {
    openCockpitDialog();
  } else if (cmd === 'about') {
    aboutVisible.value = true;
  } else if (cmd === 'appearance') {
    // 多皮肤规范 §5：外观弹窗（即时生效，Phase 1）
    skinDialogVisible.value = true;
  }
}
</script>

<style scoped>
.about-body {
  padding: var(--ai-space-1) var(--ai-space-2);
}
.about-name {
  font-size: var(--ai-font-size-lg);
  font-weight: var(--ai-font-weight-strong);
  margin-bottom: var(--ai-space-3);
}
.about-row {
  display: flex;
  margin: var(--ai-space-2) 0;
  font-size: var(--ai-font-size-md);
  color: var(--ai-text-regular);
}
.about-label {
  width: 84px;
  color: var(--ai-text-secondary);
  flex-shrink: 0;
}
/* 通栏页面（route.meta.flushMain）：仅去主内容区内边距，保留侧边栏/顶栏 */
.flush-main-layout .layout-main {
  padding: 0;
}

.layout-main :deep(.tm-page),
.layout-main :deep(.tm-list),
.layout-main :deep(.page-container),
.layout-main :deep(.dashboard-container) {
  padding: 0;
}
.layout-container {
  height: 100vh;
  height: 100dvh;
  /* 多皮肤规范 Phase 0（2026-11-15）：此处原有的 --el-color-primary 系列已删除，
     主色令牌唯一事实源 = styles/tokens.css 的 :root（FS-02：组件作用域禁止覆盖 --el-*）。
     原地弹窗与 append-to-body 弹层统一由 :root 级联取色，不再出现"半绿半蓝"。 */
}
.layout-aside {
  background-color: var(--ai-bg-sidebar);
  border-right: 1px solid var(--ai-border-card);
  transition: width var(--ai-motion-slow) var(--ai-ease-standard);
  overflow-x: hidden;
}
.logo-clickable {
  cursor: pointer;
  user-select: none;
}
.logo-clickable:hover .logo-text,
.logo-clickable:hover .logo-img {
  opacity: 0.85;
}

.logo-area {
  height: var(--ai-layout-logo-height);
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: var(--ai-space-3);
  padding: 0 var(--ai-space-4);
  color: var(--ai-text-sidebar);
  font-size: var(--ai-font-size-lg);
  font-weight: var(--ai-font-weight-strong);
  overflow: hidden;
  white-space: nowrap;
}
/* 折叠态（64px）：只保留标识并居中 */
.logo-area-collapsed {
  justify-content: center;
  gap: 0;
  padding: 0;
}
.logo-img {
  width: 34px;
  height: 34px;
  flex: none;
  display: block;
  box-sizing: border-box;
  /* FS-07：品牌 logo 走皮肤资产令牌（--ai-img-logo），组件内不再 import 图片。
     标识为绿色圆盘+镂空线条，深色侧边栏上需垫白底才能还原官方形态 */
  padding: 2px;
  border-radius: 50%;
  background: var(--ai-img-logo) center / contain no-repeat var(--ai-img-logo-pad);
}
.logo-divider {
  width: 1px;
  height: 18px;
  flex: none;
  background: var(--ai-border-card);
}
.logo-text {
  letter-spacing: 2px;
  /* 名称由系统配置维护（最长 50 字符），超出侧栏宽度时省略而不撑破布局 */
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
}
.logo-text-mini {
  font-size: var(--ai-font-size-xl);
}
.layout-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid var(--ai-border-light);
  background: var(--ai-bg-card);
  padding: 0 var(--ai-space-5);
  height: var(--ai-layout-header-height);
}
.header-left {
  display: flex;
  align-items: center;
  gap: var(--ai-space-4);
}
.collapse-btn {
  font-size: var(--ai-font-size-xl);
  cursor: pointer;
  color: var(--ai-text-regular);
}
.header-right {
  display: flex;
  align-items: center;
}
.user-info {
  display: flex;
  align-items: center;
  gap: var(--ai-space-1);
  cursor: pointer;
  color: var(--ai-text-regular);
  font-size: var(--ai-font-size-base);
}

.user-avatar {
  background: var(--ai-color-primary);
  color: var(--ai-text-on-primary);
  font-size: var(--ai-font-size-md);
}
.user-name {
  max-width: 120px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cockpit-radio-list {
  display: flex;
  flex-direction: column;
  max-height: 300px;
  overflow: auto;
  padding: var(--ai-space-1);
  border: 1px solid var(--ai-border-light);
  border-radius: var(--ai-radius-sm);
}
.cockpit-radio-list .el-radio {
  height: auto;
  padding: var(--ai-space-2) var(--ai-space-3);
  white-space: normal;
}
.quick-entry-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: var(--ai-radius-sm);
  cursor: pointer;
  color: var(--ai-text-regular);
  transition:
    background var(--ai-motion-base) var(--ai-ease-standard),
    color var(--ai-motion-base) var(--ai-ease-standard);
  outline: none;
}
.quick-entry-trigger:hover,
.quick-entry-trigger:focus-visible {
  /* 悬停反馈与头像/全站主色一致（Phase 0 改令牌） */
  background: var(--ai-color-primary-bg);
  color: var(--ai-color-primary);
}
.layout-main {
  background: var(--ai-bg-main);
  padding: clamp(var(--ai-space-4), 1.25vw, var(--ai-space-8));
  
  min-width: 0;
}

/* 响应式适配 */
@media (max-width: 1024px) {
  .layout-header {
    padding: 0 var(--ai-space-3);
  }
  .layout-main {
    padding: var(--ai-space-3);
  }
}

@media (max-width: 767.98px) {
  .layout-header {
    padding: 0 var(--ai-space-3);
  }
  .header-left {
    gap: var(--ai-space-2);
    min-width: 0;
    flex: 1;
  }
  .collapse-btn {
    min-width: 44px;
    min-height: 44px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
  }
  .mobile-page-title {
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    font-size: var(--ai-font-size-lg);
    font-weight: var(--ai-font-weight-strong);
    color: var(--ai-text-primary);
  }
  .header-right {
    gap: var(--ai-space-2);
    flex-shrink: 0;
  }
  .user-name {
    display: none;
  }
  .layout-main {
    padding: var(--ai-space-3);
    padding-bottom: calc(var(--ai-space-4) + env(safe-area-inset-bottom));
  }
}

.mobile-menu-inner {
  height: 100%;
  display: flex;
  flex-direction: column;
  background-color: var(--ai-bg-sidebar);
}

/* 多皮肤规范 §5：外观弹窗选项 */
.skin-radio-list {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--ai-space-2);
  width: 100%;
}
.skin-radio-item {
  display: flex;
  justify-content: flex-start;
  height: auto;
  padding: var(--ai-space-2) var(--ai-space-3);
  margin-right: 0;
  white-space: normal;
}
</style>

<style>
.el-dialog {
  max-width: 92vw;
}

.mobile-menu-drawer .el-drawer__body {
  padding: 0;
}

.layout-aside .sidebar-menu,
.mobile-menu-inner .sidebar-menu {
  width: 100%;
  box-sizing: border-box;
  --el-menu-base-level-padding: 8px;
  --el-menu-level-padding: 16px;
  border-right: 0;
  padding: 0 var(--sidebar-menu-inset, 16px) 16px;
  background: transparent;
}

.layout-aside .sidebar-menu:not(.el-menu--collapse) {
  width: 100%;
}

.layout-aside .sidebar-menu .el-menu-item,
.layout-aside .sidebar-menu .el-sub-menu__title,
.mobile-menu-inner .sidebar-menu .el-menu-item,
.mobile-menu-inner .sidebar-menu .el-sub-menu__title {
  width: 100%;
  box-sizing: border-box;
  height: var(--ai-sidebar-item-height);
  line-height: var(--ai-sidebar-item-height);
  margin: 0 0 2px;
  padding-right: var(--ai-space-2);
  border-radius: var(--ai-radius-md);
  background: var(--ai-bg-faint);
  color: var(--ai-text-sidebar);
  font-size: var(--ai-font-size-base);
}

.layout-aside .sidebar-menu .el-menu-item .el-icon,
.layout-aside .sidebar-menu .el-sub-menu__title .el-icon,
.mobile-menu-inner .sidebar-menu .el-menu-item .el-icon,
.mobile-menu-inner .sidebar-menu .el-sub-menu__title .el-icon {
  width: 16px;
  height: 16px;
  margin-right: var(--ai-space-2);
  color: inherit;
  font-size: var(--ai-font-size-lg);
}

.layout-aside .sidebar-menu .el-menu-item:hover,
.layout-aside .sidebar-menu .el-sub-menu__title:hover,
.mobile-menu-inner .sidebar-menu .el-menu-item:hover,
.mobile-menu-inner .sidebar-menu .el-sub-menu__title:hover {
  background: var(--ai-bg-sidebar-hover);
  color: var(--ai-text-sidebar);
}

.layout-aside .sidebar-menu .el-menu-item.is-active,
.mobile-menu-inner .sidebar-menu .el-menu-item.is-active {
  background: var(--ai-color-primary);
  color: var(--ai-text-sidebar-active);
}

.layout-aside .sidebar-menu .el-menu-item.is-active:hover,
.mobile-menu-inner .sidebar-menu .el-menu-item.is-active:hover {
  background: var(--ai-color-primary-strong);
  color: var(--ai-text-sidebar-active);
}

.layout-aside .sidebar-menu .el-sub-menu.is-active > .el-sub-menu__title,
.mobile-menu-inner .sidebar-menu .el-sub-menu.is-active > .el-sub-menu__title {
  color: var(--ai-color-primary);
}

.layout-aside .sidebar-menu .el-sub-menu__icon-arrow,
.mobile-menu-inner .sidebar-menu .el-sub-menu__icon-arrow {
  right: var(--ai-space-2);
  color: currentColor;
}

.layout-aside .sidebar-menu.el-menu--collapse {
  padding: 0 var(--ai-space-2) var(--ai-space-4);
}

.layout-aside .sidebar-menu.el-menu--collapse .el-menu-item,
.layout-aside .sidebar-menu.el-menu--collapse .el-sub-menu__title {
  justify-content: center;
  padding: 0 !important; /* NOSONAR S9423 EP 组件以内联样式写入该属性，类选择器仅 !important 可覆盖（见上方豁免说明） */
}

.layout-aside .sidebar-menu.el-menu--collapse .el-menu-item .el-icon,
.layout-aside .sidebar-menu.el-menu--collapse .el-sub-menu__title .el-icon {
  margin-right: 0;
}

/* 折叠态侧边栏弹出子菜单（teleport 至 body）当前激活项保持主色底+白字，防止白字配白底一片空白 */
.el-menu--popup .el-menu-item.is-active {
  background: var(--ai-color-primary);
  color: var(--ai-text-sidebar-active);
  border-radius: var(--ai-radius-sm);
}

.el-menu--popup .el-menu-item.is-active:hover {
  background: var(--ai-color-primary-strong);
  color: var(--ai-text-sidebar-active);
}
</style>
