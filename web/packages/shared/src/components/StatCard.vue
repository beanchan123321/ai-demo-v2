<template>
  <article
    class="stat-card panel-card hover-lift"
    :class="`tone-${tone}`"
  >
    <div class="stat-card__top">
      <span class="stat-card__icon">
        <el-icon :size="18"><component :is="icon" /></el-icon>
      </span>
      <span
        v-if="trend !== ''"
        class="stat-card__trend"
        :class="{ down: Number(trend) < 0 }"
      >
        {{ Number(trend) >= 0 ? '↑' : '↓' }} {{ Math.abs(Number(trend)) }}%
      </span>
    </div>
    <p class="stat-card__label">
      {{ label }}
    </p>
    <p class="stat-card__value">
      <span ref="valueRef">0</span><small v-if="suffix">{{ suffix }}</small>
    </p>
    <div class="stat-card__spark">
      <i
        v-for="(bar, index) in bars"
        :key="index"
        :style="{ height: `${bar}%` }"
      />
    </div>
  </article>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import useCountUp from '../composables/useCountUp'

const props = defineProps({
  label: { type: String, required: true },
  value: { type: Number, default: 0 },
  suffix: { type: String, default: '' },
  trend: { type: [Number, String], default: '' },
  tone: { type: String, default: 'brand' },
  icon: { type: [Object, Function], default: null },
  sparkline: { type: Array, default: () => [30, 45, 38, 60, 52, 72, 64, 82] }
})

const valueRef = ref(null)
const { display, start } = useCountUp(props.value)

watch(
  () => props.value,
  (next) => start(next)
)

onMounted(() => start(props.value))

watch(display, (v) => {
  if (valueRef.value) valueRef.value.textContent = v
})

const bars = computed(() => {
  const list = props.sparkline.length ? props.sparkline : [20]
  const max = Math.max(...list, 1)
  return list.map((n) => Math.max(12, Math.round((Number(n) / max) * 100)))
})
</script>

<style scoped>
.stat-card {
  position: relative;
  padding: 18px 20px 16px;
  overflow: hidden;
}

.stat-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.stat-card__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 10px;
  color: var(--brand-600);
  background: var(--brand-50);
}

.stat-card__trend {
  font-size: 12px;
  font-weight: 600;
  color: var(--success-strong);
}

.stat-card__trend.down {
  color: var(--danger-strong);
}

.stat-card__label {
  margin: 14px 0 4px;
  font-size: 13px;
  color: var(--ink-500);
}

.stat-card__value {
  margin: 0;
  font-size: 30px;
  line-height: 38px;
  font-weight: 700;
  letter-spacing: -0.02em;
  color: var(--ink-900);
}

.stat-card__value small {
  margin-left: 4px;
  font-size: 13px;
  font-weight: 500;
  color: var(--ink-400);
}

.stat-card__spark {
  display: flex;
  align-items: flex-end;
  gap: 3px;
  height: 34px;
  margin-top: 12px;
}

.stat-card__spark i {
  flex: 1;
  border-radius: 3px 3px 1px 1px;
  background: linear-gradient(180deg, rgb(37 99 235 / 55%), rgb(37 99 235 / 12%));
  transform-origin: bottom;
  animation: bar-grow 0.7s cubic-bezier(0.22, 0.8, 0.3, 1) both;
}

@keyframes bar-grow {
  from { transform: scaleY(0.1); opacity: 0.2; }
  to { transform: scaleY(1); opacity: 1; }
}

.tone-ai .stat-card__icon { color: var(--ai-strong); background: var(--ai-soft); }
.tone-ai .stat-card__spark i { background: linear-gradient(180deg, rgb(109 40 217 / 55%), rgb(109 40 217 / 12%)); }
.tone-success .stat-card__icon { color: var(--success-strong); background: var(--success-soft); }
.tone-success .stat-card__spark i { background: linear-gradient(180deg, rgb(4 120 87 / 50%), rgb(4 120 87 / 10%)); }
.tone-warning .stat-card__icon { color: var(--warning-strong); background: var(--warning-soft); }
.tone-warning .stat-card__spark i { background: linear-gradient(180deg, rgb(180 83 9 / 50%), rgb(180 83 9 / 10%)); }
</style>
