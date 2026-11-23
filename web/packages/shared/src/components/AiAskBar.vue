<template>
  <section
    class="ai-ask"
    aria-label="AI 智能指令栏"
  >
    <span class="ai-ask__badge">AI</span>
    <span class="ai-ask__label">试试问 AI</span>
    <el-input
      v-model="keyword"
      class="ai-ask__input"
      :placeholder="placeholder"
      @keyup.enter="ask"
    />
    <el-button
      class="ai-ask__action"
      @click="ask"
    >
      <el-icon :size="16">
        <MagicStick />
      </el-icon>
      <span>开始分析</span>
    </el-button>
  </section>
</template>

<script setup>
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { MagicStick } from '@element-plus/icons-vue'

defineProps({
  hint: { type: String, default: '用自然语言查询、总结或生成报表' },
  placeholder: { type: String, default: '例如：查找未分配角色的用户' }
})

const keyword = ref('')

function ask() {
  const text = keyword.value.trim()
  if (!text) {
    ElMessage.warning('请先输入要查询或分析的内容')
    return
  }
  ElMessage.success(`已提交给 AI 助手：${text}`)
  keyword.value = ''
}
</script>

<style scoped>
/* Figma 108:87：白底 / 边框 #cbd5e1 / 圆角 14 / padding 20x14 / 高 72 */
.ai-ask {
  display: flex;
  align-items: center;
  gap: 16px;
  height: 72px;
  padding: 14px 20px;
  background: var(--surface-card);
  border: 1px solid var(--border-strong);
  border-radius: var(--radius-lg);
}

.ai-ask__badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 26px;
  flex-shrink: 0;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  color: var(--brand-600);
  background: var(--brand-50);
}

.ai-ask__label {
  flex-shrink: 0;
  font-size: 14px;
  line-height: 22px;
  color: var(--ink-500);
  white-space: nowrap;
}

.ai-ask__input {
  flex: 1;
  min-width: 160px;
}

.ai-ask__input :deep(.el-input__wrapper) {
  height: 44px;
  border-radius: 8px;
  box-shadow: 0 0 0 1px var(--border-strong) inset;
  padding: 0 12px;
}

.ai-ask__input :deep(.el-input__inner) {
  font-size: 14px;
}

.ai-ask__input :deep(.el-input__inner::placeholder) {
  color: var(--ink-400);
}

.ai-ask__action {
  width: 104px;
  height: 40px;
  flex-shrink: 0;
  gap: 6px;
  padding: 0 12px;
  font-size: 14px;
  font-weight: 500;
  color: var(--ink-700);
  background: var(--brand-50);
  border: 1px solid var(--border-strong);
  border-radius: var(--radius-sm);
}

.ai-ask__action:hover {
  color: var(--brand-600);
  background: var(--brand-100);
  border-color: var(--brand-500);
}

@media (width <= 900px) {
  .ai-ask {
    height: auto;
    flex-wrap: wrap;
    padding: 12px 16px;
  }

  .ai-ask__input {
    order: 4;
    flex-basis: 100%;
  }
}
</style>

