<template>
  <div class="home page-shell">
    <section class="panel-card home-card home-card--dash stagger-in">
      <header class="home-card__header">
        <h2>我的驾驶舱</h2>
        <button
          class="home-card__action"
          type="button"
          @click="loadOverview"
        >
          <el-icon :size="14">
            <Refresh />
          </el-icon>
          刷新
        </button>
      </header>
      <div class="home-card__body">
        <div class="dash-grid">
          <a
            v-for="dash in dashboards"
            :key="dash.id"
            class="dash-link"
            href="javascript:void(0)"
            @click="goDashboard(dash)"
          >
            <span class="dash-link__thumb"><img
              :src="dashThumb"
              :alt="dash.name"
              loading="lazy"
            ></span>
            <span class="dash-link__name">{{ dash.name }}</span>
          </a>
          <EmptyState
            v-if="!dashboards.length && !loading"
            title="暂无我的驾驶舱"
            description="在数据分析模块创建或收藏驾驶舱后，这里会展示快捷入口。"
          />
        </div>
      </div>
    </section>
    <section class="panel-card home-card stagger-in">
      <header class="home-card__header">
        <h2>当前用户</h2>
      </header>
      <div class="home-card__body">
        <div class="profile-table">
          <span class="profile-table__label">用户名</span>
          <span class="profile-table__value">{{ profile.username }}</span>
          <span class="profile-table__label">姓名</span>
          <span class="profile-table__value">{{ profile.realName }}</span>
          <span class="profile-table__label">邮箱</span>
          <span class="profile-table__value">{{ profile.email }}</span>
          <span class="profile-table__label">手机</span>
          <span class="profile-table__value">{{ profile.phone }}</span>
          <span class="profile-table__label">上次登录</span>
          <span class="profile-table__value profile-table__value--wide">{{ profile.lastLoginTime }}</span>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Refresh } from '@element-plus/icons-vue'
import { EmptyState } from '@web/shared/src'
import { getUser } from '@web/shared/src/auth'
import { getOverview } from '@/api/shell'
import dashThumb from '@web/shared/src/assets/dashboard-thumb.png'

const router = useRouter()
const loading = ref(false)
const overview = reactive({ dashboards: [] })
const dashboards = computed(() => overview.dashboards || [])

const profile = reactive({ username: '-', realName: '-', email: '-', phone: '-', lastLoginTime: '-' })

function fillProfile() {
  const user = getUser() || {}
  profile.username = user.username || '-'
  profile.realName = user.realName || '-'
  profile.email = user.email || '-'
  profile.phone = user.phone || '-'
  profile.lastLoginTime = user.lastLoginTime || '-'
}

async function loadOverview() {
  loading.value = true
  try {
    const res = await getOverview()
    overview.dashboards = res.data?.dashboards || []
  } catch {
    overview.dashboards = []
  } finally {
    loading.value = false
  }
}

function goDashboard() {
  router.push('/bi/dashboard')
}

onMounted(() => {
  fillProfile()
  loadOverview()
})
</script>

<style scoped>
.home { gap: 16px; }
.home-card { padding: 0; }
.home-card__header {
  display: flex; align-items: center; justify-content: space-between;
  height: 56px; padding: 0 20px;
  border-bottom: 1px solid var(--border-light);
}
.home-card__header h2 { margin: 0; font-size: 19px; font-weight: 600; color: var(--ink-900); }
.home-card__action {
  display: inline-flex; align-items: center; gap: 4px;
  padding: 0; border: 0; background: none; cursor: pointer;
  font-size: 14px; color: var(--brand-600);
  transition: opacity 0.2s ease;
}
.home-card__action:hover { opacity: 0.8; }
.home-card__body { padding: 20px; }
.home-card--dash .home-card__body { min-height: 153px; }
.dash-grid { display: flex; flex-wrap: wrap; gap: 16px; }
.dash-link {
  display: inline-flex; flex-direction: column; width: 210px;
  text-decoration: none; border-radius: 8px;
  transition: transform 0.25s ease, box-shadow 0.25s ease;
}
.dash-link:hover { transform: translateY(-2px); box-shadow: 0 10px 24px -12px rgb(15 23 42 / 25%); }
.dash-link__thumb {
  display: block; width: 210px; height: 112px; overflow: hidden;
  border: 1px solid var(--border-light); border-radius: 8px 8px 0 0;
}
.dash-link__thumb img { width: 100%; height: 100%; object-fit: cover; }
.dash-link__name {
  padding: 9px 12px;
  border: 1px solid var(--border-light); border-top: 0;
  border-radius: 0 0 8px 8px;
  font-size: 14px; line-height: 16px; color: var(--ink-900); background: #fff;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
.profile-table {
  display: grid;
  grid-template-columns: minmax(220px, 1.32fr) minmax(160px, 1fr) minmax(130px, 0.82fr) minmax(160px, 1fr);
}
.profile-table > span {
  display: flex; align-items: center; height: 32px; padding: 0 8px;
  font-size: 14px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
}
.profile-table__label { color: var(--ink-700); background: var(--bg-soft, #f1f5f9); }
.profile-table__value { color: var(--ink-900); }
.profile-table__value--wide { grid-column: 2 / -1; }
@media (width <= 1280px) {
  .profile-table { grid-template-columns: repeat(4, minmax(0, 1fr)); }
}
</style>

