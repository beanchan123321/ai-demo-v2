<template>
  <div class="column-policy-panel" v-loading="loading">
    <!-- 顶部工具栏 -->
    <div class="policy-toolbar">
      <div class="policy-toolbar__left">
        <el-input
          v-model="keyword"
          placeholder="搜索字段名或注释"
          clearable
          size="small"
          style="width: 200px"
          :prefix-icon="Search"
        />
        <div class="policy-stats">
          <el-tag size="small" type="success" effect="plain">原值同步 {{ stats.sync }}</el-tag>
          <el-tag size="small" type="warning" effect="plain">脱敏同步 {{ stats.mask }}</el-tag>
          <el-tag size="small" type="info" effect="plain">忽略同步 {{ stats.exclude }}</el-tag>
        </div>
      </div>

      <div class="policy-toolbar__right">
        <el-button-group size="small">
          <el-button @click="applyPreset('business')">业务触达模式（默认）</el-button>
          <el-button @click="applyPreset('warehouse')">数仓分析模式</el-button>
        </el-button-group>
      </div>
    </div>

    <!-- 源表新增字段策略开关 -->
    <div class="schema-policy-bar">
      <span class="schema-policy-label">源表新增字段策略：</span>
      <el-radio-group
        :model-value="schemaChangePolicy"
        size="small"
        @update:model-value="val => emit('update:schemaChangePolicy', val)"
      >
        <el-radio-button value="WHITELIST">忽略新增字段（白名单，推荐）</el-radio-button>
        <el-radio-button value="BLACKLIST">自动同步新增字段</el-radio-button>
      </el-radio-group>
    </div>

    <!-- 字段策略配置表格 -->
    <el-table
      :data="filteredRows"
      border
      size="small"
      max-height="360"
      class="policy-table"
      empty-text="暂无字段数据，请先选择源数据源与源表"
    >
      <el-table-column label="字段名" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">
          <span class="col-name-text">{{ row.columnName }}</span>
          <el-tooltip
            v-if="row.dorisNotNullWithoutDefault && row.action === 'EXCLUDE'"
            content="目标 Doris 表该列为 NOT NULL 且无默认值，忽略同步将导致写入失败"
            placement="top"
          >
            <el-tag size="small" type="danger" effect="dark" style="margin-left: 6px">NOT NULL 冲突</el-tag>
          </el-tooltip>
        </template>
      </el-table-column>

      <el-table-column prop="dataType" label="类型" width="120" show-overflow-tooltip />
      <el-table-column prop="comment" label="注释" min-width="130" show-overflow-tooltip>
        <template #default="{ row }">
          <span>{{ row.comment || '-' }}</span>
        </template>
      </el-table-column>

      <el-table-column label="属性标签" width="145">
        <template #default="{ row }">
          <div class="tag-group">
            <el-tag v-if="row.primaryKey" size="small" type="primary" effect="plain">主键</el-tag>
            <el-tag v-else-if="row.sensitiveLevel === 'CREDENTIAL'" size="small" type="danger" effect="light">
              高危凭证
            </el-tag>
            <template v-else-if="row.sensitiveLevel === 'PII'">
              <el-tag size="small" type="warning" effect="light">敏感/触达</el-tag>
              <el-tooltip
                content="若下游用于发短信/发邮件请保持原值同步；若仅用于统计分析建议选择脱敏同步"
                placement="top"
              >
                <el-icon class="pii-hint-icon"><InfoFilled /></el-icon>
              </el-tooltip>
            </template>
            <span v-else class="muted-text">-</span>
          </div>
        </template>
      </el-table-column>

      <el-table-column label="处理策略" width="145">
        <template #default="{ row }">
          <el-tooltip
            v-if="row.primaryKey"
            content="主键用于 CDC 增量更新/删除定位，强制锁定为原值同步"
            placement="top"
          >
            <el-select :model-value="'SYNC'" size="small" disabled style="width: 100%">
              <el-option label="原值同步" value="SYNC" />
            </el-select>
          </el-tooltip>
          <el-select
            v-else
            :model-value="row.action"
            size="small"
            style="width: 100%"
            :class="{ 'is-credential-warn': row.sensitiveLevel === 'CREDENTIAL' && row.action === 'EXCLUDE' }"
            @change="val => handleActionChange(row, val)"
          >
            <el-option label="原值同步" value="SYNC" />
            <el-option label="脱敏同步" value="MASK" />
            <el-option label="忽略同步" value="EXCLUDE" />
          </el-select>
        </template>
      </el-table-column>

      <el-table-column label="脱敏规则与预览" min-width="210">
        <template #default="{ row }">
          <div v-if="row.action === 'MASK'" class="mask-cell">
            <el-select
              :model-value="row.maskRule || 'PHONE_MASK'"
              size="small"
              style="width: 120px"
              @change="val => handleMaskRuleChange(row, val)"
            >
              <el-option label="手机号掩码" value="PHONE_MASK" />
              <el-option label="邮箱掩码" value="EMAIL_MASK" />
              <el-option label="证件/卡号" value="ID_CARD_MASK" />
              <el-option label="姓名掩码" value="NAME_MASK" />
              <el-option label="SHA256加盐" value="HASH_SHA256" />
            </el-select>
            <span class="mask-preview">{{ previewMask(row.maskRule || 'PHONE_MASK') }}</span>
          </div>
          <span v-else class="muted-text">-</span>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script setup>
import { ref, computed } from 'vue';
import { Search, InfoFilled } from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';

const props = defineProps({
  rows: { type: Array, default: () => [] },
  schemaChangePolicy: { type: String, default: 'WHITELIST' },
  loading: { type: Boolean, default: false }
});

const emit = defineEmits(['update:rows', 'update:schemaChangePolicy']);

const keyword = ref('');

const filteredRows = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  if (!kw) return props.rows;
  return props.rows.filter(
    r =>
      (r.columnName && r.columnName.toLowerCase().includes(kw)) ||
      (r.comment && r.comment.toLowerCase().includes(kw))
  );
});

const stats = computed(() => {
  let sync = 0;
  let mask = 0;
  let exclude = 0;
  for (const r of props.rows) {
    if (r.action === 'MASK') mask++;
    else if (r.action === 'EXCLUDE') exclude++;
    else sync++;
  }
  return { sync, mask, exclude };
});

function previewMask(rule) {
  return (
    {
      PHONE_MASK: '138****1234',
      EMAIL_MASK: 'a***@company.com',
      ID_CARD_MASK: '310101********1234',
      NAME_MASK: '张*',
      HASH_SHA256: 'sha256:8f4e...'
    }[rule] || '***'
  );
}

async function handleActionChange(row, nextAction) {
  const prevAction = row.action;
  if (prevAction === nextAction) return;

  if (row.sensitiveLevel === 'CREDENTIAL' && prevAction === 'EXCLUDE' && nextAction !== 'EXCLUDE') {
    try {
      await ElMessageBox.confirm(
        `字段 [${row.columnName}] 属于高危凭证类字段（如密码/密钥/Token），强烈建议忽略同步。确定要改为「${
          nextAction === 'MASK' ? '脱敏同步' : '原值同步'
        }」吗？本次放行将留存审计日志。`,
        '高危凭证字段同步确认',
        {
          confirmButtonText: '确认放行',
          cancelButtonText: '保持忽略',
          type: 'warning'
        }
      );
    } catch {
      return;
    }
  }

  const updated = props.rows.map(item => {
    if (item.columnName !== row.columnName) return item;
    return {
      ...item,
      action: nextAction,
      maskRule: nextAction === 'MASK' ? item.maskRule || item.recommendedMaskRule || 'PHONE_MASK' : null
    };
  });
  emit('update:rows', updated);
}

function handleMaskRuleChange(row, nextRule) {
  const updated = props.rows.map(item =>
    item.columnName === row.columnName ? { ...item, maskRule: nextRule } : item
  );
  emit('update:rows', updated);
}

function applyPreset(mode) {
  const updated = props.rows.map(item => {
    if (item.primaryKey) {
      return { ...item, action: 'SYNC', maskRule: null };
    }
    if (item.sensitiveLevel === 'CREDENTIAL') {
      return { ...item, action: 'EXCLUDE', maskRule: null };
    }
    if (item.sensitiveLevel === 'PII') {
      if (mode === 'warehouse') {
        return { ...item, action: 'MASK', maskRule: item.recommendedMaskRule || 'PHONE_MASK' };
      }
      return { ...item, action: 'SYNC', maskRule: null };
    }
    return { ...item, action: 'SYNC', maskRule: null };
  });
  emit('update:rows', updated);
}
</script>

<style scoped>
.column-policy-panel {
  background: #ffffff;
  border: 1px solid var(--el-border-color-lighter, #ebeef5);
  border-radius: 8px;
  padding: 12px;
}

.policy-toolbar {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.policy-toolbar__left {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.policy-stats {
  display: flex;
  align-items: center;
  gap: 6px;
}

.schema-policy-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
  font-size: 12px;
  color: var(--el-text-color-regular, #606266);
}

.schema-policy-label {
  font-weight: 500;
}

.col-name-text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
}

.tag-group {
  display: flex;
  align-items: center;
  gap: 4px;
}

.pii-hint-icon {
  color: var(--el-color-warning, #e6a23c);
  cursor: help;
  font-size: 14px;
}

.mask-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.mask-preview {
  font-size: 12px;
  color: var(--el-text-color-secondary, #909399);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}

.muted-text {
  color: var(--el-text-color-placeholder, #c0c4cc);
}

.is-credential-warn :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--el-color-danger, #f56c6c) inset;
}
</style>
