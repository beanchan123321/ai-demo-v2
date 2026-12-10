<template>
  <div class="role-group-list-container tm-page">
    <!-- Search Bar -->
    <el-card class="search-card tm-card" shadow="never">
      <el-form @submit.prevent :model="searchForm" inline class="filter-bar filter-bar--form">
        <el-form-item label="关键字">
          <el-input
            v-model="searchForm.keyword"
            placeholder="请输入角色组名称/编码"
            clearable
            style="width: 220px"
            @keyup.enter="handleSearch"
          />
        </el-form-item>
        <el-form-item label="所属单位">
          <el-tree-select
            v-model="searchForm.deptId"
            :data="deptTreeData"
            :props="{ label: 'name', value: 'id', children: 'children' }"
            placeholder="请选择单位"
            clearable
            check-strictly
            style="width: 200px"
          />
        </el-form-item>
      </el-form>
    </el-card>

    <!-- Action Bar + Table -->
    <el-card shadow="never" class="tm-card">
      <div class="action-bar">
        <el-button type="primary" @click="handleAdd" v-if="hasPermission('role-group:add')">
          <el-icon><Plus /></el-icon>新建
        </el-button>
        <el-button
          type="danger"
          @click="handleBatchDelete"
          :disabled="!selectedIds.length"
          :loading="batchDeleting"
          v-if="hasPermission('role-group:delete')"
        >
          <el-icon><Delete /></el-icon>删除
        </el-button>
      </div>

      <div v-if="loading" class="ai-topbar-progress" />
      <AiMobileCardList
        v-if="isMobile"
        :data="tableData"
        :loading="loading"
        selectable
        title-prop="groupName"
        :status-prop="row => ({ label: row.status === 1 ? '正常' : '禁用', type: row.status === 1 ? 'success' : 'danger' })"
        :fields="[
          { label: '角色组编码', prop: 'groupCode' },
          { label: '所属单位', formatter: row => getDeptName(row.deptId) },
          { label: '描述', prop: 'description' },
          { label: '排序', prop: 'sortOrder' }
        ]"
        :row-actions="getRowActions"
        :page-num="pageNum"
        :page-size="pageSize"
        :total="total"
        @selection-change="handleSelectionChange"
        @update:page-num="val => { pageNum = val; fetchData(); }"
      />
      <el-table
        v-else
        :data="tableData"
        row-key="id"
        class="tm-table ai-table"
        :class="{ 'ai-table-refreshing': loading }"
        @selection-change="handleSelectionChange"
      >
        <el-table-column type="selection" width="50" align="center" />
        <el-table-column prop="groupName" label="角色组名称" min-width="140" />
        <el-table-column prop="groupCode" label="角色组编码" min-width="130" />
        <el-table-column prop="deptId" label="所属单位" min-width="120">
          <template #default="{ row }">
            <span>{{ getDeptName(row.deptId) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="description" label="描述" min-width="160" show-overflow-tooltip />
        <el-table-column prop="sortOrder" label="排序" width="80" align="center" />
        <el-table-column prop="status" label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.status === 1" type="success">正常</el-tag>
            <el-tag v-else type="danger">禁用</el-tag>
          </template>
        </el-table-column>
        <el-table-column
          prop="createTime"
          label="创建时间"
          min-width="170"
          :formatter="row => formatDateTime(row.createTime)"
        />
        
        
        <el-table-column label="操作" :width="actionColumnWidth" align="center" fixed="right" class-name="tm-op-cell">
          <template #default="{ row }">
            <AiTableActions :actions="getRowActions(row)" />
          </template>
        </el-table-column>
      </el-table>

      <!-- Pagination -->
      <div v-if="!isMobile" class="pagination-wrapper tm-pagination">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="total"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="
            pageNum = 1;
            fetchData();
          "
          @current-change="fetchData"
        />
      </div>
    </el-card>

    <!-- New / Edit Dialog -->
    <el-drawer v-model="formDialogVisible" :title="formDialogTitle" size="min(92vw, 560px)" destroy-on-close @closed="resetForm" class="ai-drawer">
      <el-form @submit.prevent ref="formRef" :model="formData" :rules="formRules" label-width="90px">
        <el-form-item label="组名称" prop="groupName">
          <el-input v-model="formData.groupName" placeholder="请输入角色组名称" />
        </el-form-item>
        <el-form-item label="组编码" prop="groupCode">
          <el-input v-model="formData.groupCode" placeholder="请输入角色组编码" maxlength="50" />
        </el-form-item>
        <el-form-item label="所属单位" prop="deptId">
          <el-tree-select
            v-model="formData.deptId"
            :data="deptTreeData"
            :props="{ label: 'name', value: 'id', children: 'children' }"
            placeholder="请选择所属单位（空=通用）"
            clearable
            check-strictly
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="组内角色" prop="roleIds">
          <el-select v-model="formData.roleIds" multiple filterable placeholder="请选择组内角色" style="width: 100%">
            <el-option
              v-for="role in roleList"
              :key="role.id"
              :label="`${role.roleName}（${getDeptName(role.deptId)}）`"
              :value="role.id"
            />
          </el-select>
        </el-form-item>
        
        
        
        <el-form-item v-if="permPreviewTree.length || permTreeLoading" label="功能权限预览">
          <div class="perm-preview-box" v-loading="permTreeLoading">
            <div class="perm-preview-tip">所选角色的功能权限合集（只读，随上方角色选择实时刷新）</div>
            <el-tree
              :data="permPreviewTree"
              :props="{ label: 'menuName', children: 'children' }"
              default-expand-all
              :expand-on-click-node="false"
            />
          </div>
        </el-form-item>
        <el-form-item label="描述" prop="description">
          <el-input
            v-model="formData.description"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="请输入描述"
          />
        </el-form-item>
        <el-form-item label="排序" prop="sortOrder">
          <el-input-number v-model="formData.sortOrder" :min="0" controls-position="right" />
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="formData.status">
            <el-radio :value="1">正常</el-radio>
            <el-radio :value="0">禁用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formDialogVisible = false">取 消</el-button>
        <el-button type="primary" :loading="formSubmitting" @click="handleSubmit">确定</el-button>
      </template>
    </el-drawer>

    <!-- View Dialog -->
    
    <el-drawer v-model="detailVisible" title="角色组详情" size="min(92vw, 680px)" destroy-on-close class="ai-drawer">
      <el-descriptions v-loading="detailLoading" :column="2" border size="small">
        <el-descriptions-item label="角色组名称">{{ detailData?.groupName }}</el-descriptions-item>
        <el-descriptions-item label="角色组编码">{{ detailData?.groupCode || '—' }}</el-descriptions-item>
        <el-descriptions-item label="所属单位">{{ detailData?.deptName || '通用' }}</el-descriptions-item>
        <el-descriptions-item label="排序">{{ detailData?.sortOrder ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="detailData?.status === 1 ? 'success' : 'danger'" size="small">
            {{ detailData?.status === 1 ? '正常' : '禁用' }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="创建时间">{{
          formatDateTime(detailData?.createTime) || '—'
        }}</el-descriptions-item>
        <el-descriptions-item label="关联用户数">{{ detailData?.userCount ?? 0 }}</el-descriptions-item>
        <el-descriptions-item label="组内角色数">{{ detailData?.roles?.length ?? 0 }}</el-descriptions-item>
        <el-descriptions-item label="描述" :span="2">{{ detailData?.description || '—' }}</el-descriptions-item>
      </el-descriptions>

      <div class="detail-section-title">组内角色（用户登录时加载以下全部角色的权限）</div>
      <el-table :data="detailData?.roles || []" border stripe size="small" max-height="280">
        <el-table-column type="index" label="#" width="50" align="center" />
        <el-table-column prop="roleName" label="角色名称" min-width="130" />
        <el-table-column prop="roleCode" label="角色编码" min-width="130" />
        <el-table-column prop="deptName" label="所属单位" min-width="120">
          <template #default="{ row }">
            <span>{{ row.deptName || '通用' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.status === 1" type="success" size="small">正常</el-tag>
            <el-tag v-else type="danger" size="small">禁用</el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    
    <el-drawer
      v-model="homePanelVisible"
      :title="`首页驾驶舱 - ${homePanelGroup?.groupName || ''}`" size="min(92vw, 560px)"
      destroy-on-close
     class="ai-drawer">
      <el-form @submit.prevent label-width="100px">
        <el-form-item label="当前绑定">
          <span v-if="homePanelBinding">{{ homePanelBinding.panelName || homePanelBinding.panelId }}</span>
          <el-tag v-else type="info" size="small">未设置（回退全局/默认首页）</el-tag>
        </el-form-item>
        <el-form-item label="选择大屏" required>
          <el-select v-model="homePanelPanelId" filterable placeholder="请选择已发布的大屏" style="width: 100%">
            <el-option v-for="p in publishedPanels" :key="p.id" :label="p.name" :value="String(p.id)" />
          </el-select>
          <div style="margin-top: 4px; color: var(--ai-text-secondary); font-size: 12px">
            仅列出已发布大屏；组内用户若无权查看该大屏将回退上级首页
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button v-if="homePanelBinding" type="danger" plain :loading="homePanelSaving" @click="clearGroupHomePanel"
          >解除绑定</el-button>
        <el-button @click="homePanelVisible = false">取消</el-button>
        <el-button type="primary" :loading="homePanelSaving" @click="saveGroupHomePanel">保存</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, ref, reactive, onMounted, onBeforeUnmount, watch } from 'vue';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { Plus, Delete } from '@element-plus/icons-vue';
import {
  getRoleGroupPage,
  getRoleGroupDetail,
  createRoleGroup,
  updateRoleGroup,
  deleteRoleGroup,
  batchDeleteRoleGroups
} from '@web/shared/src/api/roleGroup';
import { getRoleMenus, getRoleList } from '@web/shared/src/api/role';
import { getMenuTree } from '@web/shared/src/api/menu';
import { getDeptTree } from '@web/shared/src/api/department';
import { ElMessageBox } from 'element-plus';
import { AiTableActions, AiMobileCardList, computeTableActionColumnWidth, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();

const actionColumnWidth = computed(() => computeTableActionColumnWidth(tableData.value, getRowActions));
import { notifySuccess, notifyError, notifyWarning } from '@web/shared/utils/notify';

function getRowActions(row) {
  return [
    {
      key: 'detail',
      label: '查看',
      visible: hasPermission('role-group:view'),
      loading: rowAction.value === 'detail:' + row.id,
      disabled: !!rowAction.value && rowAction.value !== 'detail:' + row.id,
      handler: () => handleShowDetail(row)
    },
    {
      key: 'edit',
      label: '编辑',
      tone: 'primary',
      visible: hasPermission('role-group:edit'),
      disabled: !!rowAction.value,
      handler: () => handleEdit(row)
    },
    {
      key: 'homePanel',
      label: '首页驾驶舱',
      tone: 'primary',
      visible: hasPermission('role-group:home-panel'),
      disabled: !!rowAction.value,
      handler: () => openHomePanelDialog(row)
    },
    {
      key: 'delete',
      label: '删除',
      danger: true,
      visible: hasPermission('role-group:delete'),
      loading: rowAction.value === 'del:' + row.id,
      disabled: !!rowAction.value && rowAction.value !== 'del:' + row.id,
      handler: () => handleDelete(row)
    }
  ];
}
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';
import { getPanelTree, listHomeScopes, setPanelHomeScope, deleteHomeScope } from '@web/shared/src/api/bi';

// ======================== Dept Tree ========================
const deptTreeData = ref([]);
const deptFlatMap = ref({});

const loadDeptTree = async () => {
  try {
    const res = await getDeptTree();
    if (res.code === 200) {
      deptTreeData.value = res.data || [];
      const map = {};
      const flatten = nodes => {
        for (const n of nodes) {
          map[n.id] = n.name;
          if (n.children) flatten(n.children);
        }
      };
      flatten(deptTreeData.value);
      deptFlatMap.value = map;
    }
  } catch (e) {
    console.error('Failed to load dept tree', e);
  }
};

const getDeptName = deptId => {
  if (!deptId) return '通用';
  return deptFlatMap.value[deptId] || '-';
};

// ======================== Role Options ========================
const roleList = ref([]);

const loadRoleList = async () => {
  try {
    const res = await getRoleList();
    roleList.value = res.data || [];
  } catch (e) {
    console.error('Failed to load role list', e);
  }
};

// ======================== Search ========================
const searchForm = reactive({
  keyword: '',
  deptId: undefined
});

// ======================== Table & Pagination ========================
const loading = ref(false);
const tableData = ref([]);
const pageNum = ref(1);
const pageSize = ref(10);
const total = ref(0);
const selectedIds = ref([]);

// PRG-08 行级操作反馈：记录在途动作（'动作:行id'），触发按钮据此显示行级转圈并禁用同组其他按钮
const rowAction = ref('');
// PRG-08 批量删除按钮转圈
const batchDeleting = ref(false);

const fetchData = async () => {
  loading.value = true;
  try {
    const res = await getRoleGroupPage({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      keyword: searchForm.keyword,
      deptId: searchForm.deptId
    });
    tableData.value = res.data.records;
    total.value = Number(res.data.total) || 0;
  } finally {
    loading.value = false;
  }
};

const handleSearch = () => {
  pageNum.value = 1;
  fetchData();
};

let filterTimer = null;
watch(
  () => ({ ...searchForm }),
  () => {
    clearTimeout(filterTimer);
    filterTimer = setTimeout(() => {
      pageNum.value = 1;
      fetchData();
    }, 300);
  },
  { deep: true }
);

onBeforeUnmount(() => {
  clearTimeout(filterTimer);
});

const handleSelectionChange = selection => {
  selectedIds.value = selection.map(item => item.id);
};

// ======================== New / Edit Dialog ========================
const formDialogVisible = ref(false);
const formDialogTitle = ref('新建角色组');
const formSubmitting = ref(false);
const formRef = ref(null);
const editingId = ref(null);

const formData = reactive({
  groupName: '',
  groupCode: '',
  deptId: undefined,
  roleIds: [],
  description: '',
  sortOrder: 0,
  status: 1
});

// ── 功能权限只读预览──
// 注意：本块必须在 formData 声明之后（watch 注册即执行 getter，提前会 TDZ）
const permPreviewTree = ref([]);
let permTreeCache = null; // 全量菜单树缓存
const permTreeLoading = ref(false);
let permPreviewSeq = 0;
async function refreshPermPreview() {
  const seq = ++permPreviewSeq;
  const ids = [...new Set((formData.roleIds || []).filter(Boolean))];
  if (!ids.length) {
    permPreviewTree.value = [];
    permTreeLoading.value = false;
    return;
  }
  permTreeLoading.value = true;
  try {
    if (!permTreeCache) {
      const res = await getMenuTree();
      permTreeCache = res.data || [];
    }
    // 收集所选角色的全部菜单 ID 并集
    const idSets = await Promise.all(ids.map(id => getRoleMenus(id).then(r => new Set(r.data || []))));
    const union = new Set();
    idSets.forEach(s => s.forEach(v => union.add(v)));
    // 保留层级：父节点即使未选中，也作为容器保留
    const filterTree = nodes =>
      nodes
        .map(n => ({ ...n }))
        .filter(n => union.has(n.id) || (n.children && n.children.length))
        .map(n => {
          if (n.children && n.children.length) n.children = filterTree(n.children);
          return n;
        })
        .filter(n => union.has(n.id) || (n.children && n.children.length));
    if (seq !== permPreviewSeq) return; // 快速增删角色：丢弃过期响应
    permPreviewTree.value = filterTree(structuredClone(permTreeCache));
  } catch (e) {
    if (seq !== permPreviewSeq) return;
    console.error('权限预览加载失败:', e);
    notifyWarning('权限预览加载失败，请稍后重试'); // 不再静默：此前只有 console.error，用户面对空白树无从判断
    permPreviewTree.value = [];
  } finally {
    if (seq === permPreviewSeq) {
      permTreeLoading.value = false;
    }
  }
}
watch(
  () => [...(formData.roleIds || [])],
  () => refreshPermPreview()
);

const formRules = {
  groupName: [
    { required: true, message: '请输入角色组名称', trigger: 'blur' },
    { max: 50, message: '角色组名称不能超过50个字符', trigger: 'blur' }
  ],
  groupCode: [
    { max: 50, message: '角色组编码长度不能超过50个字符', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        if (!/^\w+$/.test(value)) {
          callback(new Error('角色组编码只能包含字母、数字和下划线'));
        } else if (value.length > 50) {
          callback(new Error('角色组编码不能超过50个字符（数据库 varchar(50)）'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ],
  description: [
    { max: 500, message: '描述不能超过500个字符（数据库 varchar(500)）', trigger: 'blur' }
  ]
};

const resetForm = () => {
  formData.groupName = '';
  formData.groupCode = '';
  formData.deptId = undefined;
  formData.roleIds = [];
  formData.description = '';
  formData.sortOrder = 0;
  formData.status = 1;
  editingId.value = null;
  formRef.value?.resetFields();
};

const handleAdd = () => {
  if (!ensurePermission('role-group:add')) return;
  formDialogTitle.value = '新建角色组';
  formDialogVisible.value = true;
};

const handleEdit = row => {
  if (!ensurePermission('role-group:edit')) return;
  formDialogTitle.value = '编辑角色组';
  editingId.value = row.id;
  formData.groupName = row.groupName;
  formData.groupCode = row.groupCode;
  formData.deptId = row.deptId ?? undefined;
  formData.description = row.description;
  formData.sortOrder = row.sortOrder;
  formData.status = row.status;
  formData.roleIds = [];
  formDialogVisible.value = true;
  // 回显组内角色
  getRoleGroupDetail(row.id)
    .then(res => {
      formData.roleIds = (res.data?.roles || []).map(r => r.roleId);
    })
    .catch(e => console.error('Failed to load role group detail', e));
};

const handleSubmit = async () => {
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) return;

  formSubmitting.value = true;
  try {
    const payload = {
      groupName: formData.groupName,
      groupCode: formData.groupCode,
      description: formData.description,
      deptId: formData.deptId ?? null,
      sortOrder: formData.sortOrder,
      status: formData.status,
      // 雪花ID保持字符串传递，避免 JS Number 精度丢失；后端 Jackson 自动转 Long
      roleIds: formData.roleIds
    };
    if (editingId.value) {
      await updateRoleGroup(editingId.value, payload);
      notifySuccess('更新成功');
    } else {
      await createRoleGroup(payload);
      notifySuccess('新增成功');
    }
    formDialogVisible.value = false;
    fetchData();
  } finally {
    formSubmitting.value = false;
  }
};

// ======================== Detail Dialog ========================
const detailVisible = ref(false);
const detailData = ref(null);
// PRG-08 详情弹窗局部 loading（与查看按钮行级转圈同时生效，豁免全局遮罩）
const detailLoading = ref(false);

const handleShowDetail = async row => {
  // PRG-08 查看按钮行级转圈 + 弹窗 v-loading（豁免全局遮罩）
  rowAction.value = 'detail:' + row.id;
  detailLoading.value = true;
  try {
    detailVisible.value = true;
    detailData.value = null;
    const res = await getRoleGroupDetail(row.id);
    detailData.value = res.data;
  } catch (e) {
    console.error('Failed to load role group detail', e);
  } finally {
    detailLoading.value = false;
    rowAction.value = '';
  }
};

// ======================== Delete ========================
const handleDelete = row => {
  if (!ensurePermission('role-group:delete')) return;
  ElMessageBox.confirm(
    `确定要删除角色组「${row.groupName}」吗？删除后已分配该组的用户将不再获得组内角色权限。`,
    '提示',
    {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    }
  )
    .then(async () => {
      // PRG-08 删除按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）
      rowAction.value = 'del:' + row.id;
      try {
        await deleteRoleGroup(row.id);
        notifySuccess('删除成功');
        fetchData();
      } finally {
        rowAction.value = '';
      }
    })
    .catch(() => {});
};

const handleBatchDelete = () => {
  if (!ensurePermission('role-group:delete')) return;
  if (!selectedIds.value.length) return;
  ElMessageBox.confirm(
    `确定要删除选中的 ${selectedIds.value.length} 个角色组吗？删除后已分配用户将不再获得组内角色权限。`,
    '提示',
    {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    }
  )
    .then(async () => {
      // PRG-08 批量删除按钮转圈：确认弹窗关闭后转圈（豁免全局遮罩）
      batchDeleting.value = true;
      try {
        await batchDeleteRoleGroups(selectedIds.value);
        notifySuccess('删除成功');
        fetchData();
      } finally {
        batchDeleting.value = false;
      }
    })
    .catch(() => {});
};

// ======================== Init ========================

const homePanelVisible = ref(false);
const homePanelSaving = ref(false);
const homePanelGroup = ref(null);
const homePanelBinding = ref(null);
const homePanelPanelId = ref(null);
const publishedPanels = ref([]);

const flattenPanels = tree => {
  const result = [];
  for (const node of tree || []) {
    if (node.nodeType === 'panel') result.push(node);
    if (node.children && node.children.length > 0) result.push(...flattenPanels(node.children));
  }
  return result;
};

const openHomePanelDialog = async row => {
  if (!ensurePermission('role-group:home-panel')) return;
  homePanelGroup.value = row;
  homePanelBinding.value = null;
  homePanelPanelId.value = null;
  homePanelVisible.value = true;
  try {
    const [scopeRes, panelRes] = await Promise.all([listHomeScopes(), getPanelTree()]);
    const bindings = scopeRes.data || [];
    homePanelBinding.value =
      bindings.find(b => b.scopeType === 'ROLE_GROUP' && String(b.scopeId) === String(row.id)) || null;
    if (homePanelBinding.value) homePanelPanelId.value = String(homePanelBinding.value.panelId);
    publishedPanels.value = flattenPanels(panelRes.data).filter(p => p.status === 'published');
  } catch (e) {
    console.error(e);
    notifyError('加载首页驾驶舱配置失败');
  }
};

const saveGroupHomePanel = async () => {
  if (!homePanelPanelId.value) {
    notifyWarning('请选择大屏');
    return;
  }
  homePanelSaving.value = true;
  try {
    await setPanelHomeScope(homePanelPanelId.value, {
      scopeType: 'ROLE_GROUP',
      scopeId: String(homePanelGroup.value.id)
    });
    notifySuccess('角色组首页驾驶舱已设置');
    homePanelVisible.value = false;
  } catch (e) {
    console.error(e);
  } finally {
    homePanelSaving.value = false;
  }
};

const clearGroupHomePanel = async () => {
  homePanelSaving.value = true;
  try {
    await deleteHomeScope('ROLE_GROUP', homePanelGroup.value.id);
    notifySuccess('已解除绑定，组内用户回退上级首页');
    homePanelVisible.value = false;
  } catch (e) {
    console.error(e);
  } finally {
    homePanelSaving.value = false;
  }
};

onMounted(() => {
  fetchData();
  loadDeptTree();
  loadRoleList();
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */

.perm-preview-box {
  width: 100%;
  border: 1px solid var(--ai-border-light);
  border-radius: 6px;
  padding: 8px;
  max-height: 260px;
  overflow: auto;
}

.perm-preview-tip {
  font-size: 12px;
  color: var(--ai-text-secondary);
  margin-bottom: 6px;
}

.detail-section-title {
  margin: 14px 0 8px;
  font-weight: 600;
  font-size: 13px;
  color: var(--ai-text-regular);
}
</style>
