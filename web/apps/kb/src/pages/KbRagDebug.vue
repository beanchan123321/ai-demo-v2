<template>
  <AiPageShell class="kb-rag-debug-page">
    <!-- 顶部调试控制台 -->
    <el-card
      shadow="never"
      class="toolbar-card tm-card ai-card-tech"
    >
      <div class="debug-header">
        <div class="debug-header__title">
          <span class="page-heading">RAG 检索命中调试</span>
          <el-tag
            v-if="result.mode"
            size="small"
            :type="result.mode === 'HYBRID' ? 'success' : 'info'"
          >
            {{ result.mode === 'HYBRID' ? '混合向量 + 全文检索' : 'DB 关键词降级召回' }}
          </el-tag>
          <span
            v-if="result.latencyMs !== null"
            class="ai-kpi-num latency-badge"
          >
            耗时 {{ result.latencyMs }} ms
          </span>
        </div>
      </div>

      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        class="debug-form"
      >
        <div class="debug-main-row">
          <el-form-item
            label="目标知识空间"
            prop="kbId"
            style="width: 240px"
          >
            <el-select
              v-model="form.kbId"
              placeholder="选择知识空间"
              style="width: 100%"
              @change="onSpaceSelected"
            >
              <el-option
                v-for="sp in spaceList"
                :key="String(sp.id)"
                :label="sp.name"
                :value="String(sp.id)"
              />
            </el-select>
          </el-form-item>

          <el-form-item
            label="测试提问 / 检索 Query"
            prop="query"
            class="query-input-item"
          >
            <el-input
              v-model="form.query"
              placeholder="输入业务问题或关键词，按下回车或点击执行调试..."
              clearable
              @keyup.enter="onRunDebug"
            />
          </el-form-item>

          <el-form-item
            label=" "
            class="action-item"
          >
            <div class="ai-filter-actions">
              <el-button
                class="ai-btn-primary ai-btn-lock"
                :icon="Search"
                :loading="running"
                @click="onRunDebug"
              >
                执行调试
              </el-button>
              <el-button
                class="ai-btn-secondary"
                :icon="RefreshRight"
                @click="onReset"
              >
                重置
              </el-button>
            </div>
          </el-form-item>
        </div>

        <!-- 调试参数覆写面板（内嵌面板 10px 圆角） -->
        <div class="params-panel">
          <div class="params-panel__item">
            <span class="param-label">TopK</span>
            <el-input-number
              v-model="form.topK"
              :min="1"
              :max="20"
              size="small"
            />
          </div>
          <div class="params-panel__item">
            <span class="param-label">向量权重</span>
            <el-input-number
              v-model="form.vectorWeight"
              :min="0"
              :max="1"
              :step="0.1"
              :precision="2"
              size="small"
            />
          </div>
          <div class="params-panel__item">
            <span class="param-label">BM25 权重</span>
            <el-input-number
              v-model="form.bm25Weight"
              :min="0"
              :max="1"
              :step="0.1"
              :precision="2"
              size="small"
            />
          </div>
          <div class="params-panel__item">
            <span class="param-label">Rerank 精排</span>
            <el-switch v-model="form.rerankEnabled" />
          </div>
          <div class="params-panel__item">
            <span class="param-label">Rerank 阈值</span>
            <el-input-number
              v-model="form.rerankThreshold"
              :min="0"
              :max="1"
              :step="0.05"
              :precision="2"
              size="small"
            />
          </div>
        </div>
      </el-form>
    </el-card>

    <!-- 命中切片列表 -->
    <el-card
      shadow="never"
      class="tm-card ai-card-tech"
    >
      <template #header>
        <div class="result-header">
          <span>命中切片与多路分数拆解（{{ result.hits.length }} 条）</span>
          <span
            v-if="result.kbName"
            class="muted-hint"
          >
            空间：{{ result.kbName }} · TopK={{ result.effectiveTopK }} · 阈值={{ result.rerankThreshold }}
          </span>
        </div>
      </template>

      <AiLoadingState
        v-if="running"
        variant="list"
        :rows="6"
      />

      <AiEmptyState
        v-else-if="!result.hits.length"
        description="请选择知识空间并输入问题执行 RAG 检索命中调试"
      />

      <div
        v-else
        class="hits-list"
      >
        <div
          v-for="(hit, idx) in result.hits"
          :key="String(hit.chunkId || idx)"
          class="hit-card"
        >
          <div class="hit-card__top">
            <div class="hit-card__title">
              <el-tag
                size="small"
                type="primary"
                class="pill-tag"
              >
                #{{ idx + 1 }}
              </el-tag>
              <span>{{ hit.docTitle }}</span>
            </div>
            <div class="hit-scores">
              <span class="score-pill">Vector: {{ hit.vectorScore }}</span>
              <span class="score-pill">BM25: {{ hit.bm25Score }}</span>
              <span class="score-pill">RRF: {{ hit.rrfScore }}</span>
              <span class="score-pill">Rerank: {{ hit.rerankScore }}</span>
              <span class="score-pill score-pill--final ai-kpi-num">Final: {{ hit.finalScore }}</span>
            </div>
          </div>
          <div class="hit-card__content">
            {{ hit.content }}
          </div>
        </div>
      </div>
    </el-card>
  </AiPageShell>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue';
import { RefreshRight, Search } from '@element-plus/icons-vue';
import { AiPageShell } from '@web/shared';
import { scrollToFirstFormError } from '@web/shared/utils/formUX';
import { notifyError } from '@web/shared/utils/notify';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';
import AiLoadingState from '@web/shared/src/components/AiLoadingState.vue';
import { debugKbRetrieval, getKbBase, getVisibleSpaceTree } from '@web/shared/src/api/kb/index.js';

const formRef = ref(null);
const spaceList = ref([]);
const running = ref(false);

const form = reactive({
  kbId: '',
  query: '',
  topK: 5,
  vectorWeight: 0.6,
  bm25Weight: 0.4,
  rerankEnabled: true,
  rerankThreshold: 0.35
});

const rules = {
  kbId: [{ required: true, message: '请选择目标知识空间', trigger: 'change' }],
  query: [{ required: true, message: '请输入测试问题', trigger: 'blur' }]
};

const result = reactive({
  kbName: '',
  mode: '',
  effectiveTopK: 5,
  rerankThreshold: 0.35,
  latencyMs: null,
  hits: []
});

const loadSpaces = async () => {
  try {
    const res = await getVisibleSpaceTree();
    spaceList.value = Array.isArray(res?.data) ? res.data : [];
    if (spaceList.value.length && !form.kbId) {
      form.kbId = String(spaceList.value[0].id);
      await onSpaceSelected(form.kbId);
    }
  } catch {
    spaceList.value = [];
  }
};

const onSpaceSelected = async (kbId) => {
  if (!kbId) return;
  try {
    const res = await getKbBase(kbId);
    const b = res?.data;
    if (b) {
      form.topK = b.ragTopK ?? 5;
      form.vectorWeight = b.ragVectorWeight ?? 0.6;
      form.bm25Weight = b.ragBm25Weight ?? 0.4;
      form.rerankEnabled = b.ragRerankEnabled !== false;
      form.rerankThreshold = b.ragRerankThreshold ?? 0.35;
    }
  } catch {
    // 忽略读取空间默认参数失败
  }
};

const onRunDebug = async () => {
  if (!formRef.value) return;
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) {
    scrollToFirstFormError(formRef.value);
    return;
  }
  running.value = true;
  try {
    const res = await debugKbRetrieval({
      kbId: form.kbId,
      query: form.query.trim(),
      topK: form.topK,
      vectorWeight: form.vectorWeight,
      bm25Weight: form.bm25Weight,
      rerankEnabled: form.rerankEnabled,
      rerankThreshold: form.rerankThreshold
    });
    const d = res?.data || {};
    result.kbName = d.kbName || '';
    result.mode = d.mode || 'DB_FALLBACK';
    result.effectiveTopK = d.effectiveTopK ?? form.topK;
    result.rerankThreshold = d.rerankThreshold ?? form.rerankThreshold;
    result.latencyMs = d.latencyMs ?? 0;
    result.hits = Array.isArray(d.hits) ? d.hits : [];
  } catch (err) {
    notifyError(err?.message || 'RAG 检索调试失败');
  } finally {
    running.value = false;
  }
};

const onReset = () => {
  form.query = '';
  result.hits = [];
  result.mode = '';
  result.latencyMs = null;
  if (form.kbId) onSpaceSelected(form.kbId);
};

onMounted(() => {
  loadSpaces();
});
</script>

<style scoped>
.kb-rag-debug-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.debug-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.debug-header__title {
  display: flex;
  align-items: center;
  gap: 10px;
}

.page-heading {
  font-size: 16px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.latency-badge {
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.debug-main-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 12px;
}

.query-input-item {
  flex: 1;
  min-width: 260px;
}

.params-panel {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 18px;
  padding: 12px 14px;
  border-radius: 10px;
  background: var(--ai-bg-subtle);
  border: 1px solid var(--ai-border-light);
}

.params-panel__item {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.param-label {
  font-size: 12px;
  color: var(--ai-text-secondary);
}

.result-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-weight: 600;
}

.muted-hint {
  font-size: 12px;
  font-weight: 400;
  color: var(--ai-text-secondary);
}

.hits-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.hit-card {
  padding: 14px 16px;
  border-radius: 10px;
  border: 1px solid var(--ai-border-light);
  background: var(--ai-bg-card);
}

.hit-card__top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 10px;
}

.hit-card__title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 600;
  color: var(--ai-text-primary);
}

.pill-tag {
  border-radius: 999px;
}

.hit-scores {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.score-pill {
  padding: 2px 8px;
  font-size: 12px;
  border-radius: 999px;
  color: var(--ai-text-secondary);
  background: var(--ai-bg-subtle);
}

.score-pill--final {
  font-weight: 600;
  color: var(--ai-color-primary);
}

.hit-card__content {
  font-size: 13px;
  line-height: 1.65;
  color: var(--ai-text-body);
  white-space: pre-wrap;
}

@media (max-width: 767.98px) {
  .debug-main-row {
    flex-direction: column;
    align-items: stretch;
  }
  .debug-main-row :deep(.el-form-item) {
    width: 100% !important;
    min-width: 0;
  }
}
</style>
