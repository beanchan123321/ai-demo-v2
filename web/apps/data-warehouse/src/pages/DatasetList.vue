<!-- @AI-GEN:2026-11-24 [FIX] by [Codex] vue_developer - 数据集页对齐 DatasetController/DatasetGroupController 真实契约：分组树 CRUD、db/sql/api 表单、字段抽屉、预览/导出、引用与 Doris 同步 -->
<template>
  <div class="page-shell dw-page dataset-layout">
    <aside class="panel-card dataset-panel">
      <div class="dataset-panel__head">
        <span class="dataset-panel__title">数据集分组</span>
        <el-button
          class="dataset-panel__add"
          link
          type="primary"
          aria-label="新增分组"
          @click="openCreateGroup()"
        >
          <el-icon>
            <Plus />
          </el-icon>
        </el-button>
      </div>
      <nav
        class="dataset-panel__body"
        aria-label="数据集分组导航"
      >
        <button
          class="group-item"
          :class="{ 'is-active': !query.groupId }"
          type="button"
          :aria-current="!query.groupId ? 'page' : undefined"
          @click="selectGroup('')"
        >
          全部数据集
        </button>
        <div
          v-if="groupLoading && !flatGroups.length"
          class="group-empty"
        >
          分组加载中…
        </div>
        <div
          v-if="groupError"
          class="group-error"
        >
          <span>分组加载失败，列表筛选仍可用</span>
          <el-button
            link
            type="primary"
            @click="loadGroupTree"
          >
            重试
          </el-button>
        </div>
        <div
          v-for="node in flatGroups"
          :key="node.id"
          class="group-row"
          :class="{ 'is-active': query.groupId === node.id }"
          :style="{ paddingLeft: groupIndent(node) }"
        >
          <button
            class="group-item"
            :class="{ 'is-active': query.groupId === node.id }"
            type="button"
            :title="node.name"
            :aria-current="query.groupId === node.id ? 'page' : undefined"
            @click="selectGroup(node.id)"
          >
            {{ node.name }}
          </button>
          <span class="group-actions">
            <el-button
              link
              type="primary"
              :aria-label="'在 ' + node.name + ' 下新增子分组'"
              title="新增子分组"
              @click.stop="openCreateGroup(node)"
            >
              <el-icon>
                <Plus />
              </el-icon>
            </el-button>
            <el-button
              link
              type="primary"
              :aria-label="'重命名分组 ' + node.name"
              title="重命名"
              @click.stop="openRenameGroup(node)"
            >
              <el-icon>
                <EditPen />
              </el-icon>
            </el-button>
            <el-button
              link
              type="danger"
              :loading="groupDeletingId === node.id"
              :aria-label="'删除分组 ' + node.name"
              title="删除"
              @click.stop="handleDeleteGroup(node)"
            >
              <el-icon v-if="groupDeletingId !== node.id">
                <Delete />
              </el-icon>
            </el-button>
          </span>
        </div>
        <div
          v-if="!groupLoading && !groupError && !flatGroups.length"
          class="group-empty"
        >
          暂无分组，点击右上角「+」新建
        </div>
      </nav>
    </aside>

    <div class="dataset-main">
      <FilterBar
        :loading="loading"
        @search="handleSearch"
        @reset="handleReset"
      >
        <el-form-item label="关键词">
          <el-input
            v-model="query.keyword"
            placeholder="搜索数据集名称"
            clearable
            style="width: 220px"
            @keyup.enter="handleSearch"
          />
        </el-form-item>
      </FilterBar>

      <section class="panel-card table-card">
        <div class="table-toolbar">
          <el-button
            type="primary"
            @click="openCreate"
          >
            <el-icon>
              <Plus />
            </el-icon>
            <span>新建数据集</span>
          </el-button>
        </div>
        <div class="panel-card__body table-body">
          <div
            v-if="loading && !list.length"
            class="skeleton-list"
            aria-label="加载中"
          >
            <div
              v-for="index in 5"
              :key="index"
              class="skeleton-row shimmer"
            />
          </div>
          <el-table
            v-else
            v-loading="loading"
            :data="list"
            row-key="id"
            class="data-table"
            element-loading-text="加载中..."
          >
            <el-table-column
              prop="name"
              label="名称"
              min-width="260"
            >
              <template #default="{ row }">
                <span class="strong">{{ row.name || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column
              label="类型"
              width="110"
            >
              <template #default="{ row }">
                <el-tag
                  effect="plain"
                  size="small"
                >
                  {{ typeLabel(row) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column
              prop="datasourceName"
              label="数据源"
              min-width="190"
            >
              <template #default="{ row }">
                <span
                  class="cell-ellipsis"
                  :title="row.datasourceName"
                >{{ row.datasourceName || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column
              label="创建人"
              width="100"
            >
              <template #default="{ row }">
                <span class="cell-ellipsis">{{ row.createBy || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column
              prop="createTime"
              label="创建时间"
              width="165"
              sortable
            >
              <template #default="{ row }">
                <span class="muted">{{ formatDateTime(row.createTime) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              label="Doris"
              width="110"
            >
              <template #default="{ row }">
                <el-tag
                  effect="plain"
                  size="small"
                  :type="dorisSynced(row) ? 'success' : 'info'"
                  :title="row.dorisTable || ''"
                >
                  {{ dorisSynced(row) ? '已同步' : '未同步' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column
              label="操作"
              width="330"
              fixed="right"
            >
              <template #default="{ row }">
                <div class="row-actions">
                  <el-button
                    link
                    type="primary"
                    @click="openPreview(row)"
                  >
                    预览
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    @click="openFields(row)"
                  >
                    字段
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    @click="openRefs(row)"
                  >
                    引用
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    :loading="syncingId === row.id"
                    :disabled="syncingId !== '' && syncingId !== row.id"
                    @click="handleSyncDoris(row)"
                  >
                    同步
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    @click="openEdit(row)"
                  >
                    编辑
                  </el-button>
                  <el-button
                    link
                    type="danger"
                    :loading="deletingId === row.id"
                    :disabled="deletingId !== '' && deletingId !== row.id"
                    @click="handleDelete(row)"
                  >
                    删除
                  </el-button>
                </div>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState
                :title="loadError ? '数据集加载失败' : '暂无数据集'"
                :description="loadError ? '请检查网络或稍后重试，已保留当前筛选条件。' : '点击“新建数据集”沉淀第一个分析口径。'"
              >
                <el-button
                  v-if="loadError"
                  type="primary"
                  plain
                  @click="handleSearch"
                >
                  重新加载
                </el-button>
                <el-button
                  v-else
                  link
                  type="primary"
                  @click="handleReset"
                >
                  重置筛选
                </el-button>
              </EmptyState>
            </template>
          </el-table>
          <el-pagination
            v-model:current-page="query.pageNum"
            v-model:page-size="query.pageSize"
            :total="total"
            :page-sizes="[10, 20, 50]"
            layout="total, sizes, prev, pager, next, jumper"
            @current-change="handlePageChange"
            @size-change="handleSizeChange"
          />
        </div>
      </section>
    </div>

    <el-drawer
      v-model="previewVisible"
      :title="previewTitle"
      size="min(760px, 96vw)"
      destroy-on-close
      @closed="resetPreview"
    >
      <div class="preview">
        <div class="preview-meta">
          <div class="meta-item">
            <span class="meta-label">数据源</span>
            <span class="meta-value">{{ previewRow?.datasourceName || '-' }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">分组</span>
            <span class="meta-value">{{ previewGroupName }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">类型</span>
            <span class="meta-value">{{ previewRow ? typeLabel(previewRow) : '-' }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">总行数</span>
            <span class="meta-value mono">{{ previewTotal ? formatNumber(previewTotal) : '-' }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">创建人</span>
            <span class="meta-value">{{ previewRow?.createBy || '-' }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">创建时间</span>
            <span class="meta-value">{{ formatDateTime(previewRow?.createTime) }}</span>
          </div>
        </div>

        <section class="preview-section">
          <h4 class="preview-title">
            数据配置
          </h4>
          <pre class="sql-block mono">{{ previewConfigText }}</pre>
        </section>

        <section class="preview-section">
          <div class="preview-section__head">
            <h4 class="preview-title">
              数据预览
            </h4>
            <el-button
              type="primary"
              plain
              size="small"
              :loading="exporting"
              :disabled="exporting || previewLoading || !previewRows.length"
              @click="handleExport"
            >
              导出 Excel
            </el-button>
          </div>
          <div
            v-if="previewLoading && !previewRows.length"
            class="skeleton-list"
            aria-label="预览加载中"
          >
            <div
              v-for="index in 4"
              :key="index"
              class="skeleton-row shimmer"
            />
          </div>
          <EmptyState
            v-else-if="previewError"
            title="预览加载失败"
            description="请检查数据源连通性或稍后重试，当前数据集配置未被修改。"
          >
            <el-button
              type="primary"
              plain
              @click="loadPreview"
            >
              重新加载
            </el-button>
          </EmptyState>
          <template v-else>
            <div v-loading="previewLoading">
              <el-table
                v-if="previewRows.length"
                :data="previewRows"
                size="small"
                class="field-table preview-table"
                max-height="420"
              >
                <el-table-column
                  v-for="column in previewColumns"
                  :key="column.key"
                  :prop="column.key"
                  :label="column.label"
                  min-width="140"
                  show-overflow-tooltip
                />
              </el-table>
              <EmptyState
                v-else
                title="暂无预览数据"
                description="当前数据集查询结果为空，请调整 SQL 或源表配置后重试。"
              />
            </div>
            <el-pagination
              v-if="previewTotal > 0"
              v-model:current-page="previewQuery.pageNum"
              v-model:page-size="previewQuery.pageSize"
              :total="previewTotal"
              :page-sizes="[20, 50, 100]"
              layout="total, sizes, prev, pager, next"
              size="small"
              @current-change="handlePreviewPageChange"
              @size-change="handlePreviewSizeChange"
            />
          </template>
        </section>
      </div>
    </el-drawer>

    <el-drawer
      v-model="fieldVisible"
      :title="fieldTitle"
      size="min(1040px, 98vw)"
      destroy-on-close
      :before-close="handleFieldBeforeClose"
      @closed="resetFields"
    >
      <div class="field-drawer">
        <div
          v-if="fieldLoading && !fields.length"
          class="skeleton-list"
          aria-label="字段加载中"
        >
          <div
            v-for="index in 6"
            :key="index"
            class="skeleton-row shimmer"
          />
        </div>
        <EmptyState
          v-else-if="fieldError"
          title="字段加载失败"
          description="请检查网络或稍后重试，已保留当前数据集配置。"
        >
          <el-button
            type="primary"
            plain
            @click="loadFields"
          >
            重新加载
          </el-button>
        </EmptyState>
        <el-table
          v-else
          v-loading="fieldLoading"
          :data="fields"
          row-key="id"
          size="small"
          class="field-table"
          max-height="calc(100vh - 260px)"
        >
          <el-table-column
            prop="columnIndex"
            label="序号"
            width="64"
          >
            <template #default="{ $index }">
              <span class="muted">{{ $index + 1 }}</span>
            </template>
          </el-table-column>
          <el-table-column
            prop="originName"
            label="字段名"
            min-width="130"
          >
            <template #default="{ row }">
              <span
                class="mono cell-ellipsis"
                :title="row.originName"
              >{{ row.originName || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column
            label="显示名称"
            min-width="150"
          >
            <template #default="{ row }">
              <el-input
                v-model="row.name"
                maxlength="64"
                placeholder="显示名称"
              />
            </template>
          </el-table-column>
          <el-table-column
            label="维度/指标"
            width="120"
          >
            <template #default="{ row }">
              <el-select
                v-model="row.groupType"
                placeholder="选择"
              >
                <el-option
                  label="维度"
                  value="d"
                />
                <el-option
                  label="指标"
                  value="q"
                />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column
            label="数据类型"
            width="120"
          >
            <template #default="{ row }">
              <el-select
                v-model="row.deType"
                placeholder="默认"
                clearable
              >
                <el-option
                  v-for="item in deTypeOptions"
                  :key="item.value"
                  :label="item.label"
                  :value="item.value"
                />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column
            label="长度"
            width="110"
          >
            <template #default="{ row }">
              <el-input-number
                v-model="row.fieldLength"
                :min="1"
                :max="65535"
                controls-position="right"
                placeholder="不限"
              />
            </template>
          </el-table-column>
          <el-table-column
            label="启用"
            width="82"
          >
            <template #default="{ row }">
              <el-switch
                v-model="row.checked"
                :active-value="1"
                :inactive-value="0"
              />
            </template>
          </el-table-column>
          <el-table-column
            label="主键"
            width="82"
          >
            <template #default="{ row }">
              <el-switch
                v-model="row.isPrimary"
                :active-value="1"
                :inactive-value="0"
              />
            </template>
          </el-table-column>
          <el-table-column
            label="来源"
            width="86"
          >
            <template #default="{ row }">
              <el-tag
                size="small"
                effect="plain"
                :type="extFieldTagType(row.extField)"
              >
                {{ extFieldLabel(row.extField) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column
            label="操作"
            width="112"
            fixed="right"
          >
            <template #default="{ row }">
              <el-button
                link
                type="primary"
                :loading="copyingFieldId === row.id"
                :disabled="!!copyingFieldId || !!deletingFieldId"
                @click="handleCopyField(row)"
              >
                复制
              </el-button>
              <el-button
                link
                type="danger"
                :loading="deletingFieldId === row.id"
                :disabled="!!copyingFieldId || !!deletingFieldId"
                @click="handleDeleteField(row)"
              >
                删除
              </el-button>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState
              title="暂无字段"
              description="该数据集尚未提取到字段，保存数据集配置后会自动同步字段。"
            />
          </template>
        </el-table>
      </div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="closeFieldDrawer">
            取消
          </el-button>
          <el-button
            type="primary"
            :loading="fieldSaving"
            :disabled="fieldSaving || fieldLoading || fieldError || !fields.length"
            @click="saveFields"
          >
            保存字段
          </el-button>
        </div>
      </template>
    </el-drawer>

    <el-dialog
      v-model="refsVisible"
      title="引用关系"
      width="min(640px, 94vw)"
      :close-on-click-modal="false"
      @closed="resetRefs"
    >
      <div
        v-loading="refsLoading"
        class="refs-body"
        element-loading-text="加载中..."
      >
        <EmptyState
          v-if="refsError"
          title="引用关系加载失败"
          description="请检查网络或稍后重试。"
        >
          <el-button
            type="primary"
            plain
            @click="loadRefs"
          >
            重新加载
          </el-button>
        </EmptyState>
        <template v-else-if="!refsLoading">
          <p
            v-if="refsEmpty"
            class="refs-tip"
          >
            「{{ refsRow?.name || '该数据集' }}」暂无引用，可安全用于新的分析场景。
          </p>
          <section class="refs-section">
            <h4 class="preview-title">
              驾驶舱面板
            </h4>
            <ul
              v-if="refPanels.length"
              class="refs-list"
            >
              <li
                v-for="item in refPanels"
                :key="item.id || item.name"
              >
                {{ item.name || item.title || '-' }}
                <span
                  v-if="item.owner"
                  class="muted"
                > · {{ item.owner }}</span>
              </li>
            </ul>
            <p
              v-else
              class="refs-empty"
            >
              暂无驾驶舱面板引用。
            </p>
          </section>
          <section class="refs-section">
            <h4 class="preview-title">
              开放接口
            </h4>
            <div
              v-if="refsPublishedApi"
              class="refs-api"
            >
              <span class="strong">{{ refsPublishedApi.name || refsPublishedApi.apiCode || '-' }}</span>
              <span class="muted">接口编码：{{ refsPublishedApi.apiCode || '-' }}</span>
              <el-tag
                size="small"
                effect="plain"
                :type="isPublished(refsPublishedApi.status) ? 'success' : 'info'"
              >
                {{ isPublished(refsPublishedApi.status) ? '已发布' : '未发布' }}
              </el-tag>
            </div>
            <p
              v-else
              class="refs-empty"
            >
              暂无已发布开放接口。
            </p>
          </section>
        </template>
      </div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="refsVisible = false">
            关闭
          </el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog
      v-model="dialogVisible"
      class="dw-dataset-dialog"
      :title="editingId ? '编辑数据集' : '新建数据集'"
      width="800px"
      top="8vh"
      :close-on-click-modal="false"
      :before-close="handleBeforeClose"
      @closed="handleDialogClosed"
    >
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        @submit.prevent
      >
        <el-form-item
          label="数据集名称"
          prop="name"
        >
          <el-input
            v-model="form.name"
            maxlength="100"
            show-word-limit
            placeholder="请输入数据集名称"
          />
        </el-form-item>
        <el-form-item
          label="所属分组"
          prop="groupId"
        >
          <el-select
            v-model="form.groupId"
            placeholder="选择分组"
            filterable
            :loading="groupLoading"
          >
            <el-option
              v-for="item in datasetGroupOptions"
              :key="item.id"
              :label="item.label"
              :value="item.id"
            />
          </el-select>
          <div
            v-if="!groupLoading && !flatGroups.length"
            class="form-help"
          >
            <span>暂无分组，请先</span>
            <el-button
              link
              type="primary"
              @click="openCreateGroup()"
            >
              新建分组
            </el-button>
          </div>
        </el-form-item>
        <el-form-item
          label="数据源"
          prop="datasourceId"
        >
          <el-select
            v-model="form.datasourceId"
            placeholder="选择数据源"
            filterable
            :loading="datasourceLoading"
            @change="handleDatasourceChange"
          >
            <el-option
              v-for="item in datasourceSelectOptions"
              :key="item.id"
              :label="item.name"
              :value="item.id"
            />
          </el-select>
          <div
            v-if="datasourceError"
            class="form-help form-help--error"
          >
            <span>数据源加载失败</span>
            <el-button
              link
              type="primary"
              @click="loadDatasourceOptions"
            >
              重试
            </el-button>
          </div>
          <div
            v-else-if="!datasourceLoading && !datasourceSelectOptions.length"
            class="form-help"
          >
            {{ datasourceEmptyText }}
          </div>
        </el-form-item>
        <el-form-item
          label="数据集类型"
          prop="type"
        >
          <el-radio-group
            v-model="form.type"
            @change="handleTypeChange"
          >
            <el-radio-button value="db">
              数据库表
            </el-radio-button>
            <el-radio-button value="sql">
              自定义 SQL
            </el-radio-button>
            <el-radio-button value="api">
              API 数据
            </el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item
          v-if="form.type === 'db'"
          label="源表"
          prop="tableName"
        >
          <el-select
            v-model="form.tableName"
            placeholder="选择源表"
            filterable
            :loading="tableLoading"
            :disabled="!form.datasourceId"
          >
            <el-option
              v-for="item in tableOptions"
              :key="item.name"
              :label="item.label"
              :value="item.name"
            />
          </el-select>
          <div
            v-if="tableError"
            class="form-help form-help--error"
          >
            <span>源表加载失败</span>
            <el-button
              link
              type="primary"
              @click="loadTables"
            >
              重试
            </el-button>
          </div>
          <div
            v-else-if="form.datasourceId && !tableLoading && !tableOptions.length"
            class="form-help"
          >
            该数据源暂无数据表。
          </div>
          <div
            v-else-if="!form.datasourceId"
            class="form-help"
          >
            请先选择数据源。
          </div>
        </el-form-item>
        <el-form-item
          v-if="form.type === 'sql'"
          label="查询 SQL"
          prop="sqlText"
        >
          <el-input
            v-model="form.sqlText"
            type="textarea"
            :rows="7"
            class="mono"
            placeholder="SELECT ...（仅支持 SELECT 查询）"
          />
        </el-form-item>
        <el-form-item
          v-if="form.type === 'api'"
          label="API 定义"
          prop="apiIndex"
        >
          <el-select
            v-model="form.apiIndex"
            placeholder="选择 API 定义"
            :loading="apiDefsLoading"
            :disabled="!form.datasourceId || !apiDefs.length"
          >
            <el-option
              v-for="(item, index) in apiDefs"
              :key="index"
              :label="apiDefLabel(item, index)"
              :value="index"
            />
          </el-select>
          <div
            v-if="apiDefsError"
            class="form-help form-help--error"
          >
            <span>{{ apiDefsError }}</span>
            <el-button
              link
              type="primary"
              @click="loadApiDefinitions"
            >
              重试
            </el-button>
          </div>
          <div
            v-else-if="apiDefsLoading"
            class="form-help"
          >
            正在读取 API 定义…
          </div>
          <div
            v-else-if="!form.datasourceId"
            class="form-help"
          >
            请先选择 API 类型的数据源。
          </div>
          <div
            v-else-if="!apiDefs.length"
            class="form-help form-help--error"
          >
            该数据源未配置 apiDefinitions，请先在数据源中补充 API 定义后再创建 API 数据集。
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="closeDialog">
            取消
          </el-button>
          <el-button
            type="primary"
            :loading="submitting"
            :disabled="submitting"
            @click="submitForm"
          >
            确定
          </el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog
      v-model="groupDialogVisible"
      :title="groupEditingId ? '重命名分组' : '新增分组'"
      width="min(460px, 92vw)"
      :close-on-click-modal="false"
      @closed="resetGroupForm"
    >
      <el-form
        ref="groupFormRef"
        :model="groupForm"
        :rules="groupRules"
        label-position="top"
        @submit.prevent
      >
        <el-form-item
          label="分组名称"
          prop="name"
        >
          <el-input
            v-model="groupForm.name"
            maxlength="100"
            show-word-limit
            placeholder="请输入分组名称"
            @keyup.enter="submitGroup"
          />
        </el-form-item>
        <el-form-item
          v-if="!groupEditingId"
          label="父分组"
        >
          <el-select
            v-model="groupForm.pid"
            placeholder="根分组"
          >
            <el-option
              label="根分组（顶级）"
              value="0"
            />
            <el-option
              v-for="item in groupParentOptions"
              :key="item.id"
              :label="item.label"
              :value="item.id"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="groupDialogVisible = false">
            取消
          </el-button>
          <el-button
            type="primary"
            :loading="groupSubmitting"
            :disabled="groupSubmitting"
            @click="submitGroup"
          >
            确定
          </el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, EditPen, Plus } from '@element-plus/icons-vue'
import { EmptyState, FilterBar, formatDateTime, formatNumber, useTablePage } from '@web/shared/src'
import {
  batchEditDatasetFields,
  copyDatasetField,
  createDataset,
  createDatasetGroup,
  deleteDataset,
  deleteDatasetField,
  deleteDatasetGroup,
  exportDatasetPreview,
  getDatasetFields,
  getDatasetGroupTree,
  getDatasetPage,
  getDatasourceBase,
  getDatasourcePage,
  getDatasourceTables,
  getDatasetRefs,
  previewDataset,
  syncDatasetToDoris,
  updateDataset,
  updateDatasetGroup
} from '../api/warehouse'

const TYPE_LABELS = { db: '数据库表', sql: '自定义 SQL', api: 'API 数据' }
const deTypeOptions = [
  { value: 0, label: '文本' },
  { value: 1, label: '时间' },
  { value: 2, label: '整数' },
  { value: 3, label: '浮点' }
]

function parseJson(raw) {
  if (!raw) return {}
  if (typeof raw === 'object') return raw
  try {
    const parsed = JSON.parse(raw)
    return parsed && typeof parsed === 'object' ? parsed : {}
  } catch {
    /* 非法 JSON 按空配置处理，由页面给出显式提示 */
    return {}
  }
}

function normalizeType(value) {
  const key = String(value || '').toLowerCase()
  return TYPE_LABELS[key] ? key : 'db'
}

function typeLabel(row) {
  const key = String(row?.type || '').toLowerCase()
  return TYPE_LABELS[key] || (row?.type || '-')
}

function dorisSynced(row) {
  return Number(row?.dorisSync) === 1
}

function extFieldLabel(value) {
  const type = Number(value || 0)
  if (type === 1) return '计算'
  if (type === 2) return '引用'
  return '物理'
}

function extFieldTagType(value) {
  const type = Number(value || 0)
  if (type === 1) return 'warning'
  if (type === 2) return 'info'
  return ''
}

function isPublished(value) {
  return Number(value) === 1
}

/* ── 分组树 ─────────────────────────────────────────────── */
const groupTree = ref([])
const groupLoading = ref(false)
const groupError = ref(false)
let groupSeq = 0

function flattenGroups(nodes, depth = 1, out = []) {
  for (const node of nodes || []) {
    if (!node) continue
    out.push({
      id: String(node.id),
      name: node.name || '未命名分组',
      pid: String(node.pid ?? '0'),
      depth
    })
    flattenGroups(node.children, depth + 1, out)
  }
  return out
}

const flatGroups = computed(() => flattenGroups(groupTree.value))

function groupIndent(node) {
  return String(Math.max(0, (node.depth || 1) - 1) * 14) + 'px'
}

function groupNameById(id) {
  if (id === null || id === undefined || id === '') return '-'
  const target = flatGroups.value.find((item) => item.id === String(id))
  return target ? target.name : '-'
}

async function loadGroupTree() {
  const seq = ++groupSeq
  groupLoading.value = true
  groupError.value = false
  try {
    const res = await getDatasetGroupTree()
    if (seq !== groupSeq) return
    const data = res?.data ?? res
    groupTree.value = Array.isArray(data) ? data : []
    if (query.groupId && !flatGroups.value.some((item) => item.id === String(query.groupId))) {
      query.groupId = ''
      load(true)
    }
  } catch {
    if (seq !== groupSeq) return
    groupError.value = true
  } finally {
    if (seq === groupSeq) groupLoading.value = false
  }
}

function selectGroup(id) {
  query.groupId = id ? String(id) : ''
  load(true)
}

/* ── 列表 ───────────────────────────────────────────────── */
const loadError = ref(false)

function buildListParams(params) {
  const payload = { pageNum: params.pageNum, pageSize: params.pageSize }
  if (params.groupId) payload.groupId = params.groupId
  const keyword = String(params.keyword || '').trim()
  if (keyword) payload.keyword = keyword
  return payload
}

async function loader(params) {
  try {
    const res = await getDatasetPage(buildListParams(params))
    loadError.value = false
    const data = res?.data ?? res
    const records = Array.isArray(data) ? data : data?.records ?? []
    const totalCount = Array.isArray(data) ? data.length : Number(data?.total ?? records.length)
    return { data: { records, total: totalCount } }
  } catch {
    loadError.value = true
    return { data: { records: [], total: 0 } }
  }
}

const { loading, list, total, query, load, reset } = useTablePage(loader, { keyword: '', groupId: '' })

function handleSearch() {
  load(true)
}

function handleReset() {
  reset()
}

function handlePageChange() {
  load()
}

function handleSizeChange() {
  load(true)
}

/* ── 数据源与类型选项 ───────────────────────────────────── */
const datasourceOptions = ref([])
const datasourceLoading = ref(false)
const datasourceError = ref(false)
const currentDatasourceName = ref('')
let datasourceSeq = 0

async function loadDatasourceOptions() {
  if (datasourceLoading.value) return
  const seq = ++datasourceSeq
  datasourceLoading.value = true
  datasourceError.value = false
  try {
    const res = await getDatasourcePage({ pageNum: 1, pageSize: 200 })
    if (seq !== datasourceSeq) return
    const data = res?.data ?? res
    const records = Array.isArray(data) ? data : data?.records ?? []
    datasourceOptions.value = records
      .map((item) => ({
        id: String(item?.id ?? ''),
        name: item?.name || '未命名数据源',
        type: String(item?.type || '').toLowerCase()
      }))
      .filter((item) => item.id && item.id !== 'undefined')
  } catch {
    if (seq === datasourceSeq) datasourceError.value = true
  } finally {
    if (seq === datasourceSeq) datasourceLoading.value = false
  }
}

const datasourceSelectOptions = computed(() => {
  const wantApi = form.type === 'api'
  const options = datasourceOptions.value.filter((item) => (wantApi ? item.type === 'api' : item.type !== 'api'))
  if (form.datasourceId && !options.some((item) => item.id === String(form.datasourceId))) {
    options.push({
      id: String(form.datasourceId),
      name: currentDatasourceName.value || ('数据源 ' + form.datasourceId),
      type: ''
    })
  }
  return options
})

const datasourceEmptyText = computed(() => (form.type === 'api'
  ? '暂无 API 类型数据源，请先在数据源页新建 API 数据源。'
  : '暂无可用数据源，请先在数据源页新建数据源。'))

/* ── 新建 / 编辑数据集 ──────────────────────────────────── */
const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref(null)
const editingId = ref('')
const snapshot = ref('')

function defaultForm() {
  return {
    name: '',
    groupId: '',
    datasourceId: '',
    type: 'db',
    tableName: '',
    sqlText: '',
    apiIndex: null
  }
}

const form = reactive(defaultForm())

function startsWithSelect(sql) {
  const text = String(sql || '')
    .replace(/^\s*(--[^\n]*\n|\/\*[\s\S]*?\*\/\s*)*/, '')
    .trim()
  return /^(select|with)\b/i.test(text)
}

function validateTableName(rule, value, callback) {
  if (form.type !== 'db') {
    callback()
    return
  }
  if (!form.datasourceId) {
    callback(new Error('请先选择数据源'))
    return
  }
  if (!String(value || '').trim()) {
    callback(new Error('请选择源表'))
    return
  }
  callback()
}

function validateSqlText(rule, value, callback) {
  if (form.type !== 'sql') {
    callback()
    return
  }
  const sql = String(value || '').trim()
  if (!sql) {
    callback(new Error('请输入查询 SQL'))
    return
  }
  if (!startsWithSelect(sql)) {
    callback(new Error('仅支持 SELECT 查询'))
    return
  }
  callback()
}

function validateApiIndex(rule, value, callback) {
  if (form.type !== 'api') {
    callback()
    return
  }
  if (!form.datasourceId) {
    callback(new Error('请先选择数据源'))
    return
  }
  if (apiDefsLoading.value) {
    callback(new Error('API 定义加载中，请稍候'))
    return
  }
  if (!apiDefs.value.length) {
    callback(new Error('该数据源未配置 apiDefinitions，无法提交'))
    return
  }
  if (value === null || value === undefined || value === '') {
    callback(new Error('请选择 API 定义'))
    return
  }
  const index = Number(value)
  if (!Number.isInteger(index) || index < 0 || index >= apiDefs.value.length) {
    callback(new Error('API 定义索引无效，请重新选择'))
    return
  }
  callback()
}

const rules = {
  name: [{ required: true, message: '请输入数据集名称', trigger: 'blur' }],
  groupId: [{ required: true, message: '请选择所属分组', trigger: 'change' }],
  datasourceId: [{ required: true, message: '请选择数据源', trigger: 'change' }],
  type: [{ required: true, message: '请选择数据集类型', trigger: 'change' }],
  tableName: [{ validator: validateTableName, trigger: 'change' }],
  sqlText: [{ validator: validateSqlText, trigger: 'blur' }],
  apiIndex: [{ validator: validateApiIndex, trigger: 'change' }]
}

const datasetGroupOptions = computed(() => {
  const options = flatGroups.value.map((node) => ({
    id: node.id,
    label: '　'.repeat(Math.max(0, node.depth - 1)) + node.name
  }))
  if (form.groupId && !options.some((item) => item.id === String(form.groupId))) {
    options.unshift({ id: String(form.groupId), label: '分组 ' + form.groupId + '（当前配置，分组树中未找到）' })
  }
  return options
})

/* 源表 */
const tableOptions = ref([])
const tableLoading = ref(false)
const tableError = ref(false)
let tableSeq = 0

async function loadTables() {
  if (form.type !== 'db' || !form.datasourceId) {
    tableOptions.value = []
    tableLoading.value = false
    return
  }
  const datasourceId = String(form.datasourceId)
  const seq = ++tableSeq
  tableLoading.value = true
  tableError.value = false
  try {
    const res = await getDatasourceTables(datasourceId)
    if (seq !== tableSeq || datasourceId !== String(form.datasourceId)) return
    const data = res?.data ?? res
    const rows = Array.isArray(data) ? data : []
    const options = rows
      .map((item) => {
        const name = typeof item === 'string' ? item : item?.name
        if (!name) return null
        const comment = typeof item === 'string' ? '' : item?.comment || ''
        return { name: String(name), label: comment ? String(name) + '（' + comment + '）' : String(name) }
      })
      .filter(Boolean)
    if (form.tableName && !options.some((item) => item.name === form.tableName)) {
      options.push({ name: form.tableName, label: form.tableName + '（当前配置，源表中未找到）' })
    }
    tableOptions.value = options
  } catch {
    if (seq === tableSeq) tableError.value = true
  } finally {
    if (seq === tableSeq) tableLoading.value = false
  }
}

/* API 定义 */
const apiDefs = ref([])
const apiDefsLoading = ref(false)
const apiDefsError = ref('')
let apiDefsSeq = 0

async function loadApiDefinitions() {
  apiDefs.value = []
  apiDefsError.value = ''
  if (form.type !== 'api' || !form.datasourceId) {
    apiDefsLoading.value = false
    return
  }
  const datasourceId = String(form.datasourceId)
  const seq = ++apiDefsSeq
  apiDefsLoading.value = true
  try {
    const res = await getDatasourceBase(datasourceId)
    if (seq !== apiDefsSeq || datasourceId !== String(form.datasourceId)) return
    const data = res?.data ?? res
    const config = parseJson(data?.configuration)
    const defs = Array.isArray(config.apiDefinitions) ? config.apiDefinitions : []
    apiDefs.value = defs.filter((item) => item && typeof item === 'object')
    if (form.apiIndex !== null && form.apiIndex !== '' && Number(form.apiIndex) >= apiDefs.value.length) {
      form.apiIndex = null
      snapshot.value = JSON.stringify(form)
      formRef.value?.clearValidate('apiIndex')
    }
  } catch {
    if (seq === apiDefsSeq) apiDefsError.value = 'API 定义加载失败'
  } finally {
    if (seq === apiDefsSeq) apiDefsLoading.value = false
  }
}

function apiDefLabel(item, index) {
  const parts = [item?.name || ('接口 ' + (index + 1))]
  if (item?.method) parts.push(String(item.method))
  if (item?.url) parts.push(String(item.url))
  return (index + 1) + '. ' + parts.join(' · ')
}

function loadTypeOptions() {
  if (form.type === 'db') {
    loadTables()
    return
  }
  if (form.type === 'api') {
    loadApiDefinitions()
    return
  }
  tableOptions.value = []
  apiDefs.value = []
}

function handleDatasourceChange(id) {
  const target = datasourceOptions.value.find((item) => item.id === String(id))
  currentDatasourceName.value = target?.name || ''
  form.tableName = ''
  form.apiIndex = null
  tableOptions.value = []
  tableError.value = false
  apiDefs.value = []
  apiDefsError.value = ''
  loadTypeOptions()
  nextTick(() => formRef.value?.clearValidate(['tableName', 'apiIndex']))
}

function handleTypeChange() {
  const wantApi = form.type === 'api'
  const target = datasourceOptions.value.find((item) => item.id === String(form.datasourceId || ''))
  if (form.datasourceId && target && (wantApi ? target.type !== 'api' : target.type === 'api')) {
    form.datasourceId = ''
    currentDatasourceName.value = ''
    form.tableName = ''
    form.apiIndex = null
  }
  tableOptions.value = []
  tableError.value = false
  apiDefs.value = []
  apiDefsError.value = ''
  loadTypeOptions()
  nextTick(() => formRef.value?.clearValidate(['tableName', 'sqlText', 'apiIndex']))
}

function isDirty() {
  return JSON.stringify(form) !== snapshot.value
}

function confirmDiscard() {
  return ElMessageBox.confirm('表单存在未保存修改，关闭后本次输入将丢失。', '放弃修改？', {
    type: 'warning',
    confirmButtonText: '放弃修改',
    cancelButtonText: '继续编辑'
  })
}

function handleBeforeClose(done) {
  if (submitting.value) return
  if (!isDirty()) {
    done()
    return
  }
  confirmDiscard().then(() => done()).catch(() => {})
}

async function closeDialog() {
  if (submitting.value) return
  if (isDirty()) {
    try {
      await confirmDiscard()
    } catch {
      return
    }
  }
  dialogVisible.value = false
}

function resetDependentState() {
  currentDatasourceName.value = ''
  tableOptions.value = []
  tableError.value = false
  apiDefs.value = []
  apiDefsError.value = ''
  tableSeq += 1
  apiDefsSeq += 1
}

function handleDialogClosed() {
  editingId.value = ''
  Object.assign(form, defaultForm())
  snapshot.value = ''
  resetDependentState()
  formRef.value?.clearValidate()
}

function openCreate() {
  editingId.value = ''
  Object.assign(form, defaultForm())
  form.groupId = query.groupId ? String(query.groupId) : ''
  resetDependentState()
  snapshot.value = JSON.stringify(form)
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
  if (!datasourceOptions.value.length && !datasourceError.value) loadDatasourceOptions()
}

async function openEdit(row) {
  editingId.value = row.id
  const info = parseJson(row.info)
  Object.assign(form, defaultForm(), {
    name: row.name ?? '',
    groupId: row.groupId !== null && row.groupId !== undefined ? String(row.groupId) : '',
    datasourceId: row.datasourceId !== null && row.datasourceId !== undefined ? String(row.datasourceId) : '',
    type: normalizeType(row.type),
    tableName: info.table !== null && info.table !== undefined ? String(info.table) : '',
    sqlText: info.sql !== null && info.sql !== undefined ? String(info.sql) : '',
    apiIndex: info.apiDefinitionIndex === null || info.apiDefinitionIndex === undefined
      ? null
      : Number(info.apiDefinitionIndex)
  })
  currentDatasourceName.value = row.datasourceName || ''
  tableOptions.value = []
  tableError.value = false
  apiDefs.value = []
  apiDefsError.value = ''
  snapshot.value = JSON.stringify(form)
  dialogVisible.value = true
  await nextTick()
  formRef.value?.clearValidate()
  if (!datasourceOptions.value.length) await loadDatasourceOptions()
  await loadTypeOptions()
}

function buildInfo() {
  if (form.type === 'db') return { table: form.tableName }
  if (form.type === 'sql') return { sql: form.sqlText.trim() }
  return { apiDefinitionIndex: Number(form.apiIndex) }
}

async function submitForm() {
  if (submitting.value) return
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  submitting.value = true
  try {
    const payload = {
      name: form.name.trim(),
      groupId: form.groupId,
      datasourceId: form.datasourceId,
      type: form.type,
      info: JSON.stringify(buildInfo())
    }
    const res = editingId.value
      ? await updateDataset(editingId.value, payload)
      : await createDataset(payload)
    snapshot.value = JSON.stringify(form)
    dialogVisible.value = false
    ElMessage.success(res?.message || (editingId.value ? '数据集已更新' : '数据集已创建'))
    await Promise.all([load(), loadGroupTree()])
  } catch {
    /* 请求层已提示，保留弹窗内容供修改后重试 */
  } finally {
    submitting.value = false
  }
}

/* ── 删除与 Doris 同步 ──────────────────────────────────── */
const deletingId = ref('')
const syncingId = ref('')

async function handleDelete(row) {
  if (deletingId.value) return
  try {
    await ElMessageBox.confirm(
      '删除后「' + (row.name || '该数据集') + '」的字段与配置将一并移除，且不可恢复；若已被驾驶舱或开放接口引用，后端会阻止删除。',
      '删除数据集？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  deletingId.value = row.id
  try {
    const res = await deleteDataset(row.id)
    ElMessage.success(res?.message || '数据集已删除')
    await Promise.all([load(), loadGroupTree()])
  } catch {
    /* 请求层已提示 */
  } finally {
    deletingId.value = ''
  }
}

async function handleSyncDoris(row) {
  if (syncingId.value) return
  try {
    await ElMessageBox.confirm(
      '将按「' + (row.name || '该数据集') + '」的字段结构在 Doris 中创建表，可能覆盖同名表结构，是否继续？',
      '同步到 Doris？',
      { type: 'warning', confirmButtonText: '同步', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  syncingId.value = row.id
  try {
    const res = await syncDatasetToDoris(row.id)
    ElMessage.success(res?.message || '已同步到 Doris')
    await Promise.all([load(), loadGroupTree()])
  } catch {
    /* 请求层已提示 */
  } finally {
    syncingId.value = ''
  }
}

/* ── 预览与导出 ─────────────────────────────────────────── */
const previewVisible = ref(false)
const previewLoading = ref(false)
const previewError = ref(false)
const previewRow = ref(null)
const previewColumns = ref([])
const previewRows = ref([])
const previewTotal = ref(0)
const exporting = ref(false)
const previewQuery = reactive({ pageNum: 1, pageSize: 20 })
let previewSeq = 0

const previewTitle = computed(() => '数据集预览 · ' + (previewRow.value?.name || ''))
const previewGroupName = computed(() => groupNameById(previewRow.value?.groupId))
const previewConfigText = computed(() => {
  const row = previewRow.value
  if (!row) return '-'
  const info = parseJson(row.info)
  if (row.type === 'db') return '源表：' + (info.table || '-')
  if (row.type === 'api') return 'API 定义索引：' + (info.apiDefinitionIndex ?? '-')
  return info.sql || '-'
})

function normalizeColumns(data, rows) {
  const fieldList = Array.isArray(data?.fields) ? data.fields : []
  const fieldLabels = new Map()
  for (const field of fieldList) {
    if (!field) continue
    const name = field.name ?? field.fieldName ?? field.key
    if (!name) continue
    fieldLabels.set(String(name), String(field.comment || field.displayName || field.label || name))
  }
  const columnList = Array.isArray(data?.columns) ? data.columns : []
  if (columnList.length) {
    const columns = columnList
      .map((item) => {
        if (typeof item === 'string') {
          return { key: item, label: fieldLabels.get(item) || item }
        }
        const key = item?.name ?? item?.field ?? item?.column ?? item?.key
        if (!key) return null
        return {
          key: String(key),
          label: String(item?.label || item?.comment || fieldLabels.get(String(key)) || key)
        }
      })
      .filter(Boolean)
    if (columns.length) return columns
  }
  if (fieldList.length) {
    return fieldList
      .map((field) => {
        const key = field?.name ?? field?.fieldName
        if (!key) return null
        return { key: String(key), label: fieldLabels.get(String(key)) || String(key) }
      })
      .filter(Boolean)
  }
  const first = rows[0]
  if (first && typeof first === 'object') {
    return Object.keys(first).map((key) => ({ key, label: key }))
  }
  return []
}

function openPreview(row) {
  previewSeq += 1
  previewRow.value = { ...row }
  previewRows.value = []
  previewColumns.value = []
  previewTotal.value = 0
  previewError.value = false
  previewQuery.pageNum = 1
  previewVisible.value = true
  loadPreview()
}

async function loadPreview() {
  const row = previewRow.value
  if (!row) return
  const seq = ++previewSeq
  previewLoading.value = true
  previewError.value = false
  try {
    const res = await previewDataset({
      tableId: row.id,
      datasourceId: row.datasourceId,
      type: row.type,
      info: row.info,
      pageNum: previewQuery.pageNum,
      pageSize: previewQuery.pageSize
    })
    if (seq !== previewSeq) return
    const data = res?.data ?? res ?? {}
    const rows = Array.isArray(data.rows) ? data.rows : Array.isArray(data.data) ? data.data : []
    previewColumns.value = normalizeColumns(data, rows)
    previewRows.value = rows
    previewTotal.value = Number(data.total ?? rows.length) || 0
  } catch {
    if (seq !== previewSeq) return
    previewRows.value = []
    previewColumns.value = []
    previewTotal.value = 0
    previewError.value = true
  } finally {
    if (seq === previewSeq) previewLoading.value = false
  }
}

function handlePreviewPageChange() {
  loadPreview()
}

function handlePreviewSizeChange() {
  previewQuery.pageNum = 1
  loadPreview()
}

function exportFileName() {
  const base = String(previewRow.value?.name || 'dataset').replace(/[\\/:*?"<>|]/g, '_')
  const now = new Date()
  const pad = (value) => String(value).padStart(2, '0')
  const stamp = String(now.getFullYear()) + pad(now.getMonth() + 1) + pad(now.getDate())
    + pad(now.getHours()) + pad(now.getMinutes()) + pad(now.getSeconds())
  return base + '-' + stamp + '.xlsx'
}

async function handleExport() {
  const row = previewRow.value
  if (!row || exporting.value) return
  exporting.value = true
  try {
    const res = await exportDatasetPreview({
      tableId: row.id,
      datasourceId: row.datasourceId,
      type: row.type,
      info: row.info
    })
    if (!(res instanceof Blob)) {
      ElMessage.warning('导出接口未返回文件流，请稍后重试')
      return
    }
    if (res.type && res.type.indexOf('application/json') >= 0) {
      const text = await res.text()
      let message = '导出失败，请稍后重试'
      try {
        const parsed = JSON.parse(text)
        message = parsed?.message || message
      } catch {
        /* 非 JSON 错误体保留默认提示 */
      }
      ElMessage.error(message)
      return
    }
    const url = URL.createObjectURL(res)
    const link = document.createElement('a')
    link.href = url
    link.download = exportFileName()
    document.body.appendChild(link)
    link.click()
    link.remove()
    URL.revokeObjectURL(url)
    ElMessage.success('导出已开始')
  } catch {
    /* 请求层已提示 */
  } finally {
    exporting.value = false
  }
}

function resetPreview() {
  previewSeq += 1
  previewRow.value = null
  previewColumns.value = []
  previewRows.value = []
  previewTotal.value = 0
  previewError.value = false
  previewLoading.value = false
  exporting.value = false
  previewQuery.pageNum = 1
}

/* ── 字段管理 ───────────────────────────────────────────── */
const fieldVisible = ref(false)
const fieldLoading = ref(false)
const fieldError = ref(false)
const fieldSaving = ref(false)
const fieldRow = ref(null)
const fields = ref([])
const fieldSnapshot = ref('')
const copyingFieldId = ref('')
const deletingFieldId = ref('')
let fieldSeq = 0

const fieldTitle = computed(() => '字段管理 · ' + (fieldRow.value?.name || ''))

function normalizeField(field) {
  const groupType = String(field?.groupType ?? '').toLowerCase()
  return {
    id: String(field?.id ?? ''),
    originName: field?.originName ?? '',
    name: field?.name ?? field?.originName ?? '',
    groupType: groupType === 'metric' || groupType === 'q' ? 'q' : 'd',
    deType: field?.deType === null || field?.deType === undefined ? null : Number(field.deType),
    checked: Number(field?.checked ?? 1) === 0 ? 0 : 1,
    fieldLength: field?.fieldLength === null || field?.fieldLength === undefined || field?.fieldLength === ''
      ? null
      : Number(field.fieldLength),
    isPrimary: Number(field?.isPrimary ?? 0) === 1 ? 1 : 0,
    extField: Number(field?.extField ?? 0)
  }
}

function serializeFields() {
  return JSON.stringify(fields.value.map((item) => ({
    id: item.id,
    name: item.name,
    groupType: item.groupType,
    deType: item.deType,
    checked: item.checked,
    fieldLength: item.fieldLength,
    isPrimary: item.isPrimary
  })))
}

function isFieldDirty() {
  return serializeFields() !== fieldSnapshot.value
}

async function loadFields() {
  const row = fieldRow.value
  if (!row) return
  const seq = ++fieldSeq
  fieldLoading.value = true
  fieldError.value = false
  try {
    const res = await getDatasetFields(row.id)
    if (seq !== fieldSeq) return
    const data = res?.data ?? res
    const rows = Array.isArray(data) ? data : []
    fields.value = rows.map(normalizeField)
    fieldSnapshot.value = serializeFields()
  } catch {
    if (seq !== fieldSeq) return
    fieldError.value = true
  } finally {
    if (seq === fieldSeq) fieldLoading.value = false
  }
}

function openFields(row) {
  fieldSeq += 1
  fieldRow.value = { ...row }
  fields.value = []
  fieldSnapshot.value = ''
  fieldError.value = false
  fieldVisible.value = true
  loadFields()
}

async function saveFields() {
  if (fieldSaving.value || fieldLoading.value || fieldError.value) return
  const invalid = fields.value.find((item) => !String(item.name || '').trim())
  if (invalid) {
    ElMessage.warning('字段「' + (invalid.originName || invalid.id) + '」的显示名称不能为空')
    return
  }
  fieldSaving.value = true
  try {
    const res = await batchEditDatasetFields({
      fields: fields.value.map((item) => ({
        id: item.id,
        name: String(item.name).trim(),
        groupType: item.groupType,
        deType: item.deType,
        checked: item.checked,
        fieldLength: item.fieldLength,
        isPrimary: item.isPrimary
      }))
    })
    fields.value.forEach((item) => {
      item.name = String(item.name).trim()
    })
    fieldSnapshot.value = serializeFields()
    ElMessage.success(res?.message || '字段已保存')
  } catch {
    /* 请求层已提示，保留编辑内容 */
  } finally {
    fieldSaving.value = false
  }
}

function ensureFieldEditsDiscardable(action) {
  if (!isFieldDirty()) return Promise.resolve(true)
  return ElMessageBox.confirm(
    '字段列表存在未保存的修改，' + action + '后将重新加载并丢失这些修改。',
    '继续操作？',
    { type: 'warning', confirmButtonText: '继续', cancelButtonText: '取消' }
  ).then(() => true).catch(() => false)
}

async function handleCopyField(field) {
  if (copyingFieldId.value || deletingFieldId.value) return
  const confirmed = await ensureFieldEditsDiscardable('复制字段')
  if (!confirmed) return
  copyingFieldId.value = field.id
  try {
    const res = await copyDatasetField(fieldRow.value.id, field.id)
    ElMessage.success(res?.message || '字段已复制')
    await loadFields()
  } catch {
    /* 请求层已提示 */
  } finally {
    copyingFieldId.value = ''
  }
}

async function handleDeleteField(field) {
  if (copyingFieldId.value || deletingFieldId.value) return
  const dirtyTip = isFieldDirty() ? '当前未保存的字段修改也会丢失。' : ''
  try {
    await ElMessageBox.confirm(
      '删除字段「' + (field.name || field.originName || field.id) + '」后不可恢复。' + dirtyTip,
      '删除字段？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  deletingFieldId.value = field.id
  try {
    const res = await deleteDatasetField(field.id)
    ElMessage.success(res?.message || '字段已删除')
    await loadFields()
  } catch {
    /* 请求层已提示 */
  } finally {
    deletingFieldId.value = ''
  }
}

function handleFieldBeforeClose(done) {
  if (fieldSaving.value) return
  ensureFieldEditsDiscardable('关闭').then((confirmed) => {
    if (confirmed) done()
  })
}

async function closeFieldDrawer() {
  if (fieldSaving.value) return
  const confirmed = await ensureFieldEditsDiscardable('关闭')
  if (confirmed) fieldVisible.value = false
}

function resetFields() {
  fieldSeq += 1
  fieldRow.value = null
  fields.value = []
  fieldSnapshot.value = ''
  fieldError.value = false
  fieldLoading.value = false
  fieldSaving.value = false
  copyingFieldId.value = ''
  deletingFieldId.value = ''
}

/* ── 引用关系 ───────────────────────────────────────────── */
const refsVisible = ref(false)
const refsLoading = ref(false)
const refsError = ref(false)
const refsRow = ref(null)
const refsData = ref({ panels: [], publishedApi: null })
let refsSeq = 0

const refPanels = computed(() => (Array.isArray(refsData.value?.panels) ? refsData.value.panels : []))
const refsPublishedApi = computed(() => refsData.value?.publishedApi || null)
const refsEmpty = computed(() => !refPanels.value.length && !refsPublishedApi.value)

async function loadRefs() {
  const row = refsRow.value
  if (!row) return
  const seq = ++refsSeq
  refsLoading.value = true
  refsError.value = false
  try {
    const res = await getDatasetRefs(row.id)
    if (seq !== refsSeq) return
    const data = res?.data ?? res ?? {}
    refsData.value = {
      panels: Array.isArray(data.panels) ? data.panels : [],
      publishedApi: data.publishedApi || null
    }
  } catch {
    if (seq === refsSeq) refsError.value = true
  } finally {
    if (seq === refsSeq) refsLoading.value = false
  }
}

function openRefs(row) {
  refsSeq += 1
  refsRow.value = { ...row }
  refsData.value = { panels: [], publishedApi: null }
  refsError.value = false
  refsVisible.value = true
  loadRefs()
}

function resetRefs() {
  refsSeq += 1
  refsRow.value = null
  refsData.value = { panels: [], publishedApi: null }
  refsError.value = false
  refsLoading.value = false
}

/* ── 分组新增 / 重命名 / 删除 ───────────────────────────── */
const groupDialogVisible = ref(false)
const groupSubmitting = ref(false)
const groupDeletingId = ref('')
const groupFormRef = ref(null)
const groupEditingId = ref('')
const groupForm = reactive({ name: '', pid: '0' })

const groupRules = {
  name: [{ required: true, message: '请输入分组名称', trigger: 'blur' }]
}

const groupParentOptions = computed(() => flatGroups.value.map((node) => ({
  id: node.id,
  label: '　'.repeat(Math.max(0, node.depth - 1)) + node.name
})))

function openCreateGroup(parent) {
  groupEditingId.value = ''
  groupForm.name = ''
  groupForm.pid = parent?.id ? String(parent.id) : (query.groupId ? String(query.groupId) : '0')
  groupDialogVisible.value = true
  nextTick(() => groupFormRef.value?.clearValidate())
}

function openRenameGroup(node) {
  groupEditingId.value = node.id
  groupForm.name = node.name
  groupForm.pid = node.pid
  groupDialogVisible.value = true
  nextTick(() => groupFormRef.value?.clearValidate())
}

function resetGroupForm() {
  groupEditingId.value = ''
  groupForm.name = ''
  groupForm.pid = '0'
  groupFormRef.value?.clearValidate()
}

async function submitGroup() {
  if (groupSubmitting.value) return
  try {
    await groupFormRef.value?.validate()
  } catch {
    return
  }
  groupSubmitting.value = true
  try {
    const name = groupForm.name.trim()
    const res = groupEditingId.value
      ? await updateDatasetGroup(groupEditingId.value, { name })
      : await createDatasetGroup({ name, pid: groupForm.pid || '0' })
    ElMessage.success(res?.message || (groupEditingId.value ? '分组已重命名' : '分组已创建'))
    groupDialogVisible.value = false
    await loadGroupTree()
  } catch {
    /* 请求层已提示，保留输入 */
  } finally {
    groupSubmitting.value = false
  }
}

async function handleDeleteGroup(node) {
  if (groupDeletingId.value) return
  try {
    await ElMessageBox.confirm(
      '删除分组「' + node.name + '」前请确认其下没有子分组或数据集；删除后不可恢复。',
      '删除分组？',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  groupDeletingId.value = node.id
  try {
    const res = await deleteDatasetGroup(node.id)
    ElMessage.success(res?.message || '分组已删除')
    if (query.groupId === node.id) query.groupId = ''
    await loadGroupTree()
    await load(true)
  } catch {
    /* 请求层已提示（含存在子分组/数据集），保留树不变 */
  } finally {
    groupDeletingId.value = ''
  }
}

onMounted(() => {
  loadDatasourceOptions()
  loadGroupTree()
})
</script>

<style scoped>
/* Figma 64:2：卡片圆角 12；筛选卡边框 #cbd5e1、高 66（ADV-110 自校） */
.panel-card {
  border-radius: 12px;
}

.dw-page :deep(.filter-bar) {
  min-height: 66px;
  border-color: var(--border-strong);
  border-radius: 12px;
}

.dataset-layout {
  flex-direction: row;
  align-items: stretch;
  gap: 16px;
}

.dataset-panel {
  display: flex;
  flex-direction: column;
  width: 240px;
  flex: none;
  overflow: hidden;
}

.dataset-panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 16px 8px;
}

.dataset-panel__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--ink-900);
}

.dataset-panel__body {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 4px 8px 16px;
  overflow-y: auto;
}

.group-row {
  display: flex;
  align-items: center;
  gap: 2px;
  border-radius: var(--radius-md);
}

.group-row:hover,
.group-row:focus-within {
  background: var(--surface-sunken);
}

.group-item {
  width: 100%;
  padding: 8px 10px;
  border: none;
  border-radius: var(--radius-md);
  background: transparent;
  color: var(--ink-700);
  font-size: 13px;
  font-family: inherit;
  text-align: left;
  cursor: pointer;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.group-row .group-item {
  flex: 1;
  width: auto;
  min-width: 0;
}

.group-item:hover {
  background: var(--surface-sunken);
  color: var(--ink-900);
}

.group-item.is-active {
  background: var(--brand-50);
  color: var(--brand-600);
  font-weight: 600;
}

.group-actions {
  display: flex;
  align-items: center;
  gap: 0;
  padding-right: 4px;
  opacity: 0;
  transition: opacity 0.15s ease;
}

.group-row:hover .group-actions,
.group-row:focus-within .group-actions,
.group-row.is-active .group-actions {
  opacity: 1;
}

.group-actions :deep(.el-button) {
  height: 22px;
  padding: 0 2px;
  margin-left: 0;
}

.group-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.group-empty {
  padding: 8px 10px;
  font-size: 12px;
  color: var(--ink-400);
}

.group-error {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 8px 10px;
  font-size: 12px;
  color: var(--ink-400);
}

.dataset-main {
  display: flex;
  flex-direction: column;
  gap: 16px;
  flex: 1;
  min-width: 0;
}

.table-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 16px 0;
  flex-wrap: wrap;
}

.table-body {
  padding: 12px 16px 16px;
}

/* Figma 64:2 表头：40 高 / #f5f7fa / 12px Medium #1f2937；单元格 px8 */
.data-table :deep(th.el-table__cell) {
  font-weight: 500;
  color: #1f2937;
}

.data-table :deep(.el-table__cell .cell) {
  padding: 0 8px;
}

.data-table :deep(.el-tag) {
  height: 20px;
  padding: 0 7px;
  border: 1px solid var(--border-default);
  border-radius: 4px;
  font-size: 12px;
  font-weight: 400;
  line-height: 12px;
  background: var(--success-soft);
  color: var(--success-strong);
}

.data-table :deep(.el-tag.el-tag--warning) {
  background: #fffbeb;
  color: #b45309;
}

.data-table :deep(.el-tag.el-tag--info) {
  background: var(--surface-sunken);
  color: var(--ink-500);
}

.dw-page :deep(.el-pagination) {
  padding-top: 12px;
  min-height: 46px;
  align-items: center;
}

/* Figma 60:752「共 38 条」14px #475569 */
.dw-page :deep(.el-pagination__total) {
  color: #475569;
}

.dw-page :deep(.filter-bar__search),
.dw-page :deep(.filter-bar__reset) {
  min-width: 74px;
  height: 32px;
  padding: 0 15px;
  gap: 0;
}

.dw-page :deep(.filter-bar__search > span),
.dw-page :deep(.filter-bar__reset > span) {
  margin-left: 0;
}

.dw-page :deep(.filter-bar__search .el-icon + span),
.dw-page :deep(.filter-bar__reset .el-icon + span) {
  margin-left: 0;
}

/* el-icon :size="16" 为内联字号，Figma 60:175 图标为 14px，需内联级覆盖 */
.dw-page :deep(.filter-bar__search .el-icon),
.dw-page :deep(.filter-bar__reset .el-icon) {
  font-size: 14px !important;
}

.strong {
  font-weight: 600;
  color: var(--ink-900);
}

.cell-ellipsis {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}

.row-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-wrap: nowrap;
}

.row-actions :deep(.el-button + .el-button) {
  margin-left: 6px;
}

.skeleton-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 0;
}

.skeleton-row {
  height: 38px;
  border-radius: 8px;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.form-help {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
  width: 100%;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--ink-400);
}

.form-help--error {
  color: #b45309;
}

.preview {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.preview-meta {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 18px;
  padding: 14px 16px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-sunken);
}

.meta-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.meta-label {
  font-size: 12px;
  color: var(--ink-400);
}

.meta-value {
  font-size: 13px;
  color: var(--ink-700);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.preview-title {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--ink-700);
}

.preview-section__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}

.preview-section__head .preview-title {
  margin: 0;
}

.sql-block {
  margin: 0;
  padding: 16px;
  max-height: 260px;
  overflow: auto;
  border-radius: var(--radius-md);
  font-size: 12px;
  line-height: 1.7;
  color: #d7e3f4;
  background: linear-gradient(160deg, #0b1a2b, #102a45);
  border: 1px solid rgb(255 255 255 / 8%);
  white-space: pre-wrap;
  word-break: break-word;
}

.preview-table {
  width: 100%;
}

.field-drawer {
  min-height: 200px;
}

.field-table :deep(.el-input),
.field-table :deep(.el-select),
.field-table :deep(.el-input-number) {
  width: 100%;
}

.refs-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-height: 120px;
}

.refs-tip {
  margin: 0;
  padding: 10px 12px;
  border-radius: var(--radius-md);
  font-size: 13px;
  color: var(--ink-700);
  background: var(--surface-sunken);
}

.refs-section {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.refs-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin: 0;
  padding-left: 18px;
  font-size: 13px;
  color: var(--ink-700);
}

.refs-empty {
  margin: 0;
  font-size: 13px;
  color: var(--ink-400);
}

.refs-api {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  font-size: 13px;
}

.data-table :deep(.el-table__body tr) {
  animation: row-rise 0.38s cubic-bezier(0.22, 0.8, 0.3, 1) both;
}

@keyframes row-rise {
  from { opacity: 0; transform: translateY(6px); }
  to { opacity: 1; transform: translateY(0); }
}

:global(.dw-dataset-dialog) {
  max-height: 85vh;
}

:global(.dw-dataset-dialog .el-dialog__body) {
  max-height: calc(85vh - 152px);
  overflow-y: auto;
}

:global(.dw-dataset-dialog .el-dialog__footer) {
  border-top: 1px solid var(--border-default);
  padding: 14px 24px;
}

:global(.dw-dataset-dialog .el-select),
:global(.dw-dataset-dialog .el-radio-group) {
  width: 100%;
}

@media (width <= 1100px) {
  .dataset-layout {
    flex-direction: column;
  }

  .dataset-panel {
    width: 100%;
  }

  .dataset-panel__body {
    flex-direction: row;
    flex-wrap: wrap;
  }

  .group-item {
    width: auto;
  }

  .group-row {
    width: auto;
  }

  .group-actions {
    opacity: 1;
  }
}

@media (width <= 900px) {
  .table-body {
    padding: 12px 12px 16px;
  }

  .table-toolbar {
    padding: 16px 12px 0;
  }

  /* 窄屏：固定右列随表横向滚动，避免 sticky 覆盖首列 */
  .data-table :deep(.el-table-fixed-column--right) {
    /* Element Plus 用 position: sticky !important 实现固定列，需同等优先级覆盖 */
    position: static !important;
  }

  .preview-meta {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
