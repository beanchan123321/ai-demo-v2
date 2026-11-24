<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6353 编码正则改 \w 简写、S7770 map(String) 简写（语义不变）-->
<!--//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩（行级 loading/禁用互斥，未改业务逻辑）-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 新增/编辑/删除与分配菜单/权限/用户弹窗补 ensurePermission 守卫（无权限不允许打开弹窗）-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 描述校验字节口径（Blob 1500B）改字符口径500对齐 varchar(500)，textarea 补 maxlength-->
<!-- //@AI-GEN:2026-11-12 [MOD] by [GLM] CHB 数据列表页样式统一（对齐终端信息页基线：tm-page/tm-card/tm-table/tm-pagination/操作列绿红链接） -->
<template>
  <div class="role-list-container tm-page">
    <!-- Search Bar -->
    <el-card class="search-card tm-card" shadow="never">
      <el-form @submit.prevent :model="searchForm" inline class="filter-bar filter-bar--form">
        <el-form-item label="角色名称">
          <el-input
            v-model="searchForm.roleName"
            placeholder="请输入角色名称"
            clearable
            style="width: 200px"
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
        <el-form-item>
          <el-button type="primary" @click="handleSearch">
            <el-icon><Search /></el-icon>搜索
          </el-button>
          <el-button @click="handleReset">
            <el-icon><RefreshLeft /></el-icon>重置
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- Action Bar + Table -->
    <el-card shadow="never" class="tm-card">
      <div class="action-bar">
        <el-button type="primary" @click="handleAdd" v-if="hasPermission('role:add')">
          <el-icon><Plus /></el-icon>新增角色
        </el-button>
      </div>

      <el-table v-loading="loading" :data="tableData" class="tm-table">
        <el-table-column prop="roleName" label="角色名称" min-width="120" />
        <el-table-column prop="roleCode" label="角色编码" min-width="120" />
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
        <el-table-column label="操作" width="480" align="center" fixed="right" class-name="tm-op-cell">
          <template #default="{ row }">
            <!--PRG-08 行级操作反馈：动作按钮自带行级转圈，任一操作进行中时同组其他按钮禁用 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB-->
            <el-button
              link
              :loading="rowAction === 'detail:' + row.id"
              :disabled="!!rowAction && rowAction !== 'detail:' + row.id"
              @click="handleShowDetail(row)"
              v-if="hasPermission('role:view')"
              >详情</el-button>
            <el-button link :disabled="!!rowAction" @click="handleEdit(row)" v-if="hasPermission('role:edit')"
              >编辑</el-button>
            <el-button
              type="danger"
              link
              :loading="rowAction === 'del:' + row.id"
              :disabled="!!rowAction && rowAction !== 'del:' + row.id"
              @click="handleDelete(row)"
              v-if="hasPermission('role:delete')"
              >删除</el-button>
            <el-button link :disabled="!!rowAction" @click="handleAssignMenus(row)" v-if="hasPermission('role:assign-menu')"
              >分配菜单</el-button>
            <el-button
              link
              :disabled="!!rowAction"
              @click="handleAssignPermissions(row)"
              v-if="hasPermission('role:assign-permission')"
              >分配权限</el-button>
            <el-button link :disabled="!!rowAction" @click="handleAssignUsers(row)" v-if="hasPermission('role:assign-user')"
              >分配用户</el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- Pagination -->
      <div class="pagination-wrapper tm-pagination">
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

    <!--AI-GEN:2026-10-14 [NEW] by [GLM] ZR 角色详情弹窗-->
    <!-- 角色详情弹窗 -->
    <el-dialog v-model="detailVisible" title="角色详情" width="560px" destroy-on-close>
      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="角色名称">{{ detailRole?.roleName }}</el-descriptions-item>
        <el-descriptions-item label="角色编码">{{ detailRole?.roleCode }}</el-descriptions-item>
        <el-descriptions-item label="所属单位">{{ detailRole?.deptName || '通用' }}</el-descriptions-item>
        <el-descriptions-item label="排序">{{ detailRole?.sortOrder ?? '—' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="detailRole?.status === 1 ? 'success' : 'danger'" size="small">
            {{ detailRole?.status === 1 ? '正常' : '禁用' }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="创建时间">{{
          formatDateTime(detailRole?.createTime) || '—'
        }}</el-descriptions-item>
        <el-descriptions-item label="关联用户数">{{ detailRole?.userCount ?? 0 }}</el-descriptions-item>
        <el-descriptions-item label="已分配菜单数">{{ detailRole?.menuCount ?? 0 }}</el-descriptions-item>
        <el-descriptions-item label="已分配权限数">{{ detailRole?.permissionCount ?? 0 }}</el-descriptions-item>
        <el-descriptions-item label="描述" :span="2">{{ detailRole?.description || '—' }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>

    <!-- Add / Edit Dialog -->
    <el-dialog v-model="formDialogVisible" :title="formDialogTitle" width="500px" destroy-on-close @closed="resetForm">
      <el-form @submit.prevent ref="formRef" :model="formData" :rules="formRules" label-width="90px">
        <el-form-item label="角色名称" prop="roleName">
          <el-input v-model="formData.roleName" placeholder="请输入角色名称" />
        </el-form-item>
        <el-form-item label="角色编码" prop="roleCode">
          <el-input v-model="formData.roleCode" placeholder="请输入角色编码" />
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
    </el-dialog>

    <!-- Assign Menus Dialog -->
    <el-dialog v-model="menuDialogVisible" title="分配菜单" width="500px" destroy-on-close>
      <el-tree
        ref="menuTreeRef"
        v-loading="menuTreeLoading"
        :data="menuTreeData"
        :props="{ label: 'menuName', children: 'children' }"
        show-checkbox
        node-key="id"
        :default-checked-keys="menuCheckedKeys"
        default-expand-all
      />
      <template #footer>
        <el-button @click="menuDialogVisible = false">取 消</el-button>
        <el-button type="primary" :loading="menuSubmitting" @click="handleSaveMenus">确定</el-button>
      </template>
    </el-dialog>

    <!-- Assign Permissions Dialog -->
    <el-dialog
      v-model="permDialogVisible"
      title="分配权限"
      width="700px"
      destroy-on-close
      @opened="loadAssignPermissions"
    >
      <div style="margin-bottom: 12px">
        <el-select v-model="permFilterMenuId" placeholder="请选择" clearable style="width: 220px">
          <el-option v-for="item in permMenuOptions" :key="item.id" :label="item.menuName" :value="item.id" />
        </el-select>
      </div>
      <el-table
        ref="permTableRef"
        v-loading="permLoading"
        :data="filteredPermList"
        row-key="id"
        border
        stripe
        max-height="400"
      >
        <!-- 勾选状态完全由 selectedPermIds 驱动（不再依赖 el-table 的 selection 内部状态）：
             原实现直接调用 toggleRowSelection，在弹窗刚打开 / 按模块筛选切换后会被静默丢弃，
             导致已授权权限显示为未勾选，用户再次保存会误删权限 -->
        <el-table-column width="50" align="center">
          <template #header>
            <el-checkbox
              :model-value="isAllPermSelected"
              :indeterminate="isPermIndeterminate"
              :disabled="!filteredPermList.length"
              @change="toggleAllPerm"
            />
          </template>
          <template #default="{ row }">
            <el-checkbox :model-value="selectedPermIds.includes(String(row.id))" @change="toggleOnePerm(row)" />
          </template>
        </el-table-column>
        <el-table-column prop="menuName" label="所属模块" min-width="140" show-overflow-tooltip />
        <el-table-column prop="permName" label="权限名称" min-width="140" />
        <el-table-column prop="permCode" label="权限编码" min-width="160" show-overflow-tooltip />
      </el-table>
      <template #footer>
        <el-button @click="permDialogVisible = false">取 消</el-button>
        <!-- 装载未完成或权限列表为空时禁止保存，避免空集合覆盖造成权限被清空 -->
        <el-button
          type="primary"
          :loading="permSubmitting"
          :disabled="permLoading || !allPermList.length"
          @click="handleSavePermissions"
          >确定</el-button>
      </template>
    </el-dialog>

    <!-- Assign Users Dialog -->
    <el-dialog
      v-model="userDialogVisible"
      title="分配用户"
      width="600px"
      destroy-on-close
      @opened="handleUserDialogOpened"
    >
      <el-table
        ref="userTableRef"
        v-loading="userLoading"
        :data="allUserList"
        border
        stripe
        max-height="400"
        @selection-change="handleUserSelectionChange"
      >
        <el-table-column type="selection" width="50" align="center" />
        <el-table-column prop="username" label="用户名" min-width="120" />
        <el-table-column prop="realName" label="真实姓名" min-width="120" />
        <el-table-column prop="phone" label="手机号" min-width="130" />
      </el-table>
      <template #footer>
        <el-button @click="userDialogVisible = false">取 消</el-button>
        <el-button type="primary" :loading="userSubmitting" @click="handleSaveUsers">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
// @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 用户分配雪花 ID 字符串直传（Number 截断）+ 装载失败/空集合禁止静默清空授权
import { ref, reactive, computed, onMounted, nextTick } from 'vue';
import { formatDateTime } from '@/utils/formatDate';
import { Search, RefreshLeft, Plus } from '@element-plus/icons-vue';
import {
  getRolePage,
  getRoleDetail,
  createRole,
  updateRole,
  deleteRole,
  getRoleMenus,
  assignRoleMenus,
  getRolePermissions,
  assignRolePermissions,
  getRoleUsers,
  assignRoleUsers
} from '@/api/role';
import { getDeptTree } from '@/api/department';
import { getMenuTree } from '@/api/menu';
import { getPermissionPage } from '@/api/permission';
import { getUserPage } from '@/api/user-manage';
import { fetchAllPages } from '@/utils/fetchAllPages';
import { ElMessage, ElMessageBox } from 'element-plus';
import { hasPermission, ensurePermission } from '@/utils/permission';

// ======================== Search ========================
const searchForm = reactive({
  roleName: '',
  deptId: undefined
});

// ======================== Dept Tree ========================
const deptTreeData = ref([]);
const deptFlatMap = ref({});

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR 单位树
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

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
const getDeptName = deptId => {
  if (!deptId) return '通用';
  return deptFlatMap.value[deptId] || '-';
};

// ======================== Table & Pagination ========================
const loading = ref(false);
const tableData = ref([]);
const pageNum = ref(1);
const pageSize = ref(10);
const total = ref(0);

// PRG-08 行级操作反馈：记录在途动作（'动作:行id'），触发按钮据此显示行级转圈并禁用同组其他按钮 //@AI-GEN:2026-11-17 [NEW] by [GLM] CHB
const rowAction = ref('');

const fetchData = async () => {
  loading.value = true;
  try {
    const res = await getRolePage({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      roleName: searchForm.roleName,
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

const handleReset = () => {
  searchForm.roleName = '';
  searchForm.deptId = undefined;
  pageNum.value = 1;
  fetchData();
};

// ======================== Detail Dialog ========================
const detailVisible = ref(false);
const detailRole = ref(null);

//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR 角色详情
const handleShowDetail = async row => {
  // PRG-08 详情按钮行级转圈：弹窗即时打开，拉取期间按钮 loading（豁免全局遮罩）//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
  rowAction.value = 'detail:' + row.id;
  try {
    detailVisible.value = true;
    detailRole.value = null;
    const res = await getRoleDetail(row.id);
    detailRole.value = res.data;
  } catch (e) {
    console.error('Failed to load role detail', e);
  } finally {
    rowAction.value = '';
  }
};

// ======================== Add / Edit Dialog ========================
const formDialogVisible = ref(false);
const formDialogTitle = ref('新增角色');
const formSubmitting = ref(false);
const formRef = ref(null);
const editingId = ref(null);

const formData = reactive({
  roleName: '',
  roleCode: '',
  description: '',
  deptId: undefined,
  sortOrder: 0,
  status: 1
});

const formRules = {
  roleName: [
    { required: true, message: '请输入角色名称', trigger: 'blur' },
    { max: 50, message: '角色名称不能超过50个字符', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        const len = new Blob([value]).size;
        if (len > 150) {
          callback(new Error('角色名称字节长度不能超过150字节'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ],
  roleCode: [
    { required: true, message: '请输入角色编码', trigger: 'blur' },
    { max: 50, message: '角色编码不能超过50个字符', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        if (!/^\w+$/.test(value)) {
          callback(new Error('角色编码只能包含字母、数字和下划线'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ],
  description: [
    {
      // utf8mb4 VARCHAR(500) 按字符计，中文1:1；原 Blob 字节口径 1500 对 ASCII 输入放行到 1500 字符、后端 @Size(500) 必拒 //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        if (value.length > 500) {
          callback(new Error('角色描述不能超过500个字符（数据库 varchar(500)）'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ]
};

const resetForm = () => {
  formData.roleName = '';
  formData.roleCode = '';
  formData.description = '';
  formData.deptId = undefined;
  formData.sortOrder = 0;
  formData.status = 1;
  editingId.value = null;
  formRef.value?.resetFields();
};

const handleAdd = () => {
  if (!ensurePermission('role:add')) return;
  formDialogTitle.value = '新增角色';
  formDialogVisible.value = true;
};

const handleEdit = row => {
  if (!ensurePermission('role:edit')) return;
  formDialogTitle.value = '编辑角色';
  editingId.value = row.id;
  formData.roleName = row.roleName;
  formData.roleCode = row.roleCode;
  formData.description = row.description;
  formData.deptId = row.deptId ?? undefined;
  formData.sortOrder = row.sortOrder;
  formData.status = row.status;
  formDialogVisible.value = true;
};

const handleSubmit = async () => {
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) return;

  formSubmitting.value = true;
  try {
    const payload = {
      roleName: formData.roleName,
      roleCode: formData.roleCode,
      description: formData.description,
      deptId: formData.deptId ?? null,
      sortOrder: formData.sortOrder,
      status: formData.status
    };
    if (editingId.value) {
      await updateRole(editingId.value, payload);
      ElMessage.success('更新成功');
    } else {
      await createRole(payload);
      ElMessage.success('新增成功');
    }
    formDialogVisible.value = false;
    fetchData();
  } finally {
    formSubmitting.value = false;
  }
};

// ======================== Delete ========================
const handleDelete = row => {
  if (!ensurePermission('role:delete')) return;
  ElMessageBox.confirm(`确定要删除角色「${row.roleName}」吗？`, '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(async () => {
      // PRG-08 删除按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
      rowAction.value = 'del:' + row.id;
      try {
        await deleteRole(row.id);
        ElMessage.success('删除成功');
        fetchData();
      } finally {
        rowAction.value = '';
      }
    })
    .catch(() => {});
};

// ======================== Assign Menus Dialog ========================
const menuDialogVisible = ref(false);
const menuTreeLoading = ref(false);
const menuSubmitting = ref(false);
const menuTreeRef = ref(null);
const menuTreeData = ref([]);
const menuCheckedKeys = ref([]);
const currentMenuRoleId = ref(null);

/** Collect only leaf node IDs from the tree */
const getLeafIds = nodes => {
  const ids = [];
  const walk = list => {
    for (const node of list) {
      if (!node.children || node.children.length === 0) {
        ids.push(node.id);
      } else {
        walk(node.children);
      }
    }
  };
  walk(nodes);
  return ids;
};

const handleAssignMenus = async row => {
  if (!ensurePermission('role:assign-menu')) return;
  currentMenuRoleId.value = row.id;
  menuCheckedKeys.value = [];
  menuDialogVisible.value = true;

  menuTreeLoading.value = true;
  try {
    // Load menu tree
    const treeRes = await getMenuTree();
    menuTreeData.value = treeRes.data;

    // Load currently assigned menus for this role
    const assignedRes = await getRoleMenus(row.id);
    const assignedIds = assignedRes.data || [];

    // Only set leaf nodes as checked to avoid auto-checking all children of a parent
    const leafIds = getLeafIds(menuTreeData.value);
    menuCheckedKeys.value = assignedIds.filter(id => leafIds.includes(id));
  } finally {
    menuTreeLoading.value = false;
  }
};

// @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题3）保存菜单成功后联动按钮权限（只增不减）：
// 仅勾选菜单时按钮权限不会同步，角色用户只能看到菜单但按钮全部不可用。
// 联动前弹确认；确认后把「所选菜单下的权限」并入角色现有权限并集，多于现有时才提交；取消则仅保存菜单（原行为）。
const fetchAllPermissions = async () => {
  // 后端 pageSize 有上限（PageBounds.MAX_PAGE_SIZE=500），按 200 一页循环取全量（与 loadAssignPermissions 同口径）
  const records = [];
  let pageNum = 1;
  let total = 0;
  for (let i = 0; i < 50; i += 1) {
    const permRes = await getPermissionPage({ pageNum, pageSize: 200 });
    const pageData = permRes.data || {};
    const batch = pageData.records || [];
    if (!batch.length) break;
    records.push(...batch);
    total = Number(pageData.total) || records.length;
    pageNum += 1;
    if (records.length >= total) break;
  }
  return records;
};

const syncPermissionsFromMenus = async (roleId, savedMenuIds) => {
  try {
    const menuIdSet = new Set((savedMenuIds || []).map(String));
    // 并行取全量权限与该角色现有权限（统一字符串比较，雪花 ID 超 JS 安全整数）
    const [allPerms, assignedRes] = await Promise.all([fetchAllPermissions(), getRolePermissions(roleId)]);
    const current = (assignedRes.data || []).map(String);
    const permIds = allPerms.filter(p => p.menuId != null && menuIdSet.has(String(p.menuId))).map(p => String(p.id));
    const union = [...new Set([...current, ...permIds])];
    if (union.length > current.length) {
      await assignRolePermissions(roleId, { permissionIds: union });
    }
  } catch (e) {
    console.error('菜单-权限联动失败', e);
    ElMessage.warning('菜单已保存，但按钮权限联动失败，可在「分配权限」中手动勾选');
  }
};

const handleSaveMenus = async () => {
  const treeRef = menuTreeRef.value;
  if (!treeRef) return;

  // 发送全选节点和半选节点：父级菜单必须持久化，否则左侧菜单按角色菜单过滤时会被隐藏。
  // 半选父节点表示其下至少有一个子菜单被分配，是保持菜单树层级可见所必需的。
  const checkedKeys = [...new Set([...treeRef.getCheckedKeys(), ...treeRef.getHalfCheckedKeys()])];

  // @AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题3）联动前确认；取消=仅保存菜单不联动（保持原行为可用）
  let linkPermissions = true;
  try {
    await ElMessageBox.confirm(
      '将同时勾选所选菜单下的按钮权限（只增不减），按钮权限变更需重新登录后生效？',
      '菜单-权限联动',
      { confirmButtonText: '确定', cancelButtonText: '取消', type: 'info' }
    );
  } catch {
    linkPermissions = false;
  }

  menuSubmitting.value = true;
  try {
    await assignRoleMenus(currentMenuRoleId.value, { menuIds: checkedKeys });
    if (linkPermissions) {
      await syncPermissionsFromMenus(currentMenuRoleId.value, checkedKeys);
    }
    ElMessage.success('菜单分配成功');
    menuDialogVisible.value = false;
  } finally {
    menuSubmitting.value = false;
  }
};

// ======================== Assign Permissions Dialog ========================
const permDialogVisible = ref(false);
const permLoading = ref(false);
const permSubmitting = ref(false);
const permTableRef = ref(null);
const currentPermRoleId = ref(null);
const allPermList = ref([]);
const selectedPermIds = ref([]);
const permFilterMenuId = ref('');
const permMenuOptions = ref([]);

const filteredPermList = computed(() => {
  if (!permFilterMenuId.value) return allPermList.value;
  return allPermList.value.filter(p => p.menuId === permFilterMenuId.value);
});

// —— 勾选状态：以 selectedPermIds 为唯一真源 ——
const visiblePermIds = computed(() => filteredPermList.value.map(row => String(row.id)));
const isAllPermSelected = computed(
  () => visiblePermIds.value.length > 0 && visiblePermIds.value.every(id => selectedPermIds.value.includes(id))
);
const isPermIndeterminate = computed(() => {
  const picked = visiblePermIds.value.filter(id => selectedPermIds.value.includes(id)).length;
  return picked > 0 && picked < visiblePermIds.value.length;
});

const toggleOnePerm = row => {
  const id = String(row.id);
  const set = new Set(selectedPermIds.value);
  if (set.has(id)) set.delete(id);
  else set.add(id);
  selectedPermIds.value = [...set];
};

const toggleAllPerm = checked => {
  const set = new Set(selectedPermIds.value);
  visiblePermIds.value.forEach(id => {
    if (checked) set.add(id);
    else set.delete(id);
  });
  selectedPermIds.value = [...set];
};

// 打开弹窗只做状态重置，数据装载交给 @opened（避免弹窗未渲染时回填丢失）
const handleAssignPermissions = row => {
  if (!ensurePermission('role:assign-permission')) return;
  currentPermRoleId.value = row.id;
  selectedPermIds.value = [];
  allPermList.value = [];
  permMenuOptions.value = [];
  permFilterMenuId.value = '';
  permDialogVisible.value = true;
};

const loadAssignPermissions = async () => {
  const roleId = currentPermRoleId.value;
  if (!roleId) return;
  permLoading.value = true;
  try {
    // 后端 pageSize 有上限（PageBounds.MAX_PAGE_SIZE=500），按 200 一页循环取全量，
    // 避免权限点总数超过单页上限时，超出部分既无法勾选也无法回显、保存时被静默删除。
    const records = [];
    let pageNum = 1;
    let total = 0;
    for (let i = 0; i < 50; i += 1) {
      const permRes = await getPermissionPage({ pageNum, pageSize: 200 });
      const pageData = permRes.data || {};
      const batch = pageData.records || [];
      if (!batch.length) break;
      records.push(...batch);
      total = Number(pageData.total) || records.length;
      pageNum += 1;
      if (records.length >= total) break;
    }
    allPermList.value = records;

    // Build menu options for the filter dropdown (unique menuIds from permissions)
    const menuMap = new Map();
    allPermList.value.forEach(p => {
      if (p.menuId && !menuMap.has(p.menuId)) {
        menuMap.set(p.menuId, p.menuId);
      }
    });
    // Try to load menu tree for readable labels
    try {
      const treeRes = await getMenuTree();
      const flatten = nodes => {
        const result = [];
        for (const node of nodes) {
          result.push({ id: node.id, menuName: node.menuName });
          if (node.children && node.children.length) {
            result.push(...flatten(node.children));
          }
        }
        return result;
      };
      const flatMenus = flatten(treeRes.data);
      const menuNameMap = new Map(flatMenus.map(m => [String(m.id), m.menuName]));
      allPermList.value = allPermList.value.map(p => ({
        ...p,
        menuName: menuNameMap.get(String(p.menuId)) || `菜单 ${p.menuId || '-'}`
      }));
      permMenuOptions.value = flatMenus.filter(m => menuMap.has(m.id));
    } catch {
      // Fallback: use raw menuIds as labels
      permMenuOptions.value = [...menuMap.keys()].map(id => ({ id, menuName: `菜单 ${id}` }));
    }

    // Load currently assigned permissions
    const assignedRes = await getRolePermissions(roleId);
    // 统一字符串比较：雪花 ID 超 JS 安全整数（AI-GEN:2026-10-16 [FIX] by [GLM] ZR）
    const assignedSet = new Set((assignedRes.data || []).map(String));
    selectedPermIds.value = [...assignedSet];
  } catch (e) {
    // 装载失败必须置空并提示：禁止用未加载的空集合覆盖已有授权
    allPermList.value = [];
    permMenuOptions.value = [];
    selectedPermIds.value = [];
    console.error('加载角色权限数据失败', e);
    ElMessage.error('权限数据加载失败，请关闭弹窗后重试');
  } finally {
    permLoading.value = false;
  }
};

const handleSavePermissions = async () => {
  // 双保险：装载中/装载失败时不允许提交，避免空数组把角色权限清空
  if (permLoading.value || !allPermList.value.length) return;
  permSubmitting.value = true;
  try {
    await assignRolePermissions(currentPermRoleId.value, { permissionIds: selectedPermIds.value });
    // 后端已按最新授权重建该角色用户的权限快照；前端按钮显隐读登录时缓存的 permCodes，仍需重新登录刷新
    await ElMessageBox.alert('权限分配成功。相关用户需重新登录后，新增的按钮权限才会生效。', '提示', {
      confirmButtonText: '知道了'
    });
    permDialogVisible.value = false;
  } finally {
    permSubmitting.value = false;
  }
};

// ======================== Assign Users Dialog ========================
const userDialogVisible = ref(false);
const userLoading = ref(false);
const userSubmitting = ref(false);
// @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 装载失败标记：true 时禁止提交，防止空选择静默清空授权
const userLoadFailed = ref(false);
const userTableRef = ref(null);
const currentUserRoleId = ref(null);
const allUserList = ref([]);
const selectedUserIds = ref([]);

const handleAssignUsers = async row => {
  if (!ensurePermission('role:assign-user')) return;
  currentUserRoleId.value = row.id;
  selectedUserIds.value = [];
  // @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 装载失败守卫：失败/空集合不得静默清空已有授权
  userLoadFailed.value = false;
  userDialogVisible.value = true;
};

const handleUserDialogOpened = async () => {
  userLoading.value = true;
  try {
    // Load all users（逐页取全量：后端 user/page 上限 500，单次大 pageSize 会被截断）
    const { records } = await fetchAllPages(getUserPage);
    allUserList.value = records;

    // Load currently assigned users for this role
    const assignedRes = await getRoleUsers(currentUserRoleId.value);
    const assignedIds = assignedRes.data || [];
    // @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 空集合提示：返回空可能是接口异常，保存将清空全部授权，需用户知悉
    if (!assignedIds.length) {
      ElMessage.warning('未查询到该角色已分配的用户：若与实际不符请勿保存，保存会清空该角色的用户授权');
    }
    selectedUserIds.value = [...assignedIds];

    // Pre-check rows after DOM update
    // Note: assignedIds from getRoleUsers are numbers (raw Long), row.id from getUserPage is string (due to @JsonSerialize)
    // Convert both to strings for comparison to avoid type mismatch and precision issues
    await nextTick();
    if (userTableRef.value) {
      const assignedIdSet = new Set(assignedIds.map(String));
      allUserList.value.forEach(row => {
        if (assignedIdSet.has(String(row.id))) {
          userTableRef.value.toggleRowSelection(row, true);
        }
      });
    }
  } catch (e) {
    // @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 装载失败不清空选择并阻断提交，禁止静默清空已有授权
    userLoadFailed.value = true;
    console.error('加载角色用户数据失败', e);
    ElMessage.error('用户授权数据加载失败，请关闭弹窗后重试');
  } finally {
    userLoading.value = false;
  }
};

const handleUserSelectionChange = selection => {
  selectedUserIds.value = selection.map(item => item.id);
};

const handleSaveUsers = async () => {
  // @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 装载失败禁止提交，避免空选择把角色用户授权清空
  if (userLoadFailed.value) {
    ElMessage.error('用户授权数据未加载完成，无法保存，请关闭弹窗后重试');
    return;
  }
  userSubmitting.value = true;
  try {
    // @AI-GEN:2026-11-15 [FIX] by [GLM] CHB 雪花 ID 字符串直传：Number() 超过 2^53 会截断，后端 Jackson 可从字符串反序列化 Long
    await assignRoleUsers(currentUserRoleId.value, { userIds: selectedUserIds.value });
    ElMessage.success('用户分配成功');
    userDialogVisible.value = false;
  } finally {
    userSubmitting.value = false;
  }
};

// ======================== Init ========================
onMounted(() => {
  fetchData();
  loadDeptTree();
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */
</style>
