<template>
  <div class="home">
    <section class="home-card home-card--dash stagger-in">
      <header class="home-card__header">
        <h2>我的驾驶舱</h2>
        <button
          class="home-card__action"
          type="button"
          @click="loadOverview"
        >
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
            <span class="dash-link__thumb">
              <svg
                v-if="kpis.length"
                class="thumb-chart"
                role="img"
                :aria-label="thumbSummary"
                viewBox="0 0 210 112"
              >
                <rect
                  v-for="bar in thumbBars"
                  :key="bar.key"
                  :x="bar.x"
                  :y="bar.y"
                  :width="bar.w"
                  :height="bar.h"
                  :fill="bar.color"
                  rx="2"
                />
                <polyline
                  :points="trendPoints"
                  fill="none"
                  stroke="rgba(255, 255, 255, 0.55)"
                  stroke-width="1.5"
                />
              </svg>
              <span
                v-else
                class="thumb-empty"
              >暂无指标</span>
            </span>
            <span class="dash-link__name">{{ dash.name }}</span>
          </a>
          <EmptyState
            v-if="!dashboards.length && !loading"
            title="暂无我的驾驶舱"
            description="在驾驶舱模块创建或收藏驾驶舱后，这里会展示快捷入口。"
          />
        </div>
      </div>
    </section>

    <section class="home-card home-card--user stagger-in">
      <header class="home-card__header">
        <h2>当前用户</h2>
      </header>
      <div class="home-card__body">
        <div class="profile-table">
          <span class="cell cell--label">用户名</span>
          <span class="cell">{{ profile.username }}</span>
          <span class="cell cell--label">姓名</span>
          <span class="cell">{{ profile.realName }}</span>
          <span class="cell cell--label">邮箱</span>
          <span class="cell">{{ profile.email }}</span>
          <span class="cell cell--label">手机</span>
          <span class="cell">{{ profile.phone }}</span>
          <span class="cell cell--label">上次登录</span>
          <span class="cell cell--span3">{{ profile.lastLoginTime }}</span>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { EmptyState } from '@web/shared/src'
import { getUser } from '@web/shared/src/auth'
import { getOverview } from '@/api/shell'
const router = useRouter()
const loading = ref(false)
const overview = reactive({ dashboards: [], kpis: [] })
const dashboards = computed(() => overview.dashboards || [])
const kpis = computed(() => overview.kpis || [])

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
    overview.kpis = res.data?.kpis || []
  } catch {
    overview.dashboards = []
    overview.kpis = []
  } finally {
    loading.value = false
  }
}

function goDashboard() {
  router.push('/bi/dashboard')
}

/* 迷你缩略图由 /overview 的 KPI 真实数据驱动（Figma 35:136 容器 210x112） */
const thumbColors = { users: '#60a5fa', panels: '#34d399', datasets: '#a78bfa', alerts: '#fbbf24' }

const thumbBars = computed(() => {
  const list = kpis.value
  if (!list.length) return []
  const max = Math.max(...list.map((k) => Number(k.value) || 0))
  const denom = Math.log10(max + 1) || 1
  return list.map((k, i) => {
    const value = Number(k.value) || 0
    const h = 10 + Math.round(62 * (Math.log10(value + 1) / denom))
    return {
      key: k.key || i,
      x: 20 + i * 45,
      w: 33,
      h,
      y: 96 - h,
      color: thumbColors[k.key] || '#60a5fa'
    }
  })
})

const trendPoints = computed(() =>
  thumbBars.value.map((b) => `${b.x + b.w / 2},${b.y - 6}`).join(' ')
)

const thumbSummary = computed(() =>
  kpis.value.map((k) => `${k.label} ${k.value}${k.suffix || ''}`).join(' · ')
)

onMounted(() => {
  fillProfile()
  loadOverview()
})
</script>

<style scoped>
/* Figma 35:6：卡片 249/197、圆角 4、边框 #dce6f2、正文内边距 20、卡片间距 16 */
.home {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}

.home-card {
  background: var(--surface-card);
  border: 1px solid #dce6f2;
  border-radius: 4px;
  overflow: hidden;
}

.home-card__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 18px 20px;
  border-bottom: 1px solid #dce6f2;
}

.home-card__header h2 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  line-height: 22px;
  color: #30343b;
}

.home-card__action {
  padding: 2px;
  border: 0;
  border-radius: 4px;
  background: none;
  font-size: 14px;
  line-height: 14px;
  color: #16a34a;
  cursor: pointer;
  transition: opacity 0.2s ease;
}

.home-card__action:hover {
  opacity: 0.75;
}

.home-card__body {
  padding: 20px;
}

.dash-grid {
  display: grid;
  /* 列数随分辨率收敛：1920 起 7 列对齐 Figma，卡片宽度同比缩放 */
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 16px;
}

.dash-link {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  background: #fff;
  text-decoration: none;
  transition: transform 0.25s ease, box-shadow 0.25s ease, border-color 0.25s ease;
}

.dash-link:hover {
  transform: translateY(-2px);
  border-color: #c7d2e3;
  box-shadow: 0 10px 24px -12px rgb(15 23 42 / 22%);
}

.dash-link__thumb {
  display: block;
  height: auto;
  aspect-ratio: 218 / 112;
  overflow: hidden;
  background: #1a1a2e;
}

.thumb-chart {
  width: 100%;
  height: 100%;
  display: block;
}

.thumb-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100%;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.6);
}

.dash-link__name {
  display: flex;
  align-items: center;
  height: 35px;
  padding: 9px 12px;
  font-size: clamp(13px, 0.68vw, 16px);
  font-weight: 500;
  color: #30343b;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.profile-table {
  display: grid;
  grid-template-columns: 31.89% 24.15% 19.74% 24.15%;
  grid-auto-rows: 32px;
}

.cell {
  display: flex;
  align-items: center;
  min-width: 0;
  padding: 4px 7px;
  border: 1px solid #ebeef5;
  font-size: 12px;
  line-height: 23px;
  color: #30343b;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.cell--label {
  font-weight: 700;
  color: #606266;
  background: #f7fbf8;
}

.cell--span3 {
  grid-column: 2 / span 3;
}

@media (width < 1860px) {
  .dash-grid { grid-template-columns: repeat(6, minmax(0, 1fr)); }
}

@media (width < 1560px) {
  .dash-grid { grid-template-columns: repeat(5, minmax(0, 1fr)); }
}

@media (width < 1340px) {
  .dash-grid { grid-template-columns: repeat(4, minmax(0, 1fr)); }
}

@media (width < 1100px) {
  .dash-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); }
}

@media (width < 760px) {
  .dash-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}

@media (width < 520px) {
  .dash-grid { grid-template-columns: 1fr; }
}

@media (width <= 900px) {
  .profile-table {
    grid-template-columns: 1fr;
    grid-auto-rows: auto;
  }

  .cell--span3 {
    grid-column: auto;
  }
}
</style>

