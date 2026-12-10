<template>
  <div class="menu-list-container tm-page">
    <el-card class="table-card tm-card" shadow="never">
      <!-- Action Bar -->
      <div class="action-bar">
        <el-button type="primary" @click="handleAddTopLevel" v-if="hasPermission('menu:add')">
          <el-icon><Plus /></el-icon>
          新增顶级菜单
        </el-button>
        <el-button :icon="Expand" @click="handleExpandAll">展开所有</el-button>
        <el-button :icon="Fold" @click="handleCollapseAll">折叠所有</el-button>
      </div>

      <!-- Tree Table -->
      <div v-if="loading" class="ai-topbar-progress" />
      <AiMobileCardList
        v-if="isMobile"
        :data="flatMobileMenus"
        :loading="loading"
        title-prop="menuName"
        :status-prop="row => ({ label: row.status === 1 ? '正常' : '禁用', type: row.status === 1 ? 'success' : 'danger' })"
        :fields="[
          { label: '类型', formatter: row => (row.menuType === 0 ? '目录' : '菜单') },
          { label: '路由路径', prop: 'path' },
          { label: '排序', prop: 'sortOrder' },
          { label: '可见', formatter: row => (row.visible === 0 ? '隐藏' : '显示') }
        ]"
        :row-actions="row => [
          { key: 'child', label: '新增子级', visible: hasPermission('menu:add'), disabled: !!rowAction, handler: () => handleAddChild(row) },
          { key: 'edit', label: '编辑', tone: 'primary', visible: hasPermission('menu:edit'), disabled: !!rowAction, handler: () => handleEdit(row) },
          { key: 'delete', label: '删除', danger: true, visible: hasPermission('menu:delete'), loading: rowAction === 'del:' + row.id, disabled: !!rowAction && rowAction !== 'del:' + row.id, handler: () => handleDelete(row) }
        ]"
        :show-pagination="false"
      />
      <el-table
        v-else
        ref="tableRef"
        :data="menuTree"
        row-key="id"
        :tree-props="{ children: 'children' }"
        :default-expand-all="expandAll"
        class="tm-table ai-table"
        :class="{ 'ai-table-refreshing': loading }"
      >
        <el-table-column prop="menuName" label="菜单名称" min-width="180" />
        <el-table-column prop="icon" label="图标" width="100" align="center">
          <template #default="{ row }">
            <span v-if="row.icon">{{ row.icon }}</span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="menuType" label="菜单类型" width="120" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.menuType === 0" type="primary">目录</el-tag>
            <el-tag v-else-if="row.menuType === 1" type="success">菜单</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="path" label="路由路径" min-width="160" show-overflow-tooltip />
        <el-table-column prop="component" label="组件路径" min-width="180" show-overflow-tooltip />
        <el-table-column prop="sortOrder" label="排序" width="80" align="center" />
        <el-table-column prop="status" label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.status === 0" type="danger">禁用</el-tag>
            <el-tag v-else-if="row.status === 1" type="success">正常</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="visible" label="是否可见" width="100" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.visible === 0" type="info">隐藏</el-tag>
            <el-tag v-else-if="row.visible === 1" type="success">显示</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="210" align="center" fixed="right" class-name="tm-op-cell">
          <template #default="{ row }">
            
            <el-button link :disabled="!!rowAction" @click="handleAddChild(row)" v-if="hasPermission('menu:add')"
              >新增子级</el-button>
            <el-button link type="primary" :disabled="!!rowAction" @click="handleEdit(row)" v-if="hasPermission('menu:edit')"
              >编辑</el-button>
            <el-button
              type="danger"
              link
              :loading="rowAction === 'del:' + row.id"
              :disabled="!!rowAction && rowAction !== 'del:' + row.id"
              @click="handleDelete(row)"
              v-if="hasPermission('menu:delete')"
              >删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- Add/Edit Dialog -->
    <el-drawer v-model="dialogVisible" :title="dialogTitle" size="min(92vw, 700px)" @close="handleDialogClose" class="ai-drawer">
      <el-tabs v-model="activeTab">
        <!-- 基本信息 Tab -->
        <el-tab-pane label="基本信息" name="basic">
          <el-form @submit.prevent ref="formRef" :model="formData" :rules="formRules" label-width="100px">
            <el-form-item label="父级ID" prop="parentId">
              <el-input v-model.number="formData.parentId" disabled />
            </el-form-item>
            <el-form-item label="菜单名称" prop="menuName">
              <el-input v-model="formData.menuName" placeholder="请输入菜单名称" />
            </el-form-item>
            <el-form-item label="菜单类型" prop="menuType">
              <el-radio-group v-model="formData.menuType">
                <el-radio :value="0">目录</el-radio>
                <el-radio :value="1">菜单</el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item label="路由路径" prop="path">
              <el-input v-model="formData.path" placeholder="如：/system/user" />
            </el-form-item>
            <el-form-item label="组件路径" prop="component">
              <el-input v-model="formData.component" placeholder="如：views/user/UserList" />
            </el-form-item>
            <el-form-item label="图标" prop="icon">
              <el-input v-model="formData.icon" placeholder="Element Plus 图标名称" />
            </el-form-item>
            <el-form-item label="排序" prop="sortOrder">
              <el-input-number v-model="formData.sortOrder" :min="0" controls-position="right" />
            </el-form-item>
            <el-form-item label="状态" prop="status">
              <el-radio-group v-model="formData.status">
                <el-radio :value="0">禁用</el-radio>
                <el-radio :value="1">正常</el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item label="是否可见" prop="visible">
              <el-radio-group v-model="formData.visible">
                <el-radio :value="0">隐藏</el-radio>
                <el-radio :value="1">显示</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-form>
        </el-tab-pane>

        <!-- 按钮管理 Tab -->
        <el-tab-pane label="按钮管理" name="buttons">
          <div v-if="isEdit && editId">
            <div style="margin-bottom: 12px">
              <el-button type="primary" @click="handleAddButton" v-if="hasPermission('permission:add')"
                >新增按钮</el-button>
            </div>
            <el-table :data="buttonList" v-loading="buttonLoading" border style="width: 100%">
              <template #empty><AiEmptyState compact description="暂无数据" /></template>
              <el-table-column prop="permName" label="按钮名称" min-width="120" />
              <el-table-column prop="permCode" label="权限标识" min-width="130" show-overflow-tooltip />
              <el-table-column prop="apiPath" label="API路径" min-width="180" show-overflow-tooltip />
              <el-table-column prop="status" label="状态" width="80" align="center">
                <template #default="{ row }">
                  <el-tag v-if="row.status === 1" type="success">正常</el-tag>
                  <el-tag v-else type="danger">禁用</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="140" align="center">
                <template #default="{ row }">
                  
                  <el-button
                    type="primary"
                    link
                    :disabled="!!rowAction"
                    @click="handleEditButton(row)"
                    v-if="hasPermission('permission:edit')"
                    >编辑</el-button>
                  <el-button
                    type="danger"
                    link
                    :loading="rowAction === 'btnDel:' + row.id"
                    :disabled="!!rowAction && rowAction !== 'btnDel:' + row.id"
                    @click="handleDeleteButton(row)"
                    v-if="hasPermission('permission:delete')"
                    >删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
          <AiEmptyState v-else description="新增的菜单请先保存后再管理按钮" />
        </el-tab-pane>
      </el-tabs>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit">确定</el-button>
      </template>
    </el-drawer>

    <!-- Button Permission Sub-Dialog -->
    <el-drawer
      v-model="buttonDialogVisible"
      :title="buttonDialogTitle" size="min(92vw, 500px)"
      destroy-on-close
      @close="handleButtonDialogClose"
     class="ai-drawer">
      <el-form @submit.prevent ref="buttonFormRef" :model="buttonForm" :rules="buttonFormRules" label-width="100px">
        <el-form-item label="按钮名称" prop="permName">
          <el-input v-model="buttonForm.permName" placeholder="请输入按钮名称" />
        </el-form-item>
        <el-form-item label="权限标识" prop="permCode">
          <el-input v-model="buttonForm.permCode" placeholder="如：user:add" />
        </el-form-item>
        <el-form-item label="API路径" prop="apiPath">
          <el-input v-model="buttonForm.apiPath" placeholder="如：/api/user/add" />
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="buttonForm.status">
            <el-radio :value="1">正常</el-radio>
            <el-radio :value="0">禁用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="buttonDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="buttonSubmitLoading" @click="handleButtonSubmit">确定</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, ref, reactive, onMounted, nextTick } from 'vue';
import { AiMobileCardList, useIsMobile } from '@web/shared';
import { Plus, Expand, Fold } from '@element-plus/icons-vue';
import {
  getMenuTree,
  createMenu,
  updateMenu,
  deleteMenu,
  getPermissionsByMenu,
  createPermission,
  updatePermission,
  deletePermission
} from '@web/shared/src/api/menu';
import { ElMessageBox } from 'element-plus';
import { notifySuccess, notifyError } from '@web/shared/utils/notify';
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';

const { isMobile } = useIsMobile();
const flatMobileMenus = computed(() => {
  const list = [];
  const walk = (nodes, depth = 0) => {
    for (const n of nodes || []) {
      list.push({ ...n, menuName: `${depth > 0 ? '└ '.repeat(depth) : ''}${n.menuName}` });
      if (n.children?.length) walk(n.children, depth + 1);
    }
  };
  walk(menuTree.value);
  return list;
});

// Table state
const tableRef = ref(null);
const loading = ref(false);
const menuTree = ref([]);
const expandAll = ref(true);

// PRG-08 行级操作反馈：记录在途动作（'动作:行id'），触发按钮据此显示行级转圈并禁用同组其他按钮
const rowAction = ref('');

// Dialog state
const dialogVisible = ref(false);
const dialogTitle = ref('新增菜单');
const submitLoading = ref(false);
const formRef = ref(null);
const isEdit = ref(false);
const editId = ref(null);

// Tabs
const activeTab = ref('basic');

// Button (permission) management
const buttonLoading = ref(false);
const buttonList = ref([]);
const buttonDialogVisible = ref(false);
const buttonDialogTitle = ref('新增按钮');
const buttonFormRef = ref(null);
const buttonSubmitLoading = ref(false);
const isEditButton = ref(false);
const editButtonId = ref(null);

const buttonForm = reactive({
  permName: '',
  permCode: '',
  apiPath: '',
  status: 1
});

const buttonFormRules = {
  permName: [
    { required: true, message: '请输入按钮名称', trigger: 'blur' },
    { max: 50, message: '按钮名称不能超过50个字符', trigger: 'blur' }
  ],
  permCode: [
    { required: true, message: '请输入权限标识', trigger: 'blur' },
    { max: 100, message: '权限标识不能超过100个字符', trigger: 'blur' }
  ],
  apiPath: [{ max: 500, message: 'API路径不能超过500个字符', trigger: 'blur' }]
};

// Form data
const formData = reactive({
  parentId: 0,
  menuName: '',
  menuType: 0,
  path: '',
  component: '',
  icon: '',
  sortOrder: 0,
  status: 1,
  visible: 1
});

// Form validation rules
const formRules = {
  menuName: [
    { required: true, message: '请输入菜单名称', trigger: 'blur' },
    { max: 50, message: '菜单名称不能超过50个字符', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        const len = new Blob([value]).size;
        if (len > 150) {
          callback(new Error('菜单名称字节长度不能超过150字节'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ],
  menuType: [{ required: true, message: '请选择菜单类型', trigger: 'change' }],
  path: [
    { max: 255, message: '路由路径不能超过255个字符', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        const len = new Blob([value]).size;
        if (len > 765) {
          callback(new Error('路由路径字节长度不能超过765字节'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ],
  component: [{ max: 255, message: '组件路径不能超过255个字符', trigger: 'blur' }],
  icon: [{ max: 100, message: '图标名称不能超过100个字符', trigger: 'blur' }]
};

// Reset form data
const resetFormData = () => {
  formData.parentId = 0;
  formData.menuName = '';
  formData.menuType = 0;
  formData.path = '';
  formData.component = '';
  formData.icon = '';
  formData.sortOrder = 0;
  formData.status = 1;
  formData.visible = 1;
  editId.value = null;
  isEdit.value = false;
};

// Load menu tree data
const loadMenuTree = async () => {
  loading.value = true;
  try {
    const res = await getMenuTree();
    menuTree.value = res.data || [];
  } catch (error) {
    console.warn('[MenuList] 菜单树加载失败', error);
    // 菜单树加载失败仅提示（request 拦截器已输出错误详情），页面其余区域不受影响
    notifyError('加载菜单树失败');
  } finally {
    loading.value = false;
  }
};

// Expand all rows
const handleExpandAll = () => {
  expandAll.value = true;
  // Force re-render to apply expand state
  const data = menuTree.value;
  menuTree.value = [];
  nextTick(() => {
    menuTree.value = data;
  });
};

// Collapse all rows
const handleCollapseAll = () => {
  expandAll.value = false;
  // Force re-render to apply collapse state
  const data = menuTree.value;
  menuTree.value = [];
  nextTick(() => {
    menuTree.value = data;
  });
};

// Add top-level menu
const handleAddTopLevel = () => {
  if (!ensurePermission('menu:add')) return;
  resetFormData();
  formData.parentId = 0;
  isEdit.value = false;
  dialogTitle.value = '新增顶级菜单';
  dialogVisible.value = true;
};

// Add child menu
const handleAddChild = row => {
  if (!ensurePermission('menu:add')) return;
  resetFormData();
  formData.parentId = row.id;
  isEdit.value = false;
  dialogTitle.value = '新增子级菜单';
  dialogVisible.value = true;
};

// Edit menu
const handleEdit = row => {
  if (!ensurePermission('menu:edit')) return;
  resetFormData();
  isEdit.value = true;
  editId.value = row.id;
  dialogTitle.value = '编辑菜单';
  formData.parentId = row.parentId ?? 0;
  formData.menuName = row.menuName;
  formData.menuType = row.menuType;
  formData.path = row.path || '';
  formData.component = row.component || '';
  formData.icon = row.icon || '';
  formData.sortOrder = row.sortOrder ?? 0;
  formData.status = row.status ?? 1;
  formData.visible = row.visible ?? 1;
  activeTab.value = 'basic';
  dialogVisible.value = true;
  // Load buttons in background
  nextTick(() => {
    loadButtons();
  });
};

// Delete menu
const handleDelete = async row => {
  if (!ensurePermission('menu:delete')) return;
  try {
    await ElMessageBox.confirm(`确定要删除菜单「${row.menuName}」吗？`, '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    });
    // PRG-08 删除按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）
    rowAction.value = 'del:' + row.id;
    await deleteMenu(row.id);
    notifySuccess('删除成功');
    await loadMenuTree();
  } catch (error) {
    if (error !== 'cancel') {
      notifyError(error?.message || '删除失败');
    }
  } finally {
    rowAction.value = '';
  }
};

// Handle dialog close
const handleDialogClose = () => {
  formRef.value?.resetFields();
  resetFormData();
  buttonList.value = [];
};

// Submit form (create or update)
const handleSubmit = async () => {
  if (!formRef.value) return;
  await formRef.value.validate(async valid => {
    if (!valid) return;
    submitLoading.value = true;
    try {
      const payload = {
        parentId: formData.parentId,
        menuName: formData.menuName,
        menuType: formData.menuType,
        path: formData.path,
        component: formData.component,
        icon: formData.icon,
        sortOrder: formData.sortOrder,
        status: formData.status,
        visible: formData.visible
      };
      if (isEdit.value && editId.value) {
        await updateMenu(editId.value, payload);
        notifySuccess('更新成功');
      } else {
        await createMenu(payload);
        notifySuccess('创建成功');
      }
      dialogVisible.value = false;
      await loadMenuTree();
    } catch (error) {
      console.warn('[MenuList] 菜单保存失败', error);
      // 保存失败仅提示（拦截器已输出错误详情），弹窗保留当前编辑内容
      notifyError(isEdit.value ? '更新失败' : '创建失败');
    } finally {
      submitLoading.value = false;
    }
  });
};

// Load buttons (permissions) by menu ID
const loadButtons = async () => {
  if (!editId.value) return;
  buttonLoading.value = true;
  try {
    const res = await getPermissionsByMenu(editId.value);
    buttonList.value = res.data || [];
  } catch (error) {
    console.warn('[MenuList] 按钮列表加载失败', error);
    // 按钮列表加载失败仅提示，菜单树保持已加载数据
    notifyError('加载按钮列表失败');
  } finally {
    buttonLoading.value = false;
  }
};

// Reset button form
const resetButtonForm = () => {
  buttonForm.permName = '';
  buttonForm.permCode = '';
  buttonForm.apiPath = '';
  buttonForm.status = 1;
  editButtonId.value = null;
  isEditButton.value = false;
};

// Add button
const handleAddButton = () => {
  if (!ensurePermission('permission:add')) return;
  resetButtonForm();
  isEditButton.value = false;
  buttonDialogTitle.value = '新增按钮';
  buttonDialogVisible.value = true;
};

// Edit button
const handleEditButton = row => {
  if (!ensurePermission('permission:edit')) return;
  resetButtonForm();
  isEditButton.value = true;
  editButtonId.value = row.id;
  buttonDialogTitle.value = '编辑按钮';
  buttonForm.permName = row.permName;
  buttonForm.permCode = row.permCode;
  buttonForm.apiPath = row.apiPath || '';
  buttonForm.status = row.status ?? 1;
  buttonDialogVisible.value = true;
};

// Delete button
const handleDeleteButton = async row => {
  if (!ensurePermission('permission:delete')) return;
  try {
    await ElMessageBox.confirm(`确定要删除按钮「${row.permName}」吗？`, '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    });
    // PRG-08 删除按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）
    rowAction.value = 'btnDel:' + row.id;
    await deletePermission(row.id);
    notifySuccess('删除成功');
    await loadButtons();
  } catch (error) {
    if (error !== 'cancel') {
      notifyError(error?.message || '删除失败');
    }
  } finally {
    rowAction.value = '';
  }
};

// Submit button form
const handleButtonSubmit = async () => {
  if (!buttonFormRef.value) return;
  await buttonFormRef.value.validate(async valid => {
    if (!valid) return;
    buttonSubmitLoading.value = true;
    try {
      const data = {
        menuId: editId.value,
        permName: buttonForm.permName,
        permCode: buttonForm.permCode,
        permType: 1,
        apiPath: buttonForm.apiPath,
        status: buttonForm.status
      };
      if (isEditButton.value && editButtonId.value) {
        await updatePermission(editButtonId.value, data);
        notifySuccess('更新成功');
      } else {
        await createPermission(data);
        notifySuccess('创建成功');
      }
      buttonDialogVisible.value = false;
      await loadButtons();
    } catch (error) {
      console.warn('[MenuList] 按钮保存失败', error);
      // 保存失败仅提示（拦截器已输出错误详情），弹窗保留当前编辑内容
      notifyError(isEditButton.value ? '更新失败' : '创建失败');
    } finally {
      buttonSubmitLoading.value = false;
    }
  });
};

// Button dialog close
const handleButtonDialogClose = () => {
  buttonFormRef.value?.resetFields();
  resetButtonForm();
};

// Load data on mount
onMounted(() => {
  loadMenuTree();
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */
</style>
