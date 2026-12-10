<template>
  <AiDesktopOnlyNotice
    v-if="isMobile"
    title="数据集建模建议在桌面端使用"
    description="数据集包含 SQL 建模、字段配置与多维关联，移动端暂不支持完整编辑，请在桌面端（≥768px）使用。"
  />
  <div v-else class="dataset-container tm-list">
    <!-- 左侧: 分组树 -->
    <div class="left-panel">
      <div class="panel-header">
        <span class="panel-title">数据集分组</span>
        <el-button
          link
          type="primary"
          @click="handleAddGroup"
          v-if="hasPermission('bi:dataset:add') || hasPermission('warehouse:dataset:group')"
        >
          <el-icon><Plus /></el-icon>
        </el-button>
      </div>
      <el-tree
        ref="treeRef"
        :data="groupTree"
        :props="{ label: 'name', children: 'children' }"
        node-key="id"
        highlight-current
        default-expand-all
        @node-click="handleGroupClick"
      >
        <template #default="{ data }">
          
          <div class="tree-node" :class="{ 'node-busy': deletingGroupId === data.id }">
            <span class="node-label">{{ data.name }}</span>
            <span
              class="node-actions"
              v-if="hasPermission('bi:dataset:edit') || hasPermission('warehouse:dataset:group')"
            >
              <el-icon class="action-icon" @click.stop="handleEditGroup(data)"><Edit /></el-icon>
              <el-icon v-if="deletingGroupId === data.id" class="action-icon is-loading"><Loading /></el-icon>
              <el-icon v-else class="action-icon danger" @click.stop="handleDeleteGroup(data)"><Delete /></el-icon>
            </span>
          </div>
        </template>
      </el-tree>
    </div>

    <!-- 右侧: 数据集列表 -->
    <div class="right-panel">
      <!-- 搜索栏 -->
      <el-card class="search-card tm-card" shadow="never">
        <el-form :model="searchForm" inline class="filter-bar filter-bar--form" @submit.prevent>
          <el-form-item label="关键词">
            <el-input
              v-model="searchForm.keyword"
              placeholder="搜索数据集名称"
              clearable
              style="width: 220px"
              @keyup.enter="handleSearch"
            />
          </el-form-item>
        </el-form>
      </el-card>

      <el-card class="table-card tm-card" shadow="never">
        <!-- 操作栏 -->
        <div class="action-bar">
          <el-button
            type="primary"
            @click="handleAddDataset"
            v-if="hasPermission('bi:dataset:add') || hasPermission('warehouse:dataset:manage')"
          >
            <el-icon><Plus /></el-icon>新建数据集
          </el-button>
        </div>

        <!-- 表格 -->
        <div v-if="loading" class="ai-topbar-progress" />
        <el-table :data="tableData" class="tm-table ai-table" :class="{ 'ai-table-refreshing': loading }">
          <template #empty><el-empty description="暂无数据集" :image-size="80" /></template>
          <el-table-column prop="name" label="名称" min-width="160" show-overflow-tooltip>
            <template #default="{ row }">
              <span
                class="dataset-name-text"
                role="button" tabindex="0"
                @click="handleShowDetail(row)"
                @keydown.enter="handleShowDetail(row)"
                >{{ row.name }}</span
              >
            </template>
          </el-table-column>
          <el-table-column prop="type" label="类型" width="100" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="typeTagMap[row.type]" style="margin-right: 4px">{{
                typeLabelMap[row.type]
              }}</el-tag>
              <el-tag v-if="isMaterialized(row)" size="small" type="primary" effect="plain">物化表</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="datasourceName" label="数据源" min-width="110" show-overflow-tooltip>
            <template #default="{ row }">
              {{ row.datasourceName || (row.type === 'excel' ? 'Excel 导入' : '—') }}
            </template>
          </el-table-column>
          <el-table-column prop="createBy" label="创建人" width="90" />
          <el-table-column
            prop="createTime"
            label="创建时间"
            width="165"
            show-overflow-tooltip
            :formatter="row => formatDateTime(row.createTime)"
          />
          
          <el-table-column label="操作" :width="actionColumnWidth" fixed="right" align="center" class-name="tm-op-cell">
            <template #default="{ row }">
              <AiTableActions :actions="getRowActions(row)" />
            </template>
          </el-table-column>
        </el-table>

        <!-- 分页 -->
        <div class="pagination-wrapper tm-pagination">
          <el-pagination
            v-model:current-page="pageParams.pageNum"
            v-model:page-size="pageParams.pageSize"
            :page-sizes="[10, 20, 50, 100]"
            :total="Number(total) || 0"
            layout="total, sizes, prev, pager, next, jumper"
            background
            @size-change="handleSizeChange"
            @current-change="handleCurrentChange"
          />
        </div>
      </el-card>
    </div>

    <!-- 分组弹窗 -->
    <el-drawer
      v-model="groupDialogVisible"
      :title="isEditGroup ? '编辑分组' : '新增分组'" size="min(92vw, 420px)"
      destroy-on-close
     class="ai-drawer">
      <el-form @submit.prevent ref="groupFormRef" :model="groupForm" :rules="groupRules" label-width="80px">
        <el-form-item label="分组名称" prop="name">
          <el-input v-model="groupForm.name" placeholder="请输入分组名称" maxlength="100" show-word-limit />
        </el-form-item>
        <el-form-item label="父级分组" v-if="!isEditGroup">
          <el-tree-select
            v-model="groupForm.pid"
            :data="[{ id: 0, name: '根目录', children: groupTree }]"
            :props="{ label: 'name', value: 'id', children: 'children' }"
            placeholder="选择父级(留空=根目录)"
            clearable
            check-strictly
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="groupDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="groupSubmitLoading" @click="handleSubmitGroup">确定</el-button>
      </template>
    </el-drawer>

    <!-- 创建数据集弹窗 -->
    <el-drawer
      v-model="datasetDialogVisible"
      :title="isEditDs ? '编辑数据集' : '新建数据集'" size="min(92vw, 640px)"
      destroy-on-close
      @closed="resetDatasetForm"
     class="ai-drawer">
      <el-form
        @submit.prevent
        ref="dsFormRef"
        :model="dsForm"
        :rules="dsRules"
        label-width="100px"
        label-position="top"
      >
        <el-form-item label="数据集名称" prop="name">
          <el-input v-model="dsForm.name" placeholder="请输入数据集名称" maxlength="100" show-word-limit />
        </el-form-item>
        <el-form-item label="所属分组" prop="groupId">
          <el-tree-select
            v-model="dsForm.groupId"
            :data="groupTree"
            :props="{ label: 'name', value: 'id', children: 'children' }"
            placeholder="选择分组"
            clearable
            check-strictly
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="数据源" prop="datasourceId">
          <el-select
            v-model="dsForm.datasourceId"
            placeholder="选择数据源"
            style="width: 100%"
            @change="handleDsChange"
          >
            <el-option v-for="ds in datasourceList" :key="ds.id" :label="`${ds.name} (${ds.type})`" :value="ds.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="数据集类型" prop="type" v-if="!isEditDs">
          <el-radio-group v-model="dsForm.type" @change="handleTypeChange">
            <el-radio-button value="db">数据库表</el-radio-button>
            <el-radio-button value="sql">自定义 SQL</el-radio-button>
            <el-radio-button value="api">API 数据</el-radio-button>
          </el-radio-group>
        </el-form-item>

        <!-- db 类型: 选表 -->
        <template v-if="dsForm.type === 'db' && dsForm.datasourceId">
          <el-form-item label="选择数据表" prop="tableName">
            <el-select
              v-model="dsTableName"
              placeholder="选择表"
              filterable
              style="width: 100%"
              :loading="tableOptionsLoading"
              @change="handleTableSelect"
            >
              <el-option
                v-for="t in tableList"
                :key="t.tableName"
                :label="`${t.tableName}${t.comment ? ' - ' + t.comment : ''}`"
                :value="t.tableName"
              />
            </el-select>
          </el-form-item>
          
          
          <el-form-item v-if="dsTableName" label="参数设置">
            <el-table :data="dsParams" size="small" border style="width: 100%">
              <el-table-column label="参数名" min-width="100" show-overflow-tooltip>
                <template #default="{ row }"
                  ><el-input v-model="row.name" size="small" placeholder="如 本单位过滤"
                /></template>
              </el-table-column>
              <el-table-column label="过滤字段" width="150">
                <template #default="{ row }">
                  
                  <el-select
                    v-model="row.bindField"
                    size="small"
                    filterable
                    allow-create
                    default-first-option
                    placeholder="选择字段或直接输入"
                    :loading="fieldOptionsLoading"
                  >
                    <el-option v-for="f in dsParamFieldOptions" :key="f" :label="f" :value="f" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="作用域" width="120">
                <template #default="{ row }">
                  <el-select v-model="row.scope" size="small">
                    <el-option value="global" label="全局生效" />
                    <el-option value="editor" label="仅编辑时生效" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="值来源" width="110">
                <template #default="{ row }">
                  <el-select v-model="row.source" size="small">
                    <el-option value="fixed" label="固定值" />
                    <el-option value="system" label="系统注入" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="值" min-width="150">
                <template #default="{ row }">
                  <el-select
                    v-if="row.scope === 'global' && row.source === 'system'"
                    v-model="row.systemKey"
                    size="small"
                    placeholder="选择系统键"
                  >
                    <el-option value="CURRENT_USER_ID" label="当前用户 ID" />
                    <el-option value="CURRENT_USER_NAME" label="当前用户账号" />
                    <el-option value="CURRENT_USER_DEPT" label="当前单位 ID" />
                    <el-option value="CURRENT_DEPT_AND_CHILDREN" label="本单位及下级单位" />
                    <el-option value="NOW" label="当前时间" />
                    <el-option value="TODAY" label="当前日期" />
                  </el-select>
                  <el-input
                    v-else-if="row.scope === 'global'"
                    v-model="row.fixedValue"
                    size="small"
                    placeholder="固定值"
                  />
                  <span v-else style="color: var(--ai-text-secondary); font-size: 12px">预览时填写</span>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="60" align="center">
                <template #default="{ $index }">
                  <el-button link type="danger" size="small" @click="dsParams.splice($index, 1)">删</el-button>
                </template>
              </el-table-column>
            </el-table>
            <el-button size="small" plain style="margin-top: 6px" @click="addDbParam">+ 添加参数</el-button>
            <div
              v-if="!dsParamFieldOptions.length"
              style="font-size: 12px; color: var(--el-color-warning); margin-top: 4px"
            >
              字段列表加载中或为空：可先手动输入过滤字段名，保存后重新打开将自动加载
            </div>
            <div style="font-size: 12px; color: var(--ai-text-secondary); margin-top: 6px">
              配置后，该数据集的所有查询将自动追加所选字段的过滤条件（用于行级权限控制）；如需范围/模糊过滤请改用自定义
              SQL 类型
            </div>
          </el-form-item>
        </template>

        <!-- sql 类型: 写 SQL -->
        <template v-if="dsForm.type === 'sql' && dsForm.datasourceId">
          <el-form-item label="SQL 查询语句" prop="sqlContent">
            <el-input
              v-model="dsSqlContent"
              type="textarea"
              :rows="6"
              placeholder="SELECT * FROM table_name WHERE dept_id = ${deptId}"
              @blur="parseSqlParams"
            />
            <el-button size="small" type="primary" plain style="margin-top: 8px" @click="parseSqlParams"
              >解析参数</el-button>
            
            <el-button
              size="small"
              type="primary"
              plain
              style="margin-top: 8px"
              :loading="previewSqlLoading"
              @click="handlePreviewSql"
              >预览 SQL</el-button>
          </el-form-item>
          
          <el-form-item v-if="dsParams.length" label="参数设置">
            <el-table :data="dsParams" size="small" border style="width: 100%">
              <el-table-column prop="name" label="参数名（自动解析）" min-width="110">
                <template #default="{ row }"
                  ><code>${{ '{' }}{{ row.name }}{{ '}' }}</code></template
                >
              </el-table-column>
              <el-table-column label="类型" width="90">
                <template #default="{ row }">
                  <el-select v-model="row.type" size="small">
                    <el-option value="text" label="文本" />
                    <el-option value="numerical" label="数值" />
                    <el-option value="time" label="时间" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="作用域" width="120">
                <template #default="{ row }">
                  <el-select v-model="row.scope" size="small">
                    <el-option value="global" label="全局生效" />
                    <el-option value="editor" label="仅编辑时生效" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="值来源" width="110">
                <template #default="{ row }">
                  <el-select v-model="row.source" size="small" :disabled="row.scope === 'editor'">
                    <el-option value="fixed" label="固定值" />
                    <el-option value="system" label="系统注入" />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="值" min-width="150">
                <template #default="{ row }">
                  <el-select
                    v-if="row.scope === 'global' && row.source === 'system'"
                    v-model="row.systemKey"
                    size="small"
                    placeholder="选择系统键"
                  >
                    <el-option value="CURRENT_USER_ID" label="当前用户 ID" />
                    <el-option value="CURRENT_USER_NAME" label="当前用户账号" />
                    <el-option value="CURRENT_USER_DEPT" label="当前单位 ID" />
                    <el-option value="CURRENT_DEPT_AND_CHILDREN" label="本单位及下级单位" />
                    <el-option value="NOW" label="当前时间" />
                    <el-option value="TODAY" label="当前日期" />
                  </el-select>
                  <el-input
                    v-else-if="row.scope === 'global'"
                    v-model="row.fixedValue"
                    size="small"
                    placeholder="固定值"
                  />
                  <span v-else style="color: var(--ai-text-secondary); font-size: 12px">预览时填写</span>
                </template>
              </el-table-column>
            </el-table>
          </el-form-item>
        </template>

        <!-- api 类型: 选 API 定义 -->
        <template v-if="dsForm.type === 'api' && dsForm.datasourceId">
          <el-form-item label="API 定义" prop="apiIndex">
            <el-select v-model="dsApiIndex" placeholder="选择 API 定义" style="width: 100%">
              <el-option
                v-for="(api, idx) in apiDefinitions"
                :key="idx"
                :label="api.name || `API_${idx}`"
                :value="idx"
              />
            </el-select>
          </el-form-item>
        </template>

        <!-- 预览区域 -->
        <template v-if="previewData">
          <el-divider content-position="left">数据预览</el-divider>
          <el-table :data="previewData.rows" border stripe size="small" max-height="300">
            <el-table-column
              v-for="f in previewData.fields"
              :key="f.name"
              :prop="f.name"
              :label="f.comment || f.name"
              min-width="120"
              show-overflow-tooltip
            >
              <template #default="{ row }">{{ row[f.name] }}</template>
            </el-table-column>
          </el-table>
          <p style="color: var(--ai-text-secondary); font-size: 12px; margin-top: 4px">
            共 {{ previewData.total }} 条记录
          </p>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="datasetDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="dsSubmitLoading" @click="handleSubmitDataset">确定</el-button>
      </template>
    </el-drawer>

    <!-- 字段管理抽屉 -->
    
    <el-drawer v-model="fieldsDrawerVisible" title="字段管理" size="780px">
      <template #header>
        <div style="display: flex; align-items: center; gap: 8px">
          <span>字段管理</span>
          <el-tag size="small">{{ currentDsName }}</el-tag>
        </div>
      </template>
      <div style="margin-bottom: 10px; text-align: right">
        <el-button type="primary" size="small" @click="handleAddCalcField">计算字段</el-button>
      </div>
      <el-table :data="fieldsData" v-loading="fieldsLoading" border stripe size="small">
        <el-table-column prop="name" label="显示名称" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">
            <el-input v-model="row.name" size="small" :disabled="row.extField === 1" maxlength="200" />
          </template>
        </el-table-column>
        <el-table-column prop="originName" label="原始列名/表达式" width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.extField !== 1">{{ row.originName }}</span>
            <el-tooltip v-else :content="row.originName" placement="top">
              <el-tag size="small" type="warning" style="cursor: default">计算字段</el-tag>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column prop="type" label="原始类型" width="100" />
        <el-table-column label="分类" width="100" align="center">
          <template #default="{ row }">
            <el-tag
              :type="row.groupType === 'd' ? '' : 'success'"
              size="small"
              style="cursor: pointer"
              @click="toggleGroupType(row)"
            >
              {{ row.groupType === 'd' ? '维度' : '度量' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="DE类型" width="100" align="center">
          <template #default="{ row }">
            <el-select v-model="row.deType" size="small" style="width: 80px">
              <el-option :value="0" label="文本" />
              <el-option :value="1" label="时间" />
              <el-option :value="2" label="整数" />
              <el-option :value="3" label="浮点" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="启用" width="70" align="center">
          <template #default="{ row }">
            <el-switch v-model="row.checked" :active-value="1" :inactive-value="0" size="small" />
          </template>
        </el-table-column>
        
        <el-table-column label="字段长度" width="110" align="center">
          <template #default="{ row }">
            <el-input-number
              v-model="row.fieldLength"
              :min="0"
              :max="65535"
              size="small"
              controls-position="right"
              style="width: 90px"
              placeholder="不限"
            />
          </template>
        </el-table-column>
        <el-table-column label="主键" width="70" align="center">
          <template #default="{ row }">
            <el-switch v-model="row.isPrimary" :active-value="1" :inactive-value="0" size="small" />
          </template>
        </el-table-column>
        <el-table-column label="语义角色" width="215">
          <template #default="{ row }">
            <span v-if="row.extField === 1" style="color: var(--el-text-color-secondary); font-size: 12px">
              计算字段不可声明
            </span>
            <div v-else style="display: flex; align-items: center; gap: 6px">
              <el-select v-model="row.declaredRole" size="small" style="width: 118px" placeholder="未声明">
                <el-option value="" label="未声明（自动推断）" />
                <el-option
                  v-for="opt in semanticRoleOptions"
                  :key="opt.value"
                  :value="opt.value"
                  :label="opt.label"
                />
              </el-select>
              <el-tag size="small" effect="plain" :type="row.roleSource === 'DECLARED' ? 'success' : 'info'">
                {{ row.roleSource === 'DECLARED' ? '已声明' : '推断：' + (row.semanticRole || '—') }}
              </el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90" align="center">
          <template #default="{ row }">
            
            
            <el-button
              link
              type="primary"
              size="small"
              :loading="copyingFieldId === row.id"
              :disabled="row.extField === 2"
              @click="handleCopyField(row)"
              >复制</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div style="margin-top: 16px; text-align: right">
        <el-button :loading="fieldRoleSaving" @click="handleSaveFieldRoles">保存语义角色</el-button>
        <el-button type="primary" :loading="fieldsSaving" @click="handleSaveFields">保存字段配置</el-button>
      </div>
    </el-drawer>

    
    <!-- 计算字段弹窗：左表达式编辑 / 中字段引用 / 右函数参考 -->
    <el-drawer
      v-model="calcDialogVisible"
      :title="calcForm.id ? '编辑计算字段' : '新建计算字段'" size="min(92vw, 920px)"
      destroy-on-close
     class="ai-drawer">
      <el-form @submit.prevent label-width="80px" size="small">
        <el-form-item label="字段名称">
          <el-input
            v-model="calcForm.name"
            placeholder="请输入字段显示名称"
            style="width: 260px"
            maxlength="200"
            show-word-limit
          />
        </el-form-item>
        <el-form-item label="分类/类型">
          <el-radio-group v-model="calcForm.groupType">
            <el-radio value="d">维度</el-radio>
            <el-radio value="q">度量</el-radio>
          </el-radio-group>
          <el-select v-model="calcForm.deType" style="width: 100px; margin-left: 12px">
            <el-option :value="0" label="文本" />
            <el-option :value="1" label="时间" />
            <el-option :value="2" label="整数" />
            <el-option :value="3" label="浮点" />
          </el-select>
        </el-form-item>
      </el-form>
      <div style="display: flex; gap: 8px; height: 320px">
        <div style="flex: 1.4; display: flex; flex-direction: column">
          <div style="font-size: 12px; color: var(--ai-text-secondary); margin-bottom: 4px">
            表达式（MySQL 语法，点击右侧字段/函数插入）
          </div>
          <el-input
            ref="calcExprRef"
            v-model="calcForm.expression"
            type="textarea"
            style="flex: 1"
            :autosize="false"
            maxlength="200"
            placeholder="例：CONCAT(name, mobile)"
          />
          <div style="margin-top: 4px; font-size: 12px; color: var(--ai-text-secondary); text-align: right">
            表达式最长 200 字符（数据库 origin_name varchar(200)）
          </div>
          <div style="margin-top: 8px; text-align: right">
            <el-button size="small" :loading="calcValidating" @click="handleValidateCalc">试算</el-button>
            <span
              v-if="calcValidateMsg"
              style="font-size: 12px; margin-left: 8px"
              :style="{ color: calcValidateOk ? 'var(--el-color-success)' : 'var(--el-color-danger)' }"
              >{{ calcValidateMsg }}</span
            >
          </div>
        </div>
        <div style="flex: 1; border: 1px solid var(--ai-border-light); border-radius: 4px; overflow: auto">
          <div
            style="
              font-size: 12px;
              color: var(--ai-text-secondary);
              padding: 4px 8px;
              border-bottom: 1px solid var(--ai-border-light);
            "
          >
            字段引用
          </div>
          <div
            v-for="f in fieldsData.filter(x => x.extField !== 1)"
            :key="f.originName"
            class="calc-ref-item"
            style="padding: 4px 8px; font-size: 12px; cursor: pointer"
            role="button" tabindex="0"
            @click="insertCalcExpr(f.originName)"
            @keydown.enter="insertCalcExpr(f.originName)"
          >
            {{ f.originName }}（{{ f.name }}）
          </div>
        </div>
        <div style="flex: 1; border: 1px solid var(--ai-border-light); border-radius: 4px; overflow: auto">
          <div
            style="
              font-size: 12px;
              color: var(--ai-text-secondary);
              padding: 4px 8px;
              border-bottom: 1px solid var(--ai-border-light);
            "
          >
            函数参考（点击插入）
          </div>
          
          <div style="padding: 4px 8px">
            <el-input v-model="calcFnSearch" size="small" clearable placeholder="搜索函数" />
          </div>
          <div
            v-for="fn in calcFunctionsFiltered"
            :key="fn.expr"
            class="calc-ref-item"
            style="padding: 4px 8px; font-size: 12px; cursor: pointer"
            :title="fn.desc"
            role="button" tabindex="0"
            @keydown.enter="insertCalcExpr(fn.expr)"
            @click="insertCalcExpr(fn.expr)"
          >
            <b>{{ fn.expr }}</b> <span style="color: var(--ai-text-secondary)">{{ fn.desc }}</span>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="calcDialogVisible = false">取 消</el-button>
        <el-button type="primary" :loading="calcSaving" @click="handleSaveCalcField">保存</el-button>
      </template>
    </el-drawer>

    <!-- 数据预览弹窗 -->
    <el-dialog
      v-model="previewDialogVisible"
      :title="`数据集预览 - ${previewCurrentRow?.name || ''}`"
      width="min(92vw, 1080px)"
      destroy-on-close
      class="ai-dialog"
    >
      
      <el-tabs v-model="previewActiveTab">
        <el-tab-pane label="数据预览" name="data">
          <el-table
            :data="previewDialogData?.rows || []"
            border
            stripe
            size="small"
            max-height="400"
            v-loading="previewLoading"
          >
            <template #empty><el-empty description="暂无数据" :image-size="60" /></template>
            <el-table-column
              v-for="f in previewDialogData?.fields || []"
              :key="f.name"
              :prop="f.name"
              :label="f.comment || f.name"
              min-width="120"
              show-overflow-tooltip
            >
              <template #default="{ row }">{{ row[f.name] }}</template>
            </el-table-column>
          </el-table>
          <div style="display: flex; justify-content: space-between; align-items: center; margin-top: 12px">
            <div style="display: flex; align-items: center; gap: 12px">
              <span style="color: var(--ai-text-secondary); font-size: 12px"
                >共 {{ previewDialogData?.total || 0 }} 条记录</span
              >
              <el-button
                type="success"
                size="small"
                :loading="previewExporting"
                :disabled="!previewDialogData?.fields?.length"
                @click="handleExportPreviewExcel"
                v-if="hasPermission('warehouse:dataset:export')"
                >导出 Excel</el-button>
            </div>
            <el-pagination
              v-model:current-page="previewPageNum"
              v-model:page-size="previewPageSize"
              :page-sizes="[50, 100, 200, 500]"
              :total="Number(previewDialogData?.total) || 0"
              layout="total, sizes, prev, pager, next, jumper"
              @current-change="handlePreviewPageChange"
              @size-change="handlePreviewSizeChange"
            />
          </div>
        </el-tab-pane>
        <el-tab-pane label="结构预览" name="structure">
          <el-table
            :data="previewStructureFields"
            border
            stripe
            size="small"
            max-height="440"
            v-loading="previewLoading"
          >
            <el-table-column type="index" label="#" width="50" align="center" />
            <el-table-column prop="name" label="字段名" min-width="140" show-overflow-tooltip />
            <el-table-column prop="originName" label="物理列名" min-width="140" show-overflow-tooltip />
            <el-table-column prop="comment" label="显示名" min-width="130" show-overflow-tooltip />
            <el-table-column label="字段类型" width="110" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.extField === 1 ? 'warning' : 'info'">{{
                  row.extField === 1 ? '计算字段' : '物理字段'
                }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="维度/度量" width="100" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.groupType === 'd' ? '' : 'success'">{{
                  row.groupType === 'd' ? '维度' : '度量'
                }}</el-tag>
              </template>
            </el-table-column>
            
            <el-table-column label="数据类型" width="100" align="center">
              <template #default="{ row }">{{ deTypeLabel(row.deType) }}</template>
            </el-table-column>
          </el-table>
          <p style="color: var(--ai-text-secondary); font-size: 12px; margin-top: 6px">
            共 {{ previewStructureFields.length }} 个字段（含计算字段）
          </p>
        </el-tab-pane>
      </el-tabs>
    </el-dialog>

    <!-- AI 数据智能抽屉 -->
    <el-drawer v-model="aiDrawerVisible" size="720px" destroy-on-close>
      <template #header>
        <div style="display: flex; align-items: center; gap: 8px; justify-content: space-between; width: 100%">
          <div style="display: flex; align-items: center; gap: 8px">
            <span>AI 数据智能</span>
            <el-tag size="small">{{ aiCurrentDsName }}</el-tag>
          </div>
          <el-button type="primary" size="small" @click="showGenerateConfigDialog">
            <el-icon><MagicStick /></el-icon> 生成AI配置
          </el-button>
        </div>
      </template>

      <el-tabs v-model="aiActiveTab" type="border-card">
        <!-- Tab 1: 数据摘要 -->
        <el-tab-pane label="数据摘要" name="digest">
          
          <el-form v-loading="aiDigestLoading" @submit.prevent :model="aiDigest" label-width="100px" label-position="top">
            <el-form-item label="摘要描述">
              <el-input
                v-model="aiDigest.summary"
                type="textarea"
                :rows="4"
                placeholder="自然语言描述数据集的内容、规模、维度、用途"
              />
            </el-form-item>
            <el-row :gutter="16">
              <el-col :span="12">
                <el-form-item label="估计行数">
                  <el-input-number v-model="aiDigest.rowCountEstimate" :min="0" style="width: 100%" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="数据域">
                  <el-select v-model="aiDigest.dataDomain" placeholder="选择" clearable style="width: 100%">
                    <el-option value="knowledge" label="知识库" />
                    <el-option value="user" label="用户/权限" />
                    <el-option value="log" label="日志/审计" />
                    <el-option value="analytics" label="分析/统计" />
                  </el-select>
                </el-form-item>
              </el-col>
            </el-row>
            <el-row :gutter="16">
              <el-col :span="12">
                <el-form-item label="时间范围">
                  <el-input v-model="aiDigest.timeRange" placeholder="如 2024-01 ~ 2026-07" maxlength="100" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="更新频率">
                  <el-select v-model="aiDigest.updateFrequency" placeholder="选择" clearable style="width: 100%">
                    <el-option value="real-time" label="实时" />
                    <el-option value="60s" label="60秒" />
                    <el-option value="daily" label="每日" />
                    <el-option value="manual" label="手动" />
                  </el-select>
                </el-form-item>
              </el-col>
            </el-row>
          </el-form>
          <div style="text-align: right; margin-top: 12px">
            <el-button type="primary" :loading="aiDigestSaving" @click="handleSaveDigest">保存摘要</el-button>
          </div>
        </el-tab-pane>

        <!-- Tab 2: 字段元数据 -->
        <el-tab-pane label="字段元数据" name="schema">
          <el-alert
            type="info"
            :closable="false"
            show-icon
            style="margin-bottom: 12px"
            title="为每个字段补充显示名、别名、枚举值等扩展信息，帮助 AI Agent 更好理解数据含义。"
          />
          <el-table :data="aiFieldMetas" v-loading="aiSchemaLoading" border stripe size="small" max-height="500">
            <template #empty>
              <AiEmptyState compact description="暂无字段元数据，点击下方按钮从字段定义生成" />
            </template>
            <el-table-column prop="fieldName" label="字段名" width="120" show-overflow-tooltip />
            <el-table-column label="显示名" min-width="120">
              <template #default="{ row }"
                ><el-input v-model="row.displayName" size="small" maxlength="128" placeholder="中文含义"
              /></template>
            </el-table-column>
            <el-table-column label="别名" width="110">
              <template #default="{ row }"
                ><el-input v-model="row.alias" size="small" maxlength="128" placeholder="别名"
              /></template>
            </el-table-column>
            <el-table-column label="枚举值" min-width="140">
              <template #default="{ row }"
                ><el-input v-model="row.enumValues" size="small" maxlength="1000" placeholder='JSON: ["a","b"]'
              /></template>
            </el-table-column>
            <el-table-column label="敏感" width="60" align="center">
              <template #default="{ row }"
                ><el-switch v-model="row.isSensitive" :active-value="1" :inactive-value="0" size="small"
              /></template>
            </el-table-column>
            <el-table-column label="索引" width="60" align="center">
              <template #default="{ row }"
                ><el-switch v-model="row.isIndexed" :active-value="1" :inactive-value="0" size="small"
              /></template>
            </el-table-column>
            <el-table-column label="说明" min-width="140" show-overflow-tooltip>
              <template #default="{ row }"
                ><el-input v-model="row.description" size="small" maxlength="500" placeholder="说明"
              /></template>
            </el-table-column>
          </el-table>
          <div style="display: flex; justify-content: space-between; margin-top: 12px">
            <el-button :loading="aiInitMetaLoading" @click="handleInitFieldMetas">从字段定义生成</el-button>
            <el-button type="primary" :loading="aiSchemaSaving" @click="handleSaveSchema">保存字段元数据</el-button>
          </div>
        </el-tab-pane>

        <!-- Tab 3: 查询推荐 -->
        <el-tab-pane label="查询推荐" name="recommend">
          
          <el-form v-loading="aiRecommendLoading" @submit.prevent :model="aiRecommend" label-width="120px" label-position="top">
            <el-form-item label="推荐过滤字段">
              <el-input
                v-model="aiRecommend.recommendedFilters"
                type="textarea"
                :rows="2"
                maxlength="1000"
                placeholder='JSON 数组，如 ["status","category"]'
              />
            </el-form-item>
            <el-form-item label="推荐维度(GROUP BY)">
              <el-input
                v-model="aiRecommend.recommendedDimensions"
                type="textarea"
                :rows="2"
                maxlength="1000"
                placeholder='JSON 数组，如 ["space_id","status"]'
              />
            </el-form-item>
            <el-form-item label="推荐度量(聚合)">
              <el-input
                v-model="aiRecommend.recommendedMetrics"
                type="textarea"
                :rows="2"
                maxlength="1000"
                placeholder='JSON 数组，如 ["id","doc_count"]'
              />
            </el-form-item>
            <el-form-item label="推荐时间字段">
              <el-input v-model="aiRecommend.recommendedTimeField" maxlength="128" placeholder="如 create_time" />
            </el-form-item>
            <el-form-item label="示例查询">
              <el-input
                v-model="aiRecommend.sampleQueries"
                type="textarea"
                :rows="4"
                placeholder='JSON 数组，如 [{"name":"统计","query":"GROUP BY status, COUNT(*)"}]'
              />
            </el-form-item>
          </el-form>
          <div style="text-align: right; margin-top: 12px">
            <el-button type="primary" :loading="aiRecommendSaving" @click="handleSaveRecommend">保存推荐配置</el-button>
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-drawer>

    <!-- 生成AI配置弹窗 -->
    <el-drawer v-model="generateConfigDialogVisible" title="AI 生成数据集配置" size="min(92vw, 560px)" destroy-on-close class="ai-drawer">
      <el-alert
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 16px"
        title="AI 将基于数据集结构和样本数据，自动生成数据摘要、字段元数据和查询推荐配置。"
      />
      <el-form @submit.prevent label-width="100px">
        <el-form-item label="辅助分析文本">
          <el-input
            v-model="auxiliaryText"
            type="textarea"
            :rows="4"
            placeholder="可选：输入业务背景、分析目的、关注重点等辅助信息，帮助 AI 生成更精准的配置"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="generateConfigDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="generateConfigLoading" @click="handleGenerateConfig"> 开始生成 </el-button>
      </template>
    </el-drawer>

    
    <el-drawer
      v-model="apiDialogVisible"
      :title="`发布接口 - ${apiDialogRow?.name || ''}`" size="min(92vw, 640px)"
      destroy-on-close
     class="ai-drawer">
      <!-- 已发布视图 -->
      <template v-if="apiRecord">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="接口名称">{{ apiRecord.name }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            
            <el-switch
              :model-value="apiRecord.status === 1"
              :loading="apiStatusUpdating"
              :disabled="apiStatusUpdating || !hasPermission('warehouse:api:manage')"
              @change="toggleApiStatus"
              active-text="启用"
              inactive-text="停用"
            />
          </el-descriptions-item>
          <el-descriptions-item label="调用地址">
            <el-input v-if="apiCallUrl" :model-value="apiCallUrl" readonly size="small">
              <template #append>
                <el-button @click="copyApiUrl">复制</el-button>
              </template>
            </el-input>
            <span v-else class="api-token-hint"
              >令牌仅发布/刷新时显示一次。请点击下方「刷新」生成新的 Access Token，再复制带 token 的调用地址。</span
            >
          </el-descriptions-item>
          <el-descriptions-item label="Access Token">
            <el-input
              :model-value="apiPlaintextToken"
              readonly
              size="small"
              placeholder="仅发布/刷新时显示一次，请点击刷新重新生成"
            >
              <template #append>
                
                <el-button
                  :loading="refreshingToken"
                  @click="handleRefreshToken"
                  v-if="hasPermission('warehouse:api:manage')"
                  >刷新</el-button>
              </template>
            </el-input>
          </el-descriptions-item>
        </el-descriptions>
        <div style="margin-top: 12px; color: var(--ai-text-secondary); font-size: 12px">
          外部系统通过 GET 调用地址获取数据（支持 pageNum/pageSize 参数）；停用后接口返回 403。
          令牌只保存加盐摘要，关闭弹窗后无法再次查看，遗失请点「刷新」轮换。
        </div>
      </template>
      <!-- 未发布视图 -->
      <template v-else>
        
        <el-form v-loading="apiDialogLoading" @submit.prevent label-width="90px">
          <el-form-item label="接口名称" required>
            <el-input v-model="apiForm.name" placeholder="输入对外接口名称" maxlength="128" show-word-limit />
          </el-form-item>
          
          <el-form-item label="描述">
            <el-input
              v-model="apiForm.description"
              type="textarea"
              :rows="2"
              maxlength="1000"
              show-word-limit
              placeholder="接口用途说明（可选）"
            />
          </el-form-item>
        </el-form>
        <el-alert
          type="info"
          :closable="false"
          show-icon
          title="发布后将生成带 token 的开放访问地址，可在网关白名单路径下免登录调用"
        />
      </template>
      <template #footer>
        <template v-if="apiRecord">
          
          <el-button
            type="danger"
            plain
            :loading="deletingApi"
            @click="handleDeleteApi"
            v-if="hasPermission('warehouse:api:manage')"
            >删除接口</el-button>
          <el-button @click="apiDialogVisible = false">关闭</el-button>
        </template>
        <template v-else>
          <el-button @click="apiDialogVisible = false">取消</el-button>
          <el-button
            type="primary"
            :loading="apiPublishing"
            @click="handlePublishApi"
            v-if="hasPermission('warehouse:api:manage')"
            >发布</el-button>
        </template>
      </template>
    </el-drawer>

    
    
    <el-dialog v-model="refsVisible" :title="`引用关系 - ${refsData.name || ''}`" width="min(92vw, 720px)" class="ai-dialog">
      <div style="display: flex; align-items: center; justify-content: space-between; margin-bottom: 4px">
        <el-divider content-position="left" style="flex: 1; margin: 0"
          >被以下数据大屏引用（{{ (refPanels || []).length }}）</el-divider
        >
        <el-button size="small" :icon="Refresh" :loading="refsLoading" @click="loadRefs" style="margin-left: 8px"
          >更新</el-button>
      </div>
      <el-table :data="refPanels" size="small" border max-height="260">
        <el-table-column type="index" label="#" width="50" />
        <el-table-column prop="name" label="数据大屏名称" min-width="180" show-overflow-tooltip />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'published' ? 'success' : 'info'">{{
              row.status === 'published' ? '已发布' : '草稿'
            }}</el-tag>
          </template>
        </el-table-column>
      </el-table>
      
      <AiEmptyState
        v-if="!(refPanels || []).length"
        compact
        description="暂无数据大屏引用该数据集"
      />
      
      <el-divider content-position="left" style="margin: 20px 0 8px"
        >被以下监控引用（{{ (refMonitors || []).length }}）</el-divider
      >
      <el-table v-if="(refMonitors || []).length" :data="refMonitors" size="small" border max-height="220">
        <el-table-column type="index" label="#" width="50" />
        <el-table-column label="类型" width="130">
          <template #default="{ row }">{{ row.type === 'REPORT_TASK' ? 'AI 报告任务' : '监控规则' }}</template>
        </el-table-column>
        <el-table-column prop="name" label="名称" min-width="180" show-overflow-tooltip />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'enabled' ? 'success' : 'info'">{{
              row.status === 'enabled' ? '启用' : '停用'
            }}</el-tag>
          </template>
        </el-table-column>
      </el-table>
      <AiEmptyState
        v-else
        compact
        description="暂无监控规则或报告任务引用该数据集"
      />
      <div
        v-if="(refPanels || []).length || (refMonitors || []).length"
        style="font-size: 12px; color: var(--el-color-warning); margin-top: 4px"
      >
        被大屏或监控引用的数据集无法删除，请先解除绑定。
      </div>
      <template v-if="refPublishedApi">
        <el-divider content-position="left" style="margin: 20px 0 8px">已发布开放接口</el-divider>
        <el-table :data="[refPublishedApi]" size="small" border>
          <el-table-column prop="apiCode" label="接口编码" min-width="120" />
          <el-table-column prop="name" label="接口名称" min-width="140" show-overflow-tooltip />
          <el-table-column label="状态" width="100" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">{{
                row.status === 1 ? '启用中' : '已停用'
              }}</el-tag>
            </template>
          </el-table-column>
        </el-table>
        <div style="font-size: 12px; color: var(--el-color-warning); margin-top: 4px">
          启用中的发布接口会阻止该数据集删除；请先在数据集列表「发布接口」中停用或删除。
        </div>
      </template>
    </el-dialog>

    
    <el-drawer v-model="paramsPromptVisible" title="请输入参数值" size="min(92vw, 420px)" :close-on-click-modal="false" class="ai-drawer">
      <el-form @submit.prevent label-width="120px" size="small">
        <el-form-item v-for="p in paramsPromptItems" :key="p.name" :label="p.name">
          <el-input
            v-model="paramsPromptValues[p.name]"
            :placeholder="'类型：' + (p.type === 'numerical' ? '数值' : p.type === 'time' ? '时间' : '文本')"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="paramsPromptVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmParamsPrompt">执行查询</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { useRoute } from 'vue-router';
import { ref, reactive, onMounted, computed, watch } from 'vue';
import { Plus, Edit, Delete, Refresh, MagicStick, Loading } from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';
import { AiTableActions, AiDesktopOnlyNotice, computeTableActionColumnWidth, useIsMobile } from '@web/shared';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';

const { isMobile } = useIsMobile();

const actionColumnWidth = computed(() => computeTableActionColumnWidth(tableData.value, getRowActions));
import { notifySuccess, notifyError, notifyWarning, notifyInfo } from '@web/shared/utils/notify';

function getRowActions(row) {
  return [
    { key: 'preview', label: '预览', handler: () => handlePreview(row) },
    { key: 'fields', label: '字段', handler: () => handleShowFields(row) },
    {
      key: 'edit',
      label: '编辑',
      tone: 'primary',
      visible: hasPermission('bi:dataset:edit') || hasPermission('warehouse:dataset:manage'),
      disabled: deletingDatasetId.value === row.id,
      handler: () => handleEditDataset(row)
    },
    {
      key: 'publishApi',
      label: '发布接口',
      tone: 'primary',
      visible: hasPermission('warehouse:api:manage'),
      handler: () => openApiDialog(row)
    },
    {
      key: 'refs',
      label: '引用关系',
      loading: refsLoadingId.value === row.id,
      handler: () => handleShowRefs(row)
    },
    {
      key: 'ai',
      label: 'AI 智能',
      tone: 'primary',
      visible: hasPermission('bi:ai:intelligence'),
      handler: () => handleShowAi(row)
    },
    {
      key: 'delete',
      label: '删除',
      danger: true,
      visible: hasPermission('bi:dataset:delete') || hasPermission('warehouse:dataset:manage'),
      loading: deletingDatasetId.value === row.id,
      handler: () => handleDeleteDataset(row)
    }
  ];
}
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { copyText } from '@web/shared/src/utils/clipboard';
import {
  getDatasetGroupTree,
  createDatasetGroup,
  updateDatasetGroup,
  deleteDatasetGroup,
  getDatasetPage,
  createDataset,
  updateDataset,
  deleteDataset,
  previewDataset,
  exportDatasetPreviewExcel,
  getDatasetFields,
  batchEditDatasetFields,
  declareDatasetFieldSemanticRoles,
  publishDatasetApi,
  getPublishedApiByDataset,
  updatePublishedApi,
  refreshApiToken,
  deletePublishedApi,
  getDatasourcePage,
  getDatasourceById,
  getDatasourceTables,
  getDatasetDigest,
  saveDatasetDigest,
  getDatasetSchemaMeta,
  saveDatasetSchemaMeta,
  getDatasetRecommend,
  saveDatasetRecommend,
  generateAiConfig,
  getMaterializedConfigList,
  saveCalcField,
  validateCalcField,
  getDatasetRefs,
  copyField,
  getDatasourceTableFields
} from '@web/shared/src/api/warehouse';
import { filterCalcFunctions } from '../utils/calcFunctions';

// ── 常量 ────────────────────────────────────────
const typeTagMap = { db: '', sql: 'warning', api: 'success', excel: 'info' };
const typeLabelMap = { db: '数据库表', sql: 'SQL', api: 'API', excel: 'Excel' };

/**
 * 物化表配置列表（从后端 API 加载）
 * 用于在数据集列表中显示"物化表"标签
 */
const materializedConfigs = ref([]);

/**
 * 判断数据集是否为物化表
 * 通过匹配 dorisTable 字段或数据集 name 与物化表配置的 description/tableName
 */
function isMaterialized(row) {
  if (!row || materializedConfigs.value.length === 0) return false;

  // 历史数据集可能只在 info.table 保存物化表名，dorisTable 尚未回填。
  // 同时兼容 info 已被 API 反序列化为对象或仍为 JSON 字符串的情况。
  let sourceTable = '';
  if (row.info && typeof row.info === 'object') {
    sourceTable = row.info.table || '';
  } else if (typeof row.info === 'string' && row.info.trim()) {
    try {
      sourceTable = JSON.parse(row.info).table || '';
    } catch {
      sourceTable = '';
    }
  }

  // 函数内一次性常量集合改 Set.has（Sonar S7776），非响应式数据不受影响
  const identifiers = new Set([row.dorisTable, sourceTable, row.name].filter(Boolean));
  return materializedConfigs.value.some(
    config => identifiers.has(config.tableName) || identifiers.has(config.description)
  );
}

/**
 * 加载物化表配置列表（用于标识物化数据集）
 */
async function loadMaterializedConfigs() {
  try {
    const res = await getMaterializedConfigList();
    materializedConfigs.value = res.data || [];
  } catch (e) {
    console.error('加载物化表配置失败:', e);
  }
}

// ── 分组树 ──────────────────────────────────────
const treeRef = ref(null);
const groupTree = ref([]);
const selectedGroupId = ref(null);

const groupDialogVisible = ref(false);
const isEditGroup = ref(false);
const groupSubmitLoading = ref(false);
const groupFormRef = ref(null);
const editingGroupId = ref(null);
const groupForm = reactive({ name: '', pid: 0 });
const groupRules = { name: [{ required: true, message: '请输入分组名称', trigger: 'blur' }] };

async function loadGroupTree() {
  try {
    const res = await getDatasetGroupTree();
    groupTree.value = res.data || [];
  } catch (e) {
    console.error(e);
  }
}

function handleGroupClick(data) {
  selectedGroupId.value = data.id;
  pageParams.pageNum = 1;
  fetchDatasets();
}

function handleAddGroup() {
  if (!ensurePermission(['bi:dataset:add', 'warehouse:dataset:group'])) return;
  isEditGroup.value = false;
  groupForm.name = '';
  groupForm.pid = selectedGroupId.value || 0;
  groupDialogVisible.value = true;
}

function handleEditGroup(data) {
  if (!ensurePermission(['bi:dataset:edit', 'warehouse:dataset:group'])) return;
  isEditGroup.value = true;
  editingGroupId.value = data.id;
  groupForm.name = data.name;
  groupForm.pid = data.pid;
  groupDialogVisible.value = true;
}

// PRG-08 分组删除进行中按节点 id 记录：树节点删除图标原位转圈，同节点操作图标禁点（confirm 关闭后置位）
const deletingGroupId = ref(null);

function handleDeleteGroup(data) {
  if (!ensurePermission(['bi:dataset:edit', 'warehouse:dataset:group'])) return;
  ElMessageBox.confirm(`确定删除分组「${data.name}」？`, '提示', { type: 'warning' })
    .then(async () => {
      deletingGroupId.value = data.id;
      try {
        await deleteDatasetGroup(data.id);
        notifySuccess('删除成功');
        loadGroupTree();
        if (selectedGroupId.value === data.id) {
          selectedGroupId.value = null;
          fetchDatasets();
        }
      } catch (e) {
        console.error(e);
      } finally {
        deletingGroupId.value = null;
      }
    })
    .catch(() => {});
}

async function handleSubmitGroup() {
  // 校验失败时 validate() 会 reject 字段错误对象，须在此消化，避免冒泡到全局错误页
  const valid = await groupFormRef.value.validate().catch(() => false);
  if (!valid) return;
  groupSubmitLoading.value = true;
  try {
    if (isEditGroup.value) {
      await updateDatasetGroup(editingGroupId.value, { name: groupForm.name });
    } else {
      await createDatasetGroup({ name: groupForm.name, pid: groupForm.pid });
    }
    notifySuccess(isEditGroup.value ? '更新成功' : '创建成功');
    groupDialogVisible.value = false;
    loadGroupTree();
  } catch (e) {
    console.error(e);
  } finally {
    groupSubmitLoading.value = false;
  }
}

// ── 数据集列表 ──────────────────────────────────
const loading = ref(false);
const tableData = ref([]);
const total = ref(0);
const pageParams = reactive({ pageNum: 1, pageSize: 10 });
const searchForm = reactive({ keyword: '' });

async function fetchDatasets() {
  loading.value = true;
  try {
    const res = await getDatasetPage({
      groupId: selectedGroupId.value || undefined,
      keyword: searchForm.keyword || undefined,
      pageNum: pageParams.pageNum,
      pageSize: pageParams.pageSize
    });
    tableData.value = res.data?.records || [];
    total.value = Number(res.data?.total) || 0;
  } catch (e) {
    console.error(e);
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pageParams.pageNum = 1;
  fetchDatasets();
}
function handleCurrentChange(v) {
  pageParams.pageNum = v;
  fetchDatasets();
}
function handleSizeChange(v) {
  pageParams.pageSize = v;
  pageParams.pageNum = 1;
  fetchDatasets();
}

// 数据集引用关系
const refsVisible = ref(false);
const refsData = ref({});
const refPanels = ref([]);
const refMonitors = ref([]);
const refPublishedApi = ref(null);
const refsLoading = ref(false);
/** 正在加载引用关系的行 id：行按钮只让被点击的那一行转圈（原布尔会让所有行同时转，OCR medium） */
const refsLoadingId = ref(null);
const refsRow = ref(null);
// 弹窗内「更新」按钮复用
const loadRefs = async () => {
  if (!refsRow.value?.id) return;
  refsLoading.value = true;
  refsLoadingId.value = refsRow.value.id;
  try {
    const res = await getDatasetRefs(refsRow.value.id);
    const payload = res.data || {};
    refPanels.value = Array.isArray(payload) ? payload : payload.panels || [];
    refMonitors.value = Array.isArray(payload) ? [] : payload.monitors || [];
    refPublishedApi.value = Array.isArray(payload) ? null : payload.publishedApi || null;
  } catch (e) {
    console.error('加载数据集引用关系失败:', e);
  } finally {
    refsLoading.value = false;
    refsLoadingId.value = null;
  }
};
const handleShowRefs = row => {
  refsRow.value = row;
  refsData.value = { name: row.name };
  refPanels.value = [];
  refMonitors.value = [];
  refPublishedApi.value = null;
  refsVisible.value = true;
  loadRefs();
};

// 字段复制（引用字段，
// PRG-08 复制进行中按行 id 记录：触发按钮自带行级转圈，期间防重复点击
const copyingFieldId = ref(null);

const handleCopyField = async row => {
  if (!ensurePermission('bi:dataset:edit')) return;
  if (copyingFieldId.value) return;
  copyingFieldId.value = row.id;
  try {
    const res = await copyField(currentDsId.value, row.id);
    notifySuccess(`已复制为「${(res.data && res.data.name) || row.name + '_copy'}」`);
    fieldsLoading.value = true;
    try {
      const r = await getDatasetFields(currentDsId.value);
      setFieldsData(r.data || []);
    } finally {
      fieldsLoading.value = false;
    }
  } catch (e) {
    console.error(e);
  } finally {
    copyingFieldId.value = null;
  }
};

// PRG-08 删除进行中按行 id 记录：行删除按钮自带转圈，同行编辑按钮禁点（confirm 关闭后置位）
const deletingDatasetId = ref(null);

function handleDeleteDataset(row) {
  if (!ensurePermission(['bi:dataset:delete', 'warehouse:dataset:manage'])) return;
  ElMessageBox.confirm(`确定删除数据集「${row.name}」吗？删除后不可恢复`, '删除数据集', { type: 'warning' })
    .then(async () => {
      deletingDatasetId.value = row.id;
      try {
        await deleteDataset(row.id);
        notifySuccess('删除成功');
        fetchDatasets();
      } catch (e) {
        console.error(e);
      } finally {
        deletingDatasetId.value = null;
      }
    })
    .catch(() => {});
}

// ── 创建/编辑数据集 ─────────────────────────────
const datasetDialogVisible = ref(false);
const isEditDs = ref(false);
const dsSubmitLoading = ref(false);
const dsFormRef = ref(null);
const route = useRoute();
const editingDsId = ref(null);
const datasourceList = ref([]);
const tableList = ref([]);
const tableOptionsLoading = ref(false);
const apiDefinitions = ref([]);
const dsTableName = ref('');
const dsSqlContent = ref('');
const dsApiIndex = ref(0);
const previewData = ref(null);
const previewSqlLoading = ref(false);

const dsForm = reactive({ name: '', groupId: null, datasourceId: null, type: 'db' });
const dsRules = {
  name: [{ required: true, message: '请输入数据集名称', trigger: 'blur' }],
  groupId: [{ required: true, message: '请选择分组', trigger: 'change' }],
  datasourceId: [{ required: true, message: '请选择数据源', trigger: 'change' }],
  type: [{ required: true, message: '请选择类型', trigger: 'change' }]
};

async function handleAddDataset() {
  if (!ensurePermission(['bi:dataset:add', 'warehouse:dataset:manage'])) return;
  isEditDs.value = false;
  previewData.value = null;
  // 加载数据源列表
  try {
    const res = await getDatasourcePage({ pageNum: 1, pageSize: 100 });
    datasourceList.value = res.data?.records || [];
  } catch (e) {
    console.error(e);
  }
  if (selectedGroupId.value) dsForm.groupId = selectedGroupId.value;
  datasetDialogVisible.value = true;
}

async function handleEditDataset(row) {
  if (!ensurePermission(['bi:dataset:edit', 'warehouse:dataset:manage'])) return;
  isEditDs.value = true;
  editingDsId.value = row.id;
  previewData.value = null;
  try {
    const res = await getDatasourcePage({ pageNum: 1, pageSize: 100 });
    datasourceList.value = res.data?.records || [];
  } catch (e) {
    console.error(e);
  }
  dsForm.name = row.name;
  dsForm.groupId = row.groupId;
  dsForm.datasourceId = row.datasourceId;
  dsForm.type = row.type;
  try {
    const info = JSON.parse(row.info || '{}');
    if (row.type === 'db') {
      dsTableName.value = info.table || '';
      dsParams.value = info.params || [];
      loadDbParamFieldOptions();
    } else if (row.type === 'sql') {
      dsSqlContent.value = info.sql || '';
      dsParams.value = info.params || [];
    } else if (row.type === 'api') dsApiIndex.value = info.apiDefinitionIndex || 0;
  } catch (e) {
    console.warn('数据集配置解析失败，按空配置继续编辑', row.id, e);
  }
  await handleDsChange(row.datasourceId);
  datasetDialogVisible.value = true;
}

async function handleDsChange(dsId) {
  tableList.value = [];
  apiDefinitions.value = [];
  if (!dsId) return;
  const ds = datasourceList.value.find(d => d.id === dsId);
  if (!ds) return;
  // ✅ 支持所有数据库类型（MySQL、Doris、PostgreSQL、OpenGauss）
  tableOptionsLoading.value = true;
  try {
    if (['mysql', 'doris', 'postgresql', 'opengauss'].includes(ds.type)) {
      const res = await getDatasourceTables(dsId);
      tableList.value = res.data || [];
    } else if (ds.type === 'api') {
      try {
        const config = JSON.parse(ds.configuration || '{}');
        apiDefinitions.value = config.apiDefinitions || [];
      } catch (e) {
        console.warn('数据源 API 定义解析失败，按空列表继续', ds.id, e);
      }
      const res = await getDatasourceTables(dsId);
      tableList.value = res.data || [];
    }
  } catch (e) {
    console.error(e);
  } finally {
    tableOptionsLoading.value = false;
  }
}

function handleTypeChange() {
  dsTableName.value = '';
  dsSqlContent.value = '';
  dsApiIndex.value = 0;
  previewData.value = null;
}

function handleTableSelect() {
  previewData.value = null;
  loadDbParamFieldOptions();
}

// ── 表数据集参数设置──
const dsParamFieldOptions = ref([]);
const fieldOptionsLoading = ref(false);
async function loadDbParamFieldOptions() {
  dsParamFieldOptions.value = [];
  if (!dsForm.datasourceId || !dsTableName.value) return;
  fieldOptionsLoading.value = true;
  try {
    const res = await getDatasourceTableFields(dsForm.datasourceId, dsTableName.value);
    dsParamFieldOptions.value = (res.data || []).map(f => f.originName || f.fieldName || f.name).filter(Boolean);
  } catch (e) {
    console.error(e);
  } finally {
    fieldOptionsLoading.value = false;
  }
}
function addDbParam() {
  dsParams.value.push({
    name: `参数${dsParams.value.length + 1}`,
    bindField: '',
    operator: '=',
    type: 'text',
    scope: 'global',
    source: 'fixed',
    fixedValue: '',
    systemKey: 'CURRENT_USER_ID'
  });
}

// ── SQL 参数设置──
const dsParams = ref([]);
function parseSqlParams() {
  const names = [...new Set([...(dsSqlContent.value || '').matchAll(/\$\{(\w+)\}/g)].map(m => m[1]))];
  if (!names.length) {
    dsParams.value = [];
    notifyInfo('SQL 中未发现 ${param} 占位符');
    return;
  }
  const old = Object.fromEntries(dsParams.value.map(p => [p.name, p]));
  dsParams.value = names.map(
    n =>
      old[n] || {
        name: n,
        type: 'text',
        scope: 'global',
        source: 'fixed',
        fixedValue: '',
        systemKey: 'CURRENT_USER_ID'
      }
  );
  notifySuccess(`已解析出 ${names.length} 个参数，请配置类型/作用域/值来源`);
}
// 仅编辑时生效参数的运行值收集（预览时填写）
const paramsPromptVisible = ref(false);
const paramsPromptItems = ref([]);
const paramsPromptValues = ref({});
const pendingPreview = ref(null);
function collectEditorParams(infoJson) {
  try {
    const info = typeof infoJson === 'string' ? JSON.parse(infoJson) : infoJson;
    return (info.params || []).filter(p => p.scope === 'editor');
  } catch {
    return [];
  }
}
function handlePreviewSql() {
  if (!dsForm.datasourceId || !dsSqlContent.value) {
    notifyWarning('请先选择数据源并输入 SQL');
    return;
  }
  const editors = dsParams.value.filter(p => p.scope === 'editor');
  if (editors.length) {
    paramsPromptItems.value = editors;
    paramsPromptValues.value = Object.fromEntries(editors.map(p => [p.name, '']));
    paramsPromptVisible.value = true;
    return;
  }
  doPreviewSql({});
}
async function doPreviewSql(runtimeParams) {
  previewSqlLoading.value = true;
  try {
    const res = await previewDataset({
      datasourceId: dsForm.datasourceId,
      type: 'sql',
      info: JSON.stringify({ sql: dsSqlContent.value, params: dsParams.value }),
      params: runtimeParams,
      limit: 20
    });
    previewData.value = res.data;
  } catch (e) {
    console.error(e);
  } finally {
    previewSqlLoading.value = false;
  }
}
function confirmParamsPrompt() {
  paramsPromptVisible.value = false;
  if (pendingPreview.value) {
    previewPageNum.value = pendingPreview.value.pageNum;
    previewPageSize.value = pendingPreview.value.pageSize;
    pendingPreview.value = null;
    loadPreviewPage();
  } else {
    doPreviewSql({ ...paramsPromptValues.value });
  }
}
// 列表预览：sql 类型且含仅编辑参数时先收集
function buildInfoJson() {
  if (dsForm.type === 'db') return JSON.stringify({ table: dsTableName.value, params: dsParams.value });
  if (dsForm.type === 'sql') return JSON.stringify({ sql: dsSqlContent.value, params: dsParams.value });
  if (dsForm.type === 'api') return JSON.stringify({ apiDefinitionIndex: dsApiIndex.value });
  return '{}';
}

async function handleSubmitDataset() {
  // 校验失败时 validate() 会 reject 字段错误对象，须在此消化，避免冒泡到全局错误页
  const valid = await dsFormRef.value.validate().catch(() => false);
  if (!valid) return;
  if (dsForm.type === 'db' && !dsTableName.value) {
    notifyWarning('请选择数据表');
    return;
  }
  if (dsForm.type === 'sql' && !dsSqlContent.value) {
    notifyWarning('请输入 SQL');
    return;
  }
  if (dsForm.type === 'api' && !(apiDefinitions.value || []).length) {
    notifyWarning('当前数据源未加载到任何 API 定义，请先确认数据源配置');
    return;
  }
  dsSubmitLoading.value = true;
  try {
    const data = {
      name: dsForm.name,
      groupId: dsForm.groupId,
      datasourceId: dsForm.datasourceId,
      type: dsForm.type,
      info: buildInfoJson()
    };
    if (isEditDs.value) {
      await updateDataset(editingDsId.value, data);
      notifySuccess('更新成功');
    } else {
      await createDataset(data);
      notifySuccess('创建成功，字段已自动提取');
    }
    datasetDialogVisible.value = false;
    fetchDatasets();
  } catch (e) {
    console.error(e);
  } finally {
    dsSubmitLoading.value = false;
  }
}

function resetDatasetForm() {
  dsForm.name = '';
  dsForm.groupId = null;
  dsForm.datasourceId = null;
  dsForm.type = 'db';
  dsTableName.value = '';
  dsSqlContent.value = '';
  dsApiIndex.value = 0;
  previewData.value = null;
  tableList.value = [];
  apiDefinitions.value = [];
  dsFormRef.value?.resetFields();
  dsParams.value = [];
}

// ── 字段管理 ────────────────────────────────────
const fieldsDrawerVisible = ref(false);
const fieldsLoading = ref(false);
const fieldsSaving = ref(false);
const fieldsData = ref([]);
const currentDsName = ref('');
const fieldRoleSaving = ref(false);
const fieldRoleBaseline = ref({});
// 语义角色取值与后端 SemanticRole 枚举一一对应；空值表示未声明，由后端推断
const semanticRoleOptions = [
  { value: 'PERSON_NAME', label: '人员名称' },
  { value: 'PERSON_ID', label: '人员标识' },
  { value: 'URI', label: '访问路径' },
  { value: 'MODULE', label: '业务模块' },
  { value: 'TIME', label: '时间轴' },
  { value: 'METRIC', label: '可聚合指标' },
  { value: 'DIMENSION', label: '普通维度' },
  { value: 'ENUM', label: '枚举值' }
];

/**
 * 装载字段列表并记录「已声明角色」基线。
 * 下拉框只显示显式声明值：推断角色只体现在来源标签里，避免未编辑的字段被误提交成声明。
 */
function setFieldsData(list) {
  const rows = Array.isArray(list) ? list : [];
  const baseline = {};
  rows.forEach(f => {
    f.declaredRole = f.roleSource === 'DECLARED' ? f.semanticRole || '' : '';
    baseline[f.id] = f.declaredRole;
  });
  fieldRoleBaseline.value = baseline;
  fieldsData.value = rows;
}

async function reloadFields(tableId) {
  fieldsLoading.value = true;
  try {
    const res = await getDatasetFields(tableId);
    setFieldsData(res.data || []);
  } finally {
    fieldsLoading.value = false;
  }
}

/** 只提交发生变化的物理字段；空角色表示清除声明，回落到推断 */
async function handleSaveFieldRoles() {
  if (!ensurePermission('bi:dataset:edit')) return;
  const roles = [];
  fieldsData.value.forEach(f => {
    if (f.extField === 1) return;
    const next = f.declaredRole || '';
    if (next === (fieldRoleBaseline.value[f.id] || '')) return;
    roles.push({ fieldName: f.originName, semanticRole: next || null });
  });
  if (!roles.length) {
    if (window.$message) window.$message.info('语义角色没有变化');
    return;
  }
  fieldRoleSaving.value = true;
  try {
    await declareDatasetFieldSemanticRoles({ tableId: currentDsId.value, roles });
    await reloadFields(currentDsId.value);
    notifySuccess('语义角色已保存');
  } catch (e) {
    console.error('保存语义角色失败:', e);
    notifyError('语义角色保存失败：' + (e?.message || '请稍后重试'));
  } finally {
    fieldRoleSaving.value = false;
  }
}

// ===== 计算字段 =====
const calcDialogVisible = ref(false);
const calcSaving = ref(false);
const calcValidating = ref(false);
const calcValidateMsg = ref('');
const calcValidateOk = ref(false);
const currentDsDatasourceType = ref('');
const calcFunctions = computed(() => filterCalcFunctions(currentDsDatasourceType.value));
const calcFnSearch = ref('');
const calcFunctionsFiltered = computed(() => {
  const k = calcFnSearch.value.trim().toUpperCase();
  const pool = calcFunctions.value;
  if (!k) return pool;
  return pool.filter(f => f.expr.toUpperCase().includes(k) || (f.desc || '').includes(calcFnSearch.value.trim()));
});
const calcForm = ref({ id: null, tableId: null, name: '', groupType: 'd', deType: 0, expression: '' });

function insertCalcExpr(text) {
  calcForm.value.expression =
    (calcForm.value.expression || '') +
    (calcForm.value.expression && !calcForm.value.expression.endsWith(' ') ? ' ' : '') +
    text +
    ' ';
}

function handleAddCalcField() {
  if (!ensurePermission('bi:dataset:edit')) return;
  calcForm.value = { id: null, tableId: currentDsId.value, name: '', groupType: 'd', deType: 0, expression: '' };
  calcValidateMsg.value = '';
  calcDialogVisible.value = true;
}

async function handleValidateCalc() {
  if (!calcForm.value.expression || !calcForm.value.expression.trim()) {
    calcValidateMsg.value = '表达式不能为空';
    calcValidateOk.value = false;
    return;
  }
  calcValidating.value = true;
  try {
    const res = await validateCalcField({ ...calcForm.value, expression: calcForm.value.expression.trim() });
    const d = res.data || {};
    calcValidateOk.value = !!d.success;
    calcValidateMsg.value = d.success ? '试算通过，示例值: ' + (d.sample ?? 'NULL') : d.message || '表达式执行失败';
  } catch (e) {
    calcValidateOk.value = false;
    calcValidateMsg.value = e?.message || '试算失败';
  } finally {
    calcValidating.value = false;
  }
}

async function handleSaveCalcField() {
  if (!ensurePermission('bi:dataset:edit')) return;
  if (!calcForm.value.name || !calcForm.value.name.trim()) {
    if (window.$message) window.$message.warning('请输入字段名称');
    return;
  }
  calcSaving.value = true;
  try {
    await saveCalcField({ ...calcForm.value, expression: calcForm.value.expression.trim() });
    calcDialogVisible.value = false;
    fieldsLoading.value = true;
    try {
      const res = await getDatasetFields(currentDsId.value);
      setFieldsData(res.data || []);
    } finally {
      fieldsLoading.value = false;
    }
  } catch (e) {
    console.error('保存计算字段失败:', e);
    notifyError('计算字段保存失败：' + (e?.message || '请检查表达式'));
  } finally {
    calcSaving.value = false;
  }
}
const currentDsId = ref(null);

async function handleShowFields(row) {
  currentDsName.value = row.name;
  currentDsId.value = row.id;
  currentDsDatasourceType.value = '';
  if (row.datasourceId) {
    getDatasourceById(row.datasourceId)
      .then(res => {
        currentDsDatasourceType.value = res.data?.type || '';
      })
      .catch(e => console.error('加载数据源类型失败:', e));
  }
  fieldsDrawerVisible.value = true;
  fieldsLoading.value = true;
  try {
    const res = await getDatasetFields(row.id);
    setFieldsData(res.data || []);
  } catch (e) {
    console.error(e);
  } finally {
    fieldsLoading.value = false;
  }
}

function toggleGroupType(row) {
  row.groupType = row.groupType === 'd' ? 'q' : 'd';
}

async function handleSaveFields() {
  if (!ensurePermission('bi:dataset:edit')) return;
  fieldsSaving.value = true;
  try {
    const fields = fieldsData.value.map(f => ({
      id: f.id,
      name: f.name,
      groupType: f.groupType,
      deType: f.deType,
      checked: f.checked,
      fieldLength: f.fieldLength ?? null,
      isPrimary: f.isPrimary ?? 0
    }));
    await batchEditDatasetFields({ fields });
    notifySuccess('保存成功');
  } catch (e) {
    console.error(e);
  } finally {
    fieldsSaving.value = false;
  }
}

// ── 数据预览 ────────────────────────────────────
const previewDialogVisible = ref(false);
const previewDialogData = ref(null);
const previewCurrentRow = ref(null);
const previewPageNum = ref(1);
const previewPageSize = ref(100);
const previewLoading = ref(false);
const previewExporting = ref(false);
const previewDisplayNames = ref({});

const apiDialogVisible = ref(false);
const apiDialogRow = ref(null);
const apiRecord = ref(null);
const apiPublishing = ref(false);
const apiDialogLoading = ref(false);
const apiForm = ref({ name: '', description: '' });

// token 恒为空），原实现读 apiRecord.token 导致"调用地址"永久缺 token，复制后调用必报 401 访问令牌无效
const apiPlaintextToken = computed(() => apiRecord.value?.plaintextToken || '');

const apiCallUrl = computed(() => {
  if (!apiRecord.value?.apiCode || !apiPlaintextToken.value) return '';
  const u = new URL(window.location.origin);
  u.port = u.port === '3000' || u.port === '30000' ? '8080' : u.port || '8080';
  const base = u.origin;
  return `${base}/api/warehouse/publish-api/open?code=${apiRecord.value.apiCode}&token=${apiPlaintextToken.value}`;
});

const openApiDialog = async row => {
  if (!ensurePermission('warehouse:api:manage')) return;
  apiDialogRow.value = row;
  apiRecord.value = null;
  apiForm.value = { name: `${row.name}-接口`, description: '' };
  apiDialogVisible.value = true;
  apiDialogLoading.value = true;
  try {
    const res = await getPublishedApiByDataset(row.id);
    apiRecord.value = res.data || null;
  } catch (e) {
    console.error(e);
  } finally {
    apiDialogLoading.value = false;
  }
};

const handlePublishApi = async () => {
  if (!ensurePermission('warehouse:api:manage')) return;
  if (!apiForm.value.name?.trim()) {
    notifyWarning('请输入接口名称');
    return;
  }
  apiPublishing.value = true;
  try {
    const res = await publishDatasetApi({
      datasetId: apiDialogRow.value.id,
      name: apiForm.value.name.trim(),
      description: apiForm.value.description || null,
      status: 1
    });
    apiRecord.value = res.data;
    notifySuccess('接口已发布');
  } catch (e) {
    console.error(e);
  } finally {
    apiPublishing.value = false;
  }
};

// PRG-08 启停进行中开关自带 loading+禁用，防连点
const apiStatusUpdating = ref(false);

const toggleApiStatus = async () => {
  if (!ensurePermission('warehouse:api:manage')) return;
  if (apiStatusUpdating.value) return;
  const next = apiRecord.value.status === 1 ? 0 : 1;
  apiStatusUpdating.value = true;
  try {
    const res = await updatePublishedApi(apiRecord.value.id, { status: next });
    // 启停响应是脱敏实体（plaintextToken 为空），显式保留本次会话里尚未用掉的一次性令牌
    apiRecord.value = { ...apiRecord.value, ...res.data, plaintextToken: apiRecord.value.plaintextToken };
    notifySuccess(next === 1 ? '接口已启用' : '接口已停用');
  } catch (e) {
    console.error(e);
  } finally {
    apiStatusUpdating.value = false;
  }
};

// PRG-08 刷新进行中按钮自带转圈（confirm 关闭后置位）
const refreshingToken = ref(false);

const handleRefreshToken = async () => {
  if (!ensurePermission('warehouse:api:manage')) return;
  try {
    await ElMessageBox.confirm('刷新后原 token 立即失效，已接入的外部系统需更新 token。是否继续？', '刷新 Token', {
      type: 'warning'
    });
    refreshingToken.value = true;
    const res = await refreshApiToken(apiRecord.value.id);
    apiRecord.value = res.data;
    notifySuccess('Token 已刷新');
  } catch (e) {
    if (e !== 'cancel') console.error(e);
  } finally {
    refreshingToken.value = false;
  }
};

// PRG-08 删除进行中按钮自带转圈（confirm 关闭后置位）
const deletingApi = ref(false);

const handleDeleteApi = async () => {
  if (!ensurePermission('warehouse:api:manage')) return;
  try {
    await ElMessageBox.confirm('删除后外部系统将无法再访问该接口。是否继续？', '删除接口', { type: 'warning' });
    deletingApi.value = true;
    await deletePublishedApi(apiRecord.value.id);
    apiRecord.value = null;
    notifySuccess('接口已删除');
  } catch (e) {
    if (e !== 'cancel') console.error(e);
  } finally {
    deletingApi.value = false;
  }
};

const copyApiUrl = async () => {
  try {
    await copyText(apiCallUrl.value);
    notifySuccess('调用地址已复制');
  } catch {
    notifyWarning('复制失败，请手动选择复制');
  }
};

const previewActiveTab = ref('data');
const DETYPE_LABELS = { 0: '文本', 1: '时间', 2: '整数', 3: '浮点', 4: '布尔', 5: '地理位置', 6: '二进制' };
// 字符串形态枚举映射（原嵌套三元提取为映射表，Sonar S3358）
const STR_DETYPE_LABELS = { 0: '文本', 1: '时间', 2: '整数', 3: '浮点' };
const deTypeLabel = v => {
  const known = DETYPE_LABELS[v] ?? STR_DETYPE_LABELS[String(v)];
  return known || String(v ?? '-');
};

const previewStructureFields = ref([]);

async function handlePreview(row) {
  previewCurrentRow.value = row;
  previewPageNum.value = 1;
  previewPageSize.value = 100;
  previewDisplayNames.value = {};
  previewDialogVisible.value = true;
  previewActiveTab.value = 'data';
  previewLoading.value = true;
  try {
    const fieldsRes = await getDatasetFields(row.id);
    previewStructureFields.value = fieldsRes.data || [];
    previewDisplayNames.value = Object.fromEntries((fieldsRes.data || []).map(f => [f.originName || f.name, f.name]));
  } catch (e) {
    console.error('加载数据集字段显示名失败:', e);
  }
  await loadPreviewPage();
}

async function loadPreviewPage() {
  const row = previewCurrentRow.value;
  if (!row) return;
  // SQL 类型数据集：含仅编辑时生效参数时先弹参数输入
  const editors = collectEditorParams(row.info);
  if ((row.type === 'sql' || row.type === 'db') && editors.length) {
    paramsPromptItems.value = editors;
    const prev = paramsPromptValues.value || {};
    paramsPromptValues.value = Object.fromEntries(editors.map(p => [p.name, prev[p.name] || '']));
    pendingPreview.value = { pageNum: previewPageNum.value, pageSize: previewPageSize.value };
    paramsPromptVisible.value = true;
    previewLoading.value = false;
    return;
  }
  previewLoading.value = true;
  try {
    const res = await previewDataset({
      datasourceId: row.datasourceId,
      type: row.type,
      info: row.info,
      dorisTable: row.dorisTable,
      // 传数据集表 ID：后端按字段元数据构建显式列（含计算字段内联表达式）并回填表头显示名
      tableId: row.id,
      params: (row.type === 'sql' || row.type === 'db' ? paramsPromptValues.value : undefined) || undefined,
      pageNum: previewPageNum.value,
      pageSize: previewPageSize.value
    });
    const data = res.data;
    if (data?.fields) {
      data.fields = data.fields.map(f => ({
        ...f,
        comment: f.comment || previewDisplayNames.value[f.name] || f.name
      }));
    }
    previewDialogData.value = data;
  } catch (e) {
    console.error(e);
  } finally {
    previewLoading.value = false;
  }
}

async function handleExportPreviewExcel() {
  const row = previewCurrentRow.value;
  if (!row || previewExporting.value) return;
  previewExporting.value = true;
  try {
    const blob = await exportDatasetPreviewExcel({
      datasourceId: row.datasourceId,
      type: row.type,
      info: row.info,
      dorisTable: row.dorisTable,
      tableId: row.id,
      params: (row.type === 'sql' || row.type === 'db' ? paramsPromptValues.value : undefined) || undefined
    });
    if (blob.type?.includes('application/json')) {
      const result = JSON.parse(await blob.text());
      throw new Error(result.message || '导出失败');
    }
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    const safeName = (row.name || '数据集').replace(/[\\/:*?"<>|]/g, '_');
    link.download = `${safeName}_数据预览.xlsx`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    notifySuccess(`已导出 ${previewDialogData.value?.total || 0} 条记录`);
  } catch (e) {
    console.error('导出数据集预览 Excel 失败:', e);
    notifyError(e?.message || '导出 Excel 失败');
  } finally {
    previewExporting.value = false;
  }
}

function handlePreviewPageChange(page) {
  previewPageNum.value = page;
  loadPreviewPage();
}

function handlePreviewSizeChange(size) {
  previewPageSize.value = size;
  previewPageNum.value = 1;
  loadPreviewPage();
}

function handleShowDetail(row) {
  handleShowFields(row);
}

// ── AI 数据智能 ──────────────────────────────────
const aiDrawerVisible = ref(false);
const aiActiveTab = ref('digest');
const aiCurrentDsName = ref('');
const aiCurrentDsId = ref(null);

// Digest
const aiDigest = reactive({
  datasetId: null,
  summary: '',
  rowCountEstimate: 0,
  timeRange: '',
  updateFrequency: '',
  dataDomain: ''
});
const aiDigestSaving = ref(false);
const aiDigestLoading = ref(false);

// Schema (Field Meta)
const aiFieldMetas = ref([]);
const aiSchemaLoading = ref(false);
/** 「从字段定义生成」按钮独立 loading（与表格 v-loading 分离） */
const aiInitMetaLoading = ref(false);
const aiSchemaSaving = ref(false);

// Recommend
const aiRecommend = reactive({
  datasetId: null,
  recommendedFilters: '',
  recommendedDimensions: '',
  recommendedMetrics: '',
  recommendedTimeField: '',
  sampleQueries: ''
});
const aiRecommendSaving = ref(false);
const aiRecommendLoading = ref(false);

async function handleShowAi(row) {
  if (!ensurePermission('bi:ai:intelligence')) return;
  aiCurrentDsName.value = row.name;
  aiCurrentDsId.value = row.id;
  aiActiveTab.value = 'digest';
  aiDrawerVisible.value = true;
  // 加载 digest
  aiDigestLoading.value = true;
  try {
    const res = await getDatasetDigest(row.id);
    const d = res.data;
    if (d) {
      aiDigest.datasetId = d.datasetId;
      aiDigest.summary = d.summary || '';
      aiDigest.rowCountEstimate = d.rowCountEstimate || 0;
      aiDigest.timeRange = d.timeRange || '';
      aiDigest.updateFrequency = d.updateFrequency || '';
      aiDigest.dataDomain = d.dataDomain || '';
    } else {
      aiDigest.datasetId = row.id;
      aiDigest.summary = '';
      aiDigest.rowCountEstimate = 0;
      aiDigest.timeRange = '';
      aiDigest.updateFrequency = '';
      aiDigest.dataDomain = '';
    }
  } catch (e) {
    console.error(e);
  } finally {
    aiDigestLoading.value = false;
  }
  // 加载 field meta
  aiSchemaLoading.value = true;
  try {
    const res = await getDatasetSchemaMeta(row.id);
    aiFieldMetas.value = res.data || [];
  } catch (e) {
    console.error(e);
  } finally {
    aiSchemaLoading.value = false;
  }
  // 加载 recommend
  aiRecommendLoading.value = true;
  try {
    const res = await getDatasetRecommend(row.id);
    const r = res.data;
    if (r) {
      aiRecommend.datasetId = r.datasetId;
      aiRecommend.recommendedFilters = formatJsonField(r.recommendedFilters);
      aiRecommend.recommendedDimensions = formatJsonField(r.recommendedDimensions);
      aiRecommend.recommendedMetrics = formatJsonField(r.recommendedMetrics);
      aiRecommend.recommendedTimeField = r.recommendedTimeField || '';
      aiRecommend.sampleQueries = formatJsonField(r.sampleQueries);
    } else {
      aiRecommend.datasetId = row.id;
      aiRecommend.recommendedFilters = '';
      aiRecommend.recommendedDimensions = '';
      aiRecommend.recommendedMetrics = '';
      aiRecommend.recommendedTimeField = '';
      aiRecommend.sampleQueries = '';
    }
  } catch (e) {
    console.error(e);
  } finally {
    aiRecommendLoading.value = false;
  }
}

// 将 JSON 数组字符串格式化为易读格式（每行一项）
function formatJsonField(val) {
  if (!val) return '';
  try {
    const parsed = JSON.parse(val);
    if (Array.isArray(parsed)) {
      return parsed.map(item => (typeof item === 'object' ? JSON.stringify(item) : String(item))).join('\n');
    }
    return val;
  } catch {
    return val;
  }
}

// 将 textarea 的多行文本还原为 JSON 数组字符串
function toJsonString(val) {
  if (!val || !val.trim()) return '';
  const lines = val
    .split('\n')
    .map(l => l.trim())
    .filter(Boolean);
  try {
    // 尝试解析为 JSON（如果已经是合法 JSON 就直接返回）
    JSON.parse(val);
    return val;
  } catch {
    // 多行文本 → JSON 数组
    return JSON.stringify(lines);
  }
}

async function handleSaveDigest() {
  aiDigestSaving.value = true;
  try {
    await saveDatasetDigest({ ...aiDigest });
    notifySuccess('摘要保存成功');
  } catch (e) {
    console.error(e);
  } finally {
    aiDigestSaving.value = false;
  }
}

async function handleInitFieldMetas() {
  // 独立 loading：与 aiSchemaLoading（AI 面板表格 v-loading）分离，避免生成元数据时表格整块转圈语义混淆（OCR low）
  aiInitMetaLoading.value = true;
  try {
    const res = await getDatasetFields(aiCurrentDsId.value);
    const fields = res.data || [];
    // 保留已有元数据，只为新字段补充
    // 字段唯一标识使用 originName（SQL 原始列名），name 存的是中文显示名
    const existing = new Map(aiFieldMetas.value.map(m => [m.fieldName, m]));
    aiFieldMetas.value = fields.map(f => {
      const key = f.originName || f.name;
      if (existing.has(key)) return existing.get(key);
      return {
        datasetId: aiCurrentDsId.value,
        fieldName: key,
        displayName: f.name || f.originName,
        alias: '',
        enumValues: '',
        isSensitive: 0,
        isIndexed: 0,
        description: ''
      };
    });
    notifySuccess(`已从字段定义生成 ${aiFieldMetas.value.length} 条元数据`);
  } catch (e) {
    console.error(e);
  } finally {
    aiInitMetaLoading.value = false;
  }
}

async function handleSaveSchema() {
  aiSchemaSaving.value = true;
  try {
    await saveDatasetSchemaMeta(aiFieldMetas.value);
    notifySuccess('字段元数据保存成功');
  } catch (e) {
    console.error(e);
  } finally {
    aiSchemaSaving.value = false;
  }
}

async function handleSaveRecommend() {
  aiRecommendSaving.value = true;
  try {
    await saveDatasetRecommend({
      datasetId: aiRecommend.datasetId,
      recommendedFilters: toJsonString(aiRecommend.recommendedFilters),
      recommendedDimensions: toJsonString(aiRecommend.recommendedDimensions),
      recommendedMetrics: toJsonString(aiRecommend.recommendedMetrics),
      recommendedTimeField: aiRecommend.recommendedTimeField || '',
      sampleQueries: toJsonString(aiRecommend.sampleQueries)
    });
    notifySuccess('推荐配置保存成功');
  } catch (e) {
    console.error(e);
  } finally {
    aiRecommendSaving.value = false;
  }
}

// ── AI 配置生成 ──────────────────────────────────
const generateConfigDialogVisible = ref(false);
const generateConfigLoading = ref(false);
const auxiliaryText = ref('');

function showGenerateConfigDialog() {
  auxiliaryText.value = '';
  generateConfigDialogVisible.value = true;
}

async function handleGenerateConfig() {
  generateConfigLoading.value = true;
  try {
    const res = await generateAiConfig({
      datasetId: aiCurrentDsId.value,
      auxiliaryText: auxiliaryText.value
    });
    const data = res.data;

    // 填充摘要
    if (data.digest) {
      aiDigest.summary = data.digest.summary || '';
      aiDigest.rowCountEstimate = data.digest.rowCountEstimate || 0;
      aiDigest.timeRange = data.digest.timeRange || '';
      aiDigest.updateFrequency = data.digest.updateFrequency || '';
      aiDigest.dataDomain = data.digest.dataDomain || '';
    }

    // 填充字段元数据
    if (data.fieldMetas && Array.isArray(data.fieldMetas)) {
      aiFieldMetas.value = data.fieldMetas;
    }

    // 填充推荐配置
    if (data.recommend) {
      aiRecommend.recommendedFilters = formatJsonField(data.recommend.recommendedFilters);
      aiRecommend.recommendedDimensions = formatJsonField(data.recommend.recommendedDimensions);
      aiRecommend.recommendedMetrics = formatJsonField(data.recommend.recommendedMetrics);
      aiRecommend.recommendedTimeField = data.recommend.recommendedTimeField || '';
      aiRecommend.sampleQueries = formatJsonField(data.recommend.sampleQueries);
    }

    notifySuccess('AI 配置生成成功，已自动填充');
    generateConfigDialogVisible.value = false;

    // 自动保存
    await handleSaveDigest();
    await handleSaveSchema();
    await handleSaveRecommend();
    notifySuccess('配置已自动保存');
  } catch (e) {
    console.error(e);
    notifyError('AI 配置生成失败: ' + (e.message || '未知错误'));
  } finally {
    generateConfigLoading.value = false;
  }
}

// ── 初始化 ──────────────────────────────────────
onMounted(() => {
  loadGroupTree();
  fetchDatasets();
  loadMaterializedConfigs();
  // 来自数据源浏览表的"新建数据集"直达：预填数据源与表
  if (route.query.datasourceId && route.query.table) {
    handleAddDataset().then(() => {
      dsForm.datasourceId = route.query.datasourceId;
      dsForm.type = 'db';
      dsTableName.value = String(route.query.table);
      loadDbParamFieldOptions();
      notifySuccess(`已预选数据表「${route.query.table}」，请完善数据集名称与分组`);
    });
  }
});

let _autoFilterTimer = null;
watch(() => searchForm.keyword, () => {
  if (_autoFilterTimer) clearTimeout(_autoFilterTimer);
  _autoFilterTimer = setTimeout(() => handleSearch(), 300);
});
</script>

<style scoped>
.dataset-container {
  display: flex;
  gap: 16px;
  padding: 20px;
  height: calc(100vh - 100px);
}
.left-panel {
  width: 240px;
  flex-shrink: 0;
  background: var(--ai-bg-card);
  border: 1px solid var(--ai-border-card);
  border-radius: 12px;
  overflow-y: auto;
}
.panel-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 16px;
  border-bottom: 1px solid var(--ai-border-card);
}
.panel-title {
  font-weight: 600;
  font-size: 14px;
}
.right-panel {
  flex: 1;
  min-width: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.right-panel > .el-card {
  min-width: 0;
}
/* 名称列：用普通文本模拟链接，避免 el-link 的 flex 居中在超长文本时从两侧裁切 */
.dataset-name-text {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-color-primary);
  cursor: pointer;
}
.dataset-name-text:hover {
  text-decoration: underline;
}
.tree-node {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
  padding-right: 8px;
}
.node-label {
  font-size: 13px;
}
.node-actions {
  display: none;
  gap: 4px;
}
.tree-node:hover .node-actions {
  display: flex;
}
.action-icon {
  cursor: pointer;
  font-size: 14px;
  color: var(--ai-text-secondary);
}
.action-icon:hover {
  color: var(--ai-color-primary);
}
.action-icon.danger:hover {
  color: var(--el-color-danger);
}
/* PRG-08 分组删除进行中：同节点操作图标禁点，删除图标保持可见转圈（node-actions 默认 display:none，忙碌态强制展示） */
.tree-node.node-busy .node-actions {
  display: flex;
}
.tree-node.node-busy .action-icon {
  pointer-events: none;
  opacity: 0.55;
}
.tree-node.node-busy .action-icon.is-loading {
  opacity: 1;
  color: var(--ai-color-primary);
}

.api-token-hint {
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-color-warning);
}
</style>
