<template>
  <div class="permission-list-container tm-page">
    <!-- Search Bar -->
    <el-card class="search-card tm-card" shadow="never">
      <el-form @submit.prevent :inline="true" :model="searchForm" class="filter-bar filter-bar--form">
        <el-form-item label="菜单">
          <el-tree-select
            v-model="searchForm.menuId"
            :data="menuTreeData"
            :props="menuTreeProps"
            placeholder="选择或输入菜单名过滤"
            clearable
            filterable
            check-strictly
            style="width: 240px"
          />
        </el-form-item>
        <el-form-item label="权限类型">
          <el-select filterable v-model="searchForm.permType" placeholder="请选择" clearable style="width: 200px" @change="handleSearch">
            <el-option label="页面权限" :value="0" />
            <el-option label="按钮权限" :value="1" />
          </el-select>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- Action Bar + Table -->
    <el-card class="table-card tm-card" shadow="never">
      <div class="action-bar">
        <el-button type="primary" :icon="Plus" @click="handleAdd" v-if="hasPermission('permission:add')">新增权限</el-button>
      </div>

      <!-- Table -->
      <div v-if="loading" class="ai-topbar-progress" />
      <AiMobileCardList
        v-if="isMobile"
        :data="permissionList"
        :loading="loading"
        title-prop="permName"
        :status-prop="row => ({ label: row.status === 1 ? '正常' : '禁用', type: row.status === 1 ? 'success' : 'danger' })"
        :fields="[
          { label: '权限标识', prop: 'permCode' },
          { label: '类型', formatter: row => (row.permType === 0 ? '页面权限' : '按钮权限') },
          { label: '所属菜单', formatter: row => menuPathMap[row.menuId] || '-' },
          { label: 'API路径', prop: 'apiPath' }
        ]"
        :row-actions="row => [
          { key: 'edit', label: '编辑', tone: 'primary', visible: hasPermission('permission:edit'), disabled: !!rowAction, handler: () => handleEdit(row) },
          { key: 'delete', label: '删除', danger: true, visible: hasPermission('permission:delete'), loading: rowAction === 'del:' + row.id, disabled: !!rowAction && rowAction !== 'del:' + row.id, handler: () => handleDelete(row) }
        ]"
        :page-num="queryParams.pageNum"
        :page-size="queryParams.pageSize"
        :total="total"
        @update:page-num="val => { queryParams.pageNum = val; handleCurrentChange(val); }"
      />
      <el-table v-else :data="permissionList" class="tm-table ai-table" :class="{ 'ai-table-refreshing': loading }">
        <template #empty><AiEmptyState compact description="暂无数据" /></template>
        <el-table-column prop="permName" label="权限名称" min-width="120" />
        <el-table-column prop="permCode" label="权限标识" min-width="150" />
        <el-table-column prop="permType" label="权限类型" width="120" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.permType === 0" type="primary">页面权限</el-tag>
            <el-tag v-else type="warning">按钮权限</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="menuName" label="所属菜单" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">
            {{ menuPathMap[row.menuId] || '-' }}
          </template>
        </el-table-column>
        <el-table-column prop="description" label="描述" min-width="150" show-overflow-tooltip />
        <el-table-column prop="apiPath" label="API路径" min-width="180" show-overflow-tooltip />
        <el-table-column prop="status" label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.status === 1" type="success">正常</el-tag>
            <el-tag v-else type="danger">禁用</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" align="center" fixed="right" class-name="tm-op-cell">
          <template #default="{ row }">
            
            <el-button link type="primary" :disabled="!!rowAction" @click="handleEdit(row)" v-if="hasPermission('permission:edit')"
              >编辑</el-button>
            <el-button
              type="danger"
              link
              :loading="rowAction === 'del:' + row.id"
              :disabled="!!rowAction && rowAction !== 'del:' + row.id"
              @click="handleDelete(row)"
              v-if="hasPermission('permission:delete')"
              >删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- Pagination -->
      <div v-if="!isMobile" class="pagination-wrapper tm-pagination">
        <el-pagination
          v-model:current-page="queryParams.pageNum"
          v-model:page-size="queryParams.pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="total"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="handleSizeChange"
          @current-change="handleCurrentChange"
        />
      </div>
    </el-card>

    <!-- Add/Edit Dialog -->
    <el-drawer
      v-model="dialogVisible"
      :title="dialogType === 'add' ? '新增权限' : '编辑权限'" size="min(92vw, 500px)"
      destroy-on-close
      @close="handleDialogClose"
     class="ai-drawer">
      <el-form @submit.prevent ref="formRef" :model="formData" :rules="formRules" label-width="100px">
        <el-form-item label="所属菜单" prop="menuId">
          <el-tree-select
            v-model="formData.menuId"
            :data="menuTreeData"
            :props="menuTreeProps"
            placeholder="选择或输入菜单名过滤"
            clearable
            filterable
            check-strictly
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="权限名称" prop="permName">
          <el-input v-model="formData.permName" placeholder="请输入权限名称" />
        </el-form-item>
        <el-form-item label="权限标识" prop="permCode">
          <el-input v-model="formData.permCode" placeholder="如 user:add、user:edit、user:delete" />
        </el-form-item>
        <el-form-item label="权限类型" prop="permType">
          <el-radio-group v-model="formData.permType">
            <el-radio :value="0">页面权限</el-radio>
            <el-radio :value="1">按钮权限</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="API路径" prop="apiPath">
          <el-input v-model="formData.apiPath" placeholder="如：/api/user/add" />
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
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="formData.status">
            <el-radio :value="1">正常</el-radio>
            <el-radio :value="0">禁用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">确定</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, watch } from 'vue';
import { getPermissionPage, createPermission, updatePermission, deletePermission } from '@web/shared/src/api/permission';
import { getMenuTree } from '@web/shared/src/api/menu';
import { ElMessageBox } from 'element-plus';
import { notifySuccess } from '@web/shared/utils/notify';
import { Plus } from '@element-plus/icons-vue';
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';

// Loading states
const loading = ref(false);
const submitLoading = ref(false);

// PRG-08 行级操作反馈：记录在途动作（'动作:行id'），触发按钮据此显示行级转圈并禁用同组其他按钮
import { AiMobileCardList, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();
const rowAction = ref('');

// Menu tree（选择菜单数据量大，改用树形分组 + 输入过滤）
const menuTreeData = ref([]);
const menuTreeProps = { label: 'menuName', value: 'id', children: 'children' };
// id -> 完整菜单路径（父 / 子），用于表格展示与重名菜单区分
const menuPathMap = computed(() => {
  const map = {};
  const walk = (nodes, parentPath) => {
    nodes.forEach(node => {
      const path = parentPath ? `${parentPath} / ${node.menuName}` : node.menuName;
      map[node.id] = path;
      if (node.children?.length) walk(node.children, path);
    });
  };
  walk(menuTreeData.value, '');
  return map;
});

// Search form
const searchForm = reactive({
  menuId: undefined,
  permType: undefined
});

// Query params
const queryParams = reactive({
  pageNum: 1,
  pageSize: 10
});

// Table data
const permissionList = ref([]);
const total = ref(0);

// Dialog
const dialogVisible = ref(false);
const dialogType = ref('add');
const formRef = ref(null);
const editingId = ref(null);

const formData = reactive({
  menuId: undefined,
  permName: '',
  permCode: '',
  permType: 0,
  apiPath: '',
  description: '',
  status: 1
});

const formRules = {
  menuId: [{ required: true, message: '请选择所属菜单', trigger: 'change' }],
  permName: [
    { required: true, message: '请输入权限名称', trigger: 'blur' },
    { max: 50, message: '权限名称不能超过50个字符', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        const len = new Blob([value]).size;
        if (len > 100) {
          callback(new Error('权限名称字节长度不能超过100字节'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ],
  permCode: [
    { required: true, message: '请输入权限标识', trigger: 'blur' },
    { max: 100, message: '权限标识不能超过100个字符', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        if (!/^[a-zA-Z][a-zA-Z0-9:-]*$/.test(value)) {
          callback(new Error('权限标识格式不正确（如: user:add）'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ],
  permType: [{ required: true, message: '请选择权限类型', trigger: 'change' }],
  description: [
    {
      // utf8mb4 VARCHAR(500) 按字符计；原 Blob 字节口径 1500 对 ASCII 放行超 500 字符、后端 @Size(500) 必拒
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        if (value.length > 500) {
          callback(new Error('权限描述不能超过500个字符（数据库 varchar(500)）'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ]
};

// Load menu tree
const loadMenuTree = async () => {
  try {
    const res = await getMenuTree();
    menuTreeData.value = res.data || [];
  } catch (error) {
    console.error('Failed to load menu tree:', error);
  }
};

// Load permission page
const loadPermissionPage = async () => {
  loading.value = true;
  try {
    const params = {
      pageNum: queryParams.pageNum,
      pageSize: queryParams.pageSize,
      menuId: searchForm.menuId,
      permType: searchForm.permType
    };
    const res = await getPermissionPage(params);
    permissionList.value = res.data.records || [];
    total.value = Number(res.data.total) || 0;
  } catch (error) {
    console.error('Failed to load permission list:', error);
  } finally {
    loading.value = false;
  }
};

// Search
const handleSearch = () => {
  queryParams.pageNum = 1;
  loadPermissionPage();
};

// Pagination
const handleSizeChange = () => {
  queryParams.pageNum = 1;
  loadPermissionPage();
};

const handleCurrentChange = () => {
  loadPermissionPage();
};

// Reset form data
const resetFormData = () => {
  formData.menuId = undefined;
  formData.permName = '';
  formData.permCode = '';
  formData.permType = 0;
  formData.apiPath = '';
  formData.description = '';
  formData.status = 1;
  editingId.value = null;
};

// Add
const handleAdd = () => {
  if (!ensurePermission('permission:add')) return;
  dialogType.value = 'add';
  resetFormData();
  dialogVisible.value = true;
};

// Edit
const handleEdit = row => {
  if (!ensurePermission('permission:edit')) return;
  dialogType.value = 'edit';
  editingId.value = row.id;
  formData.menuId = row.menuId;
  formData.permName = row.permName;
  formData.permCode = row.permCode;
  formData.permType = row.permType;
  formData.apiPath = row.apiPath || '';
  formData.description = row.description;
  formData.status = row.status;
  dialogVisible.value = true;
};

// Delete
const handleDelete = row => {
  if (!ensurePermission('permission:delete')) return;
  ElMessageBox.confirm('确定要删除该权限吗？', '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(async () => {
      // PRG-08 删除按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）
      rowAction.value = 'del:' + row.id;
      try {
        await deletePermission(row.id);
        notifySuccess('删除成功');
        loadPermissionPage();
      } catch (error) {
        console.error('Failed to delete permission:', error);
      } finally {
        rowAction.value = '';
      }
    })
    .catch(() => {
      // User cancelled
    });
};

// Submit
const handleSubmit = async () => {
  if (!formRef.value) return;
  await formRef.value.validate(async valid => {
    if (!valid) return;
    submitLoading.value = true;
    try {
      const data = {
        menuId: formData.menuId,
        permName: formData.permName,
        permCode: formData.permCode,
        permType: formData.permType,
        apiPath: formData.apiPath,
        description: formData.description,
        status: formData.status
      };
      if (dialogType.value === 'add') {
        await createPermission(data);
        notifySuccess('新增成功');
      } else {
        await updatePermission(editingId.value, data);
        notifySuccess('编辑成功');
      }
      dialogVisible.value = false;
      loadPermissionPage();
    } catch (error) {
      console.error('Failed to submit permission:', error);
    } finally {
      submitLoading.value = false;
    }
  });
};

// Dialog close
const handleDialogClose = () => {
  formRef.value?.resetFields();
  resetFormData();
};

// Init
onMounted(() => {
  loadMenuTree();
  loadPermissionPage();
});

let _autoFilterTimer = null;
watch(() => [searchForm.menuId, searchForm.permType], () => {
  if (_autoFilterTimer) clearTimeout(_autoFilterTimer);
  _autoFilterTimer = setTimeout(() => handleSearch(), 300);
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */
</style>
