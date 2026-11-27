<template>
  <div class="kb-space-page tm-page">
    <el-card
      shadow="never"
      class="search-card tm-card"
    >
      <el-form
        :inline="true"
        :model="query"
        class="filter-bar filter-bar--form"
        @submit.prevent
      >
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            placeholder="知识库名称"
            clearable
            style="width: 220px"
            @keyup.enter="loadBases"
          />
        </el-form-item>
        <el-form-item>
          <el-button
            type="primary"
            :icon="Search"
            @click="loadBases"
          >
            搜索
          </el-button>
          <el-button
            :icon="RefreshLeft"
            @click="resetSearch"
          >
            重置
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card
      shadow="never"
      class="table-card tm-card"
    >
      <div class="toolbar">
        <el-button
          v-if="hasPermission('kb:base:edit')"
          type="primary"
          :icon="Plus"
          @click="openBaseDialog()"
        >
          新建知识库
        </el-button>
      </div>

      <el-table
        v-loading="loading"
        :data="bases"
        class="tm-table"
      >
        <el-table-column
          prop="name"
          label="知识库名称"
          min-width="160"
          show-overflow-tooltip
        />
        <el-table-column
          prop="description"
          label="描述"
          min-width="220"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            {{ row.description || '-' }}
          </template>
        </el-table-column>
        <el-table-column
          label="可见范围"
          min-width="200"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            {{ formatVisibility(row) }}
          </template>
        </el-table-column>
        <el-table-column
          prop="updatedAt"
          label="更新时间"
          width="180"
        >
          <template #default="{ row }">
            {{ formatDateTime(row.updatedAt) }}
          </template>
        </el-table-column>
        <el-table-column
          label="操作"
          width="220"
          fixed="right"
        >
          <template #default="{ row }">
            <el-button
              link
              @click="openCategories(row)"
            >
              分类树
            </el-button>
            <el-button
              v-if="hasPermission('kb:base:edit')"
              link
              type="primary"
              @click="openBaseDialog(row)"
            >
              编辑
            </el-button>
            <el-button
              v-if="hasPermission('kb:base:edit')"
              link
              type="danger"
              @click="removeBase(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrap">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @change="loadBases"
        />
      </div>
    </el-card>

    <el-dialog
      v-model="baseDialog.visible"
      :title="baseDialog.id ? '编辑知识库' : '新建知识库'"
      width="500px"
    >
      <el-form
        ref="baseFormRef"
        :model="baseDialog.form"
        :rules="baseRules"
        label-width="92px"
      >
        <el-form-item
          label="名称"
          prop="name"
        >
          <el-input
            v-model="baseDialog.form.name"
            maxlength="128"
          />
        </el-form-item>
        <el-form-item
          label="描述"
          prop="description"
        >
          <el-input
            v-model="baseDialog.form.description"
            type="textarea"
            :rows="3"
            maxlength="512"
          />
        </el-form-item>
        <el-form-item
          label="可见组织"
          prop="aclDeptIds"
        >
          <el-tree-select
            v-model="baseDialog.form.aclDeptIds"
            :data="deptTree"
            :props="{ label: 'name', value: 'id', children: 'children' }"
            multiple
            check-strictly
            show-checkbox
            clearable
            filterable
            placeholder="留空不按组织限制"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item
          label="可见人员"
          prop="aclUserIds"
        >
          <el-select
            v-model="baseDialog.form.aclUserIds"
            multiple
            clearable
            filterable
            placeholder="留空不按人员限制（组织与人员均留空则租户内公开）"
            style="width: 100%"
          >
            <el-option
              v-for="u in userOptions"
              :key="u.id"
              :label="u.realName ? `${u.realName} (${u.username})` : u.username"
              :value="u.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item
          label="访问角色"
          prop="aclRoles"
        >
          <el-input
            v-model="baseDialog.form.aclRoles"
            placeholder="可选，逗号分隔角色码"
            maxlength="512"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="baseDialog.visible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="baseDialog.saving"
          @click="saveBase"
        >
          保存
        </el-button>
      </template>
    </el-dialog>

    <el-drawer
      v-model="catDrawer.visible"
      :title="`分类树 · ${catDrawer.kbName}`"
      size="520px"
    >
      <div class="drawer-toolbar">
        <el-button
          v-if="hasPermission('kb:base:edit')"
          type="primary"
          size="small"
          :icon="Plus"
          @click="openCatDialog(0)"
        >
          新增根分类
        </el-button>
      </div>
      <el-tree
        v-loading="catDrawer.loading"
        :data="catDrawer.tree"
        node-key="id"
        default-expand-all
        :props="{ label: 'name', children: 'children' }"
        empty-text="暂无分类"
      >
        <template #default="{ data }">
          <div class="tree-row">
            <span>{{ data.name }}</span>
            <span
              v-if="hasPermission('kb:base:edit')"
              class="tree-actions"
            >
              <el-button
                link
                type="primary"
                size="small"
                @click.stop="openCatDialog(data.id)"
              >加子级</el-button>
              <el-button
                link
                type="primary"
                size="small"
                @click.stop="openCatDialog(data.parentId, data)"
              >编辑</el-button>
              <el-button
                link
                type="danger"
                size="small"
                @click.stop="removeCat(data)"
              >删除</el-button>
            </span>
          </div>
        </template>
      </el-tree>
    </el-drawer>

    <el-dialog
      v-model="catDialog.visible"
      :title="catDialog.id ? '编辑分类' : '新增分类'"
      width="420px"
    >
      <el-form
        ref="catFormRef"
        :model="catDialog.form"
        :rules="catRules"
        label-width="84px"
      >
        <el-form-item
          label="名称"
          prop="name"
        >
          <el-input
            v-model="catDialog.form.name"
            maxlength="128"
          />
        </el-form-item>
        <el-form-item
          label="排序"
          prop="sortOrder"
        >
          <el-input-number
            v-model="catDialog.form.sortOrder"
            :min="0"
            :max="9999"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="catDialog.visible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="catDialog.saving"
          @click="saveCat"
        >
          保存
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Plus, RefreshLeft, Search } from '@element-plus/icons-vue';
import {
  createCategory,
  createKbBase,
  deleteCategory,
  deleteKbBase,
  getCategoryTree,
  getKbBasePage,
  updateCategory,
  updateKbBase
} from '@web/shared/src/api/kb/index.js';
import { getDeptTree } from '@web/shared/src/api/department.js';
import { getUserPage } from '@web/shared/src/api/user-manage.js';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { hasPermission } from '@web/shared/src/utils/permission';

const loading = ref(false);
const bases = ref([]);
const total = ref(0);
const deptTree = ref([]);
const deptNameMap = ref({});
const userOptions = ref([]);
const userNameMap = ref({});
const query = reactive({ keyword: '', pageNum: 1, pageSize: 10 });

const baseFormRef = ref();
const baseDialog = reactive({
  visible: false,
  saving: false,
  id: null,
  form: { name: '', description: '', aclRoles: '', aclDeptIds: [], aclUserIds: [] }
});
const baseRules = { name: [{ required: true, message: '请输入知识库名称', trigger: 'blur' }] };

const catDrawer = reactive({ visible: false, loading: false, kbId: null, kbName: '', tree: [] });
const catFormRef = ref();
const catDialog = reactive({
  visible: false,
  saving: false,
  id: null,
  form: { parentId: 0, name: '', sortOrder: 0 }
});
const catRules = { name: [{ required: true, message: '请输入分类名称', trigger: 'blur' }] };

async function loadBases() {
  loading.value = true;
  try {
    const res = await getKbBasePage(query);
    bases.value = res.data?.records || [];
    total.value = res.data?.total || 0;
  } finally {
    loading.value = false;
  }
}

function resetSearch() {
  query.keyword = '';
  query.pageNum = 1;
  loadBases();
}

function openBaseDialog(row) {
  baseDialog.id = row?.id || null;
  baseDialog.form = {
    name: row?.name || '',
    description: row?.description || '',
    aclRoles: row?.aclRoles || '',
    aclDeptIds: row?.aclDeptIdList ? [...row.aclDeptIdList] : [],
    aclUserIds: row?.aclUserIdList ? [...row.aclUserIdList] : []
  };
  baseDialog.visible = true;
}

function formatVisibility(row) {
  const parts = [];
  if (row.aclDeptIdList?.length) {
    const names = row.aclDeptIdList.map((id) => deptNameMap.value[id] || `#${id}`);
    parts.push(`组织: ${names.join('、')}`);
  }
  if (row.aclUserIdList?.length) {
    const names = row.aclUserIdList.map((id) => userNameMap.value[id] || `#${id}`);
    parts.push(`人员: ${names.join('、')}`);
  }
  if (row.aclRoles) {
    parts.push(`角色: ${row.aclRoles}`);
  }
  return parts.length ? parts.join(' | ') : '租户内公开';
}

function indexDeptNames(nodes, map) {
  for (const n of nodes || []) {
    if (n.id != null) map[n.id] = n.name;
    if (n.children?.length) indexDeptNames(n.children, map);
  }
}

async function loadOrgAndUserOptions() {
  try {
    const deptRes = await getDeptTree();
    deptTree.value = deptRes.data || [];
    const map = {};
    indexDeptNames(deptTree.value, map);
    deptNameMap.value = map;
  } catch {
    deptTree.value = [];
  }
  try {
    const userRes = await getUserPage({ pageNum: 1, pageSize: 200 });
    userOptions.value = userRes.data?.records || [];
    const uMap = {};
    for (const u of userOptions.value) {
      uMap[u.id] = u.realName || u.username;
    }
    userNameMap.value = uMap;
  } catch {
    userOptions.value = [];
  }
}

async function saveBase() {
  await baseFormRef.value.validate();
  baseDialog.saving = true;
  try {
    if (baseDialog.id) {
      await updateKbBase(baseDialog.id, baseDialog.form);
    } else {
      await createKbBase(baseDialog.form);
    }
    ElMessage.success('保存成功');
    baseDialog.visible = false;
    loadBases();
  } finally {
    baseDialog.saving = false;
  }
}

async function removeBase(row) {
  await ElMessageBox.confirm(`确认删除知识库「${row.name}」？`, '提示', { type: 'warning' });
  await deleteKbBase(row.id);
  ElMessage.success('已删除');
  loadBases();
}

async function openCategories(row) {
  catDrawer.kbId = row.id;
  catDrawer.kbName = row.name;
  catDrawer.visible = true;
  await refreshCategories();
}

async function refreshCategories() {
  catDrawer.loading = true;
  try {
    const res = await getCategoryTree(catDrawer.kbId);
    catDrawer.tree = res.data || [];
  } finally {
    catDrawer.loading = false;
  }
}

function openCatDialog(parentId, row) {
  catDialog.id = row?.id || null;
  catDialog.form = {
    parentId: row ? row.parentId : parentId,
    name: row?.name || '',
    sortOrder: row?.sortOrder ?? 0
  };
  catDialog.visible = true;
}

async function saveCat() {
  await catFormRef.value.validate();
  catDialog.saving = true;
  try {
    if (catDialog.id) {
      await updateCategory(catDialog.id, { ...catDialog.form });
    } else {
      await createCategory({ kbId: catDrawer.kbId, ...catDialog.form });
    }
    ElMessage.success('保存成功');
    catDialog.visible = false;
    await refreshCategories();
  } finally {
    catDialog.saving = false;
  }
}

async function removeCat(node) {
  await ElMessageBox.confirm(`确认删除分类「${node.name}」？存在子分类或文档时将被拒绝。`, '提示', { type: 'warning' });
  await deleteCategory(node.id);
  ElMessage.success('已删除');
  await refreshCategories();
}

onMounted(async () => {
  await Promise.all([loadOrgAndUserOptions(), loadBases()]);
});
</script>

<style scoped>
.toolbar { margin-bottom: 12px; }
.pagination-wrap { display: flex; justify-content: flex-end; margin-top: 16px; }
.drawer-toolbar { margin-bottom: 12px; }
.tree-row { display: flex; align-items: center; justify-content: space-between; width: 100%; padding-right: 8px; }
.tree-actions { display: inline-flex; gap: 4px; }
</style>
