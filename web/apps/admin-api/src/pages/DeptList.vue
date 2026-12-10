<template>
  <div class="department-container tm-page">
    <el-row :gutter="20">
      <!-- 左侧：单位树 -->
      <el-col :span="8">
        <el-card shadow="never" class="tm-card">
          <template #header>
            <div class="tree-header">
              <span>组织结构</span>
              <div style="display: flex; gap: 6px">
                <el-button v-if="hasPermission('dept:add')" size="small" @click="importDialogVisible = true">
                  <el-icon><Upload /></el-icon> 批量导入
                </el-button>
                <el-button v-if="hasPermission('dept:add')" type="primary" size="small" @click="handleAddRoot">
                  <el-icon><Plus /></el-icon> 顶级组织
                </el-button>
              </div>
            </div>
          </template>
          <el-input v-model="filterText" placeholder="搜索组织" size="small" clearable style="margin-bottom: 12px" />
          <el-tree
            ref="treeRef"
            :data="treeData"
            :props="treeProps"
            node-key="id"
            default-expand-all
            :filter-node-method="filterNode"
            highlight-current
            @node-click="handleNodeClick"
          >
            <template #default="{ data }">
              <div class="tree-node">
                <span class="node-label">
                  <el-tag size="small" type="info" style="margin-right: 6px">{{ data.deptCode }}</el-tag>
                  {{ data.name }}
                </span>
                <span class="node-actions">
                  
                  <el-button
                    v-if="hasPermission('dept:add')"
                    link
                    type="primary"
                    size="small"
                    :disabled="!!rowAction"
                    @click.stop="handleAdd(data)"
                  >
                    <el-icon><Plus /></el-icon>
                  </el-button>
                  <el-button
                    v-if="hasPermission('dept:edit')"
                    link
                    type="primary"
                    size="small"
                    :disabled="!!rowAction"
                    @click.stop="handleEdit(data)"
                  >
                    <el-icon><Edit /></el-icon>
                  </el-button>
                  <el-button
                    v-if="hasPermission('dept:delete')"
                    link
                    type="danger"
                    size="small"
                    :loading="rowAction === 'del:' + data.id"
                    :disabled="!!rowAction && rowAction !== 'del:' + data.id"
                    @click.stop="handleDelete(data)"
                  >
                    <el-icon><Delete /></el-icon>
                  </el-button>
                </span>
              </div>
            </template>
          </el-tree>
        </el-card>
      </el-col>

      <!-- 右侧：单位详情 / 用户列表 -->
      <el-col :span="16">
        <el-card shadow="never" class="tm-card">
          <template #header>
            <div class="detail-header">
              <span>{{ selectedDept ? selectedDept.name + ' - 组织成员' : '请选择单位' }}</span>
            </div>
          </template>

          <div v-if="!selectedDept" class="empty-tip">
            <AiEmptyState description="请在左侧选择一个组织" />
          </div>

          <div v-else>
            <!-- 组织信息 -->
            <el-descriptions :column="3" border size="small" style="margin-bottom: 20px">
              <el-descriptions-item label="组织编码">{{ selectedDept.deptCode || '-' }}</el-descriptions-item>
              <el-descriptions-item label="组织名称">{{ selectedDept.name }}</el-descriptions-item>
              <el-descriptions-item label="组织类型">
                <el-tag size="small">{{ selectedDept.deptType || '-' }}</el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="负责人">{{ selectedDept.leader || '-' }}</el-descriptions-item>
              <el-descriptions-item label="联系电话">{{ selectedDept.phone || '-' }}</el-descriptions-item>
              <el-descriptions-item label="邮箱">{{ selectedDept.email || '-' }}</el-descriptions-item>
              <el-descriptions-item label="状态">
                <el-tag :type="selectedDept.status === 1 ? 'success' : 'danger'">
                  {{ selectedDept.status === 1 ? '启用' : '停用' }}
                </el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="排序号">{{ selectedDept.sortOrder ?? '-' }}</el-descriptions-item>
              <el-descriptions-item label="创建时间">{{
                formatDateTime(selectedDept.createTime) || '-'
              }}</el-descriptions-item>
            </el-descriptions>

            <!-- 该单位下的用户 -->
            <AiMobileCardList
              v-if="isMobile"
              :data="deptUsers"
              :loading="userLoading"
              empty-text="暂无组织成员"
              :title-prop="row => row.realName || row.username"
              :status-prop="row => ({ label: row.status === 1 ? '启用' : '停用', type: row.status === 1 ? 'success' : 'danger' })"
              :fields="[
                { label: '用户名', prop: 'username' },
                { label: '岗位', prop: 'post' },
                { label: '手机号', prop: 'phone' }
              ]"
              :page-num="userPageNum"
              :page-size="userPageSize"
              :total="userTotal"
              @update:page-num="val => { userPageNum = val; handleUserPageChange(val); }"
            />
            <el-table v-else :data="deptUsers" class="tm-table" v-loading="userLoading">
              <template #empty><AiEmptyState compact description="暂无组织成员" /></template>
              <el-table-column prop="username" label="用户名" width="120"></el-table-column>
              <el-table-column prop="realName" label="姓名" width="100"></el-table-column>
              <el-table-column prop="post" label="岗位" width="120"></el-table-column>
              <el-table-column prop="phone" label="手机号" width="140"></el-table-column>
              <el-table-column prop="status" label="状态" width="80">
                <template #default="{ row }">
                  <el-tag :type="row.status === 1 ? 'success' : 'danger'" size="small">
                    {{ row.status === 1 ? '启用' : '停用' }}
                  </el-tag>
                </template>
              </el-table-column>
            </el-table>

            <!-- 单位用户分页 -->
            <div v-if="!isMobile" class="tm-pagination">
              <el-pagination
                v-model:current-page="userPageNum"
                v-model:page-size="userPageSize"
                :page-sizes="[10, 20, 50, 100]"
                :total="userTotal"
                layout="total, sizes, prev, pager, next, jumper"
                background
                @size-change="handleUserSizeChange"
                @current-change="handleUserPageChange"
              />
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 新增/编辑单位对话框 -->
    <el-drawer v-model="dialogVisible" :title="dialogTitle" size="min(92vw, 500px)" destroy-on-close class="ai-drawer">
      <el-form @submit.prevent ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="上级组织">
          <el-tree-select
            v-model="form.parentId"
            :data="treeSelectData"
            :props="{ label: 'name', value: 'id', children: 'children' }"
            placeholder="无（顶级组织）"
            clearable
            check-strictly
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="组织名称" prop="name">
          
          <el-input v-model="form.name" placeholder="请输入组织名称" maxlength="50" show-word-limit />
        </el-form-item>
        <el-form-item label="组织编码" prop="deptCode">
          <el-input v-model="form.deptCode" placeholder="如 D001" maxlength="20" />
        </el-form-item>
        <el-form-item label="组织类型">
          <el-select v-model="form.deptType" placeholder="请选择" clearable style="width: 100%">
            <el-option label="集团总部" value="集团总部" />
            <el-option label="职能单位" value="职能单位" />
            <el-option label="会议管理单位" value="会议管理单位" />
            <el-option label="运维单位" value="运维单位" />
            <el-option label="技术支持单位" value="技术支持单位" />
            <el-option label="分公司" value="分公司" />
          </el-select>
        </el-form-item>
        <el-form-item label="排序号">
          <el-input-number v-model="form.sortOrder" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="负责人">
          <el-input v-model="form.leader" placeholder="请输入组织负责人姓名" maxlength="50" />
        </el-form-item>
        <el-form-item label="联系电话">
          <el-input v-model="form.phone" placeholder="请输入联系电话" maxlength="20" />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="form.email" placeholder="请输入邮箱" maxlength="100" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">正常</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submitForm" :loading="submitLoading">确定</el-button>
      </template>
    </el-drawer>

    
    <el-drawer
      v-model="importDialogVisible"
      title="批量导入组织" size="min(92vw, 560px)"
      destroy-on-close
      @closed="resetImportDialog"
     class="ai-drawer">
      <el-alert
        title="请先下载导入模板，按模板格式填写后上传（.xlsx）。每行独立校验：失败行跳过并提示原因，不影响其他行。「上级单位名称」可填写同文件中的其他单位，自动解析父子层级"
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 14px"
      />
      <div style="display: flex; gap: 8px; margin-bottom: 14px">
        <el-button @click="handleDownloadTemplate">
          <el-icon><Download /></el-icon>下载导入模板
        </el-button>
        <el-upload
          :auto-upload="false"
          :limit="1"
          accept=".xlsx"
          :on-change="file => (importFile = file.raw)"
          :on-remove="() => (importFile = null)"
        >
          <el-button><el-icon><Upload /></el-icon>选择文件</el-button>
        </el-upload>
        <el-button type="primary" :loading="importing" :disabled="!importFile" @click="handleImport">
          开始导入
        </el-button>
      </div>
      <template v-if="importResult">
        <el-alert
          :title="`导入完成：共 ${importResult.total} 行，成功 ${importResult.success} 行，失败 ${importResult.fail} 行`"
          :type="importResult.fail > 0 ? 'warning' : 'success'"
          :closable="false"
          show-icon
          style="margin-bottom: 10px"
        />
        <el-table v-if="importResult.errors?.length" :data="importResult.errors" border size="small" max-height="220">
          <el-table-column prop="row" label="行号" width="70" align="center" />
          <el-table-column prop="deptName" label="单位名称" width="160" />
          <el-table-column prop="reason" label="失败原因" min-width="200" show-overflow-tooltip />
        </el-table>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, onMounted, watch } from 'vue';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { Plus, Edit, Delete, Upload, Download } from '@element-plus/icons-vue';
import { ElMessageBox } from 'element-plus';
import { notifySuccess, notifyError } from '@web/shared/utils/notify';
import {
  getDeptTree,
  createDept,
  updateDept,
  deleteDept,
  importDepts,
  downloadDeptImportTemplate
} from '@web/shared/src/api/department';
import request from '@web/shared/src/utils/request';
import { hasPermission, ensurePermission } from '@web/shared/src/utils/permission';
import AiEmptyState from '@web/shared/src/components/AiEmptyState.vue';
import { AiMobileCardList, useIsMobile } from '@web/shared';

const { isMobile } = useIsMobile();

const treeRef = ref(null);
const filterText = ref('');
const treeData = ref([]);
const selectedDept = ref(null);
const deptUsers = ref([]);
const userLoading = ref(false);
const userPageNum = ref(1);
const userPageSize = ref(10);
const userTotal = ref(0);

// PRG-08 行级操作反馈：记录在途动作（'动作:节点id'），树节点删除图标据此显示行级转圈并禁用同组其他图标
const rowAction = ref('');

// ===== 批量导入 =====
const importDialogVisible = ref(false);
const importing = ref(false);
const importFile = ref(null);
const importResult = ref(null);

const resetImportDialog = () => {
  importFile.value = null;
  importResult.value = null;
};

const handleDownloadTemplate = async () => {
  try {
    const res = await downloadDeptImportTemplate();
    const blob = new Blob([res], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = '单位导入模板.xlsx';
    a.click();
    URL.revokeObjectURL(url);
  } catch (e) {
    console.error('下载模板失败:', e);
    notifyError('下载模板失败');
  }
};

const handleImport = async () => {
  if (!ensurePermission('dept:add')) return;
  if (!importFile.value) return;
  importing.value = true;
  try {
    const formData = new FormData();
    formData.append('file', importFile.value);
    const res = await importDepts(formData);
    importResult.value = res.data;
    if (res.data?.fail === 0) {
      notifySuccess(`导入成功：共 ${res.data.total} 行`);
    }
    await loadTree();
  } catch (e) {
    console.error('导入失败:', e);
    notifyError(e?.message || '导入失败');
  } finally {
    importing.value = false;
  }
};

const dialogVisible = ref(false);
const dialogTitle = ref('');
const submitLoading = ref(false);
const formRef = ref(null);
const isEdit = ref(false);

const treeProps = { children: 'children', label: 'name' };

const form = ref({
  id: null,
  parentId: 0,
  name: '',
  deptCode: '',
  deptType: '',
  sortOrder: 0,
  leader: '',
  phone: '',
  email: '',
  status: 1
});

const rules = {
  name: [
    { required: true, message: '请输入组织名称', trigger: 'blur' },
    { max: 50, message: '组织名称长度不能超过50个字符', trigger: 'blur' }
  ],
  deptCode: [{ required: true, message: '请输入组织编码', trigger: 'blur' }]
};

const treeSelectData = ref([]);

watch(filterText, val => {
  treeRef.value?.filter(val);
});

const filterNode = (value, data) => {
  if (!value) return true;
  return data.name.includes(value);
};

const loadTree = async () => {
  try {
    const res = await getDeptTree();
    if (res.code === 200) {
      treeData.value = res.data || [];
      treeSelectData.value = [{ id: 0, name: '顶级组织', children: treeData.value }];
    }
  } catch (e) {
    console.error('加载单位树失败', e);
  }
};

const handleNodeClick = async data => {
  selectedDept.value = data;
  userPageNum.value = 1;
  await loadDeptUsers(data.id);
};

const loadDeptUsers = async deptId => {
  userLoading.value = true;
  try {
    const res = await request({
      url: '/admin/user/page',
      method: 'post',
      data: { departmentId: deptId, pageNum: userPageNum.value, pageSize: userPageSize.value }
    });
    if (res.code === 200) {
      deptUsers.value = res.data?.records || [];
      userTotal.value = res.data?.total || 0;
    }
  } catch (e) {
    console.error('加载单位用户失败', e);
  } finally {
    userLoading.value = false;
  }
};

const handleUserPageChange = val => {
  userPageNum.value = val;
  if (selectedDept.value) loadDeptUsers(selectedDept.value.id);
};

const handleUserSizeChange = val => {
  userPageSize.value = val;
  userPageNum.value = 1;
  if (selectedDept.value) loadDeptUsers(selectedDept.value.id);
};

const resetForm = () => {
  form.value = {
    id: null,
    parentId: 0,
    name: '',
    deptCode: '',
    deptType: '',
    sortOrder: 0,
    leader: '',
    phone: '',
    email: '',
    status: 1
  };
};

const handleAddRoot = () => {
  if (!ensurePermission('dept:add')) return;
  resetForm();
  form.value.parentId = 0;
  isEdit.value = false;
  dialogTitle.value = '新增顶级组织';
  dialogVisible.value = true;
};

const handleAdd = parentData => {
  if (!ensurePermission('dept:add')) return;
  resetForm();
  form.value.parentId = parentData.id;
  isEdit.value = false;
  dialogTitle.value = `新增子单位（上级: ${parentData.name}）`;
  dialogVisible.value = true;
};

const handleEdit = data => {
  if (!ensurePermission('dept:edit')) return;
  resetForm();
  form.value = { ...data };
  isEdit.value = true;
  dialogTitle.value = `编辑单位: ${data.name}`;
  dialogVisible.value = true;
};

const handleDelete = async data => {
  if (!ensurePermission('dept:delete')) return;
  try {
    await ElMessageBox.confirm(`确定要删除单位「${data.name}」吗？`, '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    });
    // PRG-08 删除图标行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）
    rowAction.value = 'del:' + data.id;
    const res = await deleteDept(data.id);
    if (res.code === 200) {
      notifySuccess('删除成功');
      if (selectedDept.value?.id === data.id) {
        selectedDept.value = null;
        deptUsers.value = [];
      }
      loadTree();
    } else {
      notifyError(res.message || '删除失败');
    }
  } catch (e) {
    if (e !== 'cancel') {
      notifyError(e?.message || '删除失败');
    }
  } finally {
    rowAction.value = '';
  }
};

const submitForm = async () => {
  try {
    await formRef.value.validate();
  } catch {
    return;
  }

  submitLoading.value = true;
  try {
    const submitData = { ...form.value };
    if (!submitData.parentId) submitData.parentId = 0;
    let res;
    if (isEdit.value) {
      res = await updateDept(submitData.id, submitData);
    } else {
      res = await createDept(submitData);
    }
    if (res.code === 200) {
      notifySuccess(isEdit.value ? '更新成功' : '新增成功');
      dialogVisible.value = false;
      loadTree();
    } else {
      notifyError(res.message || '操作失败');
    }
  } catch (e) {
    notifyError('操作失败');
    console.error(e);
  } finally {
    submitLoading.value = false;
  }
};

onMounted(() => {
  loadTree();
});
</script>

<style lang="scss" scoped>
/* 页面外壳、卡片、表格、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */
.department-container {
  .tree-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .tree-node {
    display: flex;
    justify-content: space-between;
    align-items: center;
    width: 100%;
    padding-right: 8px;

    .node-label {
      font-size: 14px;
    }

    .node-actions {
      display: none;
    }

    &:hover .node-actions {
      display: inline-flex;
      gap: 2px;
    }
  }

  .detail-header {
    font-weight: 500;
  }

  .empty-tip {
    padding: 40px 0;
  }
}
</style>
