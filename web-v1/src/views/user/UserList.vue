<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S7762 node.remove-->
<!--//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：按钮触发动作自带转圈+豁免全局遮罩（行级 loading/禁用互斥，未改业务逻辑）-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 新增/编辑/删除/重置密码/启停/导入补 ensurePermission 守卫（无权限不允许打开弹窗；批量导入入口函数化）-->
<!--AI-GEN:2026-11-11 [MOD] by [GLM] CHB 新增/重置密码规则对齐后端8-128位四类字符（原6位无复杂度，提交必被后端拒）-->
<!-- //@AI-GEN:2026-11-12 [MOD] by [GLM] CHB 数据列表页样式统一（对齐终端信息页基线：tm-page/tm-card/tm-table/tm-pagination/操作列绿红链接） -->
<template>
  <div class="user-list-container tm-page">
    <!-- Search Bar -->
    <el-card class="search-card tm-card" shadow="never">
      <el-form @submit.prevent :model="searchForm" inline class="filter-bar filter-bar--form">
        <el-form-item label="用户名">
          <el-input v-model="searchForm.username" placeholder="请输入用户名" clearable @keyup.enter="handleSearch" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select filterable v-model="searchForm.status" placeholder="请选择" clearable style="width: 200px">
            <el-option label="正常" :value="1" />
            <el-option label="禁用" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item label="单位">
          <el-tree-select
            v-model="searchForm.departmentId"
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

    <!-- Table Area -->
    <el-card class="table-card tm-card" shadow="never">
      <!-- Action Bar -->
      <div class="action-bar">
        <el-button type="primary" @click="handleAdd" v-if="hasPermission('user:add')">
          <el-icon><Plus /></el-icon>新增用户
        </el-button>
        <el-button @click="openImportDialog" v-if="hasPermission('user:add')">
          <el-icon><Upload /></el-icon>批量导入
        </el-button>
        <!-- 勾选导出所选行；未勾选时按当前搜索条件导出全部匹配数据（后端不分页） -->
        <el-button
          v-if="hasPermission('user:export')"
          :loading="exporting"
          :disabled="exporting"
          @click="handleExport"
        >
          <el-icon><Download /></el-icon>导出
        </el-button>
      </div>

      <!-- Table -->
      <el-table
        ref="tableRef"
        :data="tableData"
        v-loading="loading"
        class="tm-table"
        row-key="id"
        @selection-change="handleSelectionChange"
      >
        <template #empty><el-empty description="暂无数据" :image-size="80" /></template>
        <!-- 勾选列：导出时优先导出勾选行；翻页不保留跨页勾选（导出范围以当前页勾选为准） -->
        <el-table-column type="selection" width="46" align="center" />
        <el-table-column prop="username" label="用户名" min-width="120" />
        <el-table-column prop="realName" label="真实姓名" min-width="120" />
        <el-table-column prop="phone" label="手机号" min-width="130" />
        <el-table-column prop="email" label="邮箱" min-width="180" />
        <el-table-column prop="gender" label="性别" width="80" align="center">
          <template #default="{ row }">
            {{ genderMap[row.gender] || '未知' }}
          </template>
        </el-table-column>
        <el-table-column prop="roleIds" label="角色" min-width="160">
          <template #default="{ row }">
            <span>{{ getRoleNames(row.roleIds) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="groupIds" label="角色组" min-width="140">
          <template #default="{ row }">
            <span>{{ getGroupNames(row.groupIds) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="departmentId" label="单位" min-width="120">
          <template #default="{ row }">
            <span>{{ getDeptName(row.departmentId) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="post" label="岗位" min-width="120" />
        <el-table-column prop="status" label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'">
              {{ row.status === 1 ? '正常' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column
          prop="lastLoginTime"
          label="最后登录时间"
          min-width="170"
          :formatter="row => formatDateTime(row.lastLoginTime)"
        />
        <el-table-column
          prop="createTime"
          label="创建时间"
          min-width="170"
          :formatter="row => formatDateTime(row.createTime)"
        />
        <el-table-column label="操作" width="340" fixed="right" align="center" class-name="tm-op-cell">
          <template #default="{ row }">
            <!--PRG-08 行级操作反馈：动作按钮自带行级转圈，任一操作进行中时同组其他按钮禁用 //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB-->
            <el-button link :disabled="!!rowAction" @click="handleShowDetail(row)">详情</el-button>
            <el-button
              link
              :loading="rowAction === 'edit:' + row.id"
              :disabled="!!rowAction && rowAction !== 'edit:' + row.id"
              @click="handleEdit(row)"
              v-if="hasPermission('user:edit')"
              >编辑</el-button>
            <el-button
              link
              type="danger"
              :loading="rowAction === 'del:' + row.id"
              :disabled="!!rowAction && rowAction !== 'del:' + row.id"
              @click="handleDelete(row)"
              v-if="hasPermission('user:delete')"
              >删除</el-button>
            <el-button
              link
              :disabled="!!rowAction"
              @click="handleResetPwd(row)"
              v-if="hasPermission('user:reset-password')"
              >重置密码</el-button>
            <el-button
              link
              :type="row.status === 1 ? 'danger' : ''"
              :loading="rowAction === 'status:' + row.id"
              :disabled="!!rowAction && rowAction !== 'status:' + row.id"
              @click="handleToggleStatus(row)"
              v-if="hasPermission('user:status')"
            >
              {{ row.status === 1 ? '禁用' : '启用' }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- Pagination -->
      <div class="pagination-wrapper tm-pagination">
        <el-pagination
          v-model:current-page="pageParams.pageNum"
          v-model:page-size="pageParams.pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="total"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="handleSizeChange"
          @current-change="handleCurrentChange"
        />
      </div>
    </el-card>

    <!--AI-GEN:2026-10-13 [NEW] by [GLM] ZR 用户详情弹窗-->
    <!-- 用户详情弹窗 -->
    <el-dialog v-model="detailVisible" title="用户详情" width="560px" destroy-on-close>
      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="用户名">{{ detailUser?.username }}</el-descriptions-item>
        <el-descriptions-item label="真实姓名">{{ detailUser?.realName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="性别">{{ genderMap[detailUser?.gender] || '未知' }}</el-descriptions-item>
        <el-descriptions-item label="手机号">{{ detailUser?.phone || '—' }}</el-descriptions-item>
        <el-descriptions-item label="邮箱">{{ detailUser?.email || '—' }}</el-descriptions-item>
        <el-descriptions-item label="岗位">{{ detailUser?.post || '—' }}</el-descriptions-item>
        <el-descriptions-item label="单位">{{ getDeptName(detailUser?.departmentId) }}</el-descriptions-item>
        <el-descriptions-item label="角色">{{ getRoleNames(detailUser?.roleIds) }}</el-descriptions-item>
        <el-descriptions-item label="角色组">{{ getGroupNames(detailUser?.groupIds) }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="detailUser?.status === 1 ? 'success' : 'danger'" size="small">
            {{ detailUser?.status === 1 ? '正常' : '禁用' }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="最后登录IP">{{ detailUser?.lastLoginIp || '—' }}</el-descriptions-item>
        <el-descriptions-item label="最后登录时间">{{
          formatDateTime(detailUser?.lastLoginTime) || '—'
        }}</el-descriptions-item>
        <el-descriptions-item label="创建时间" :span="2">{{
          formatDateTime(detailUser?.createTime) || '—'
        }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>

    <!--AI-GEN:2026-10-13 [NEW] by [GLM] ZR 批量导入弹窗；2026-10-27 文案随随机初始密码整改更新-->
    <!-- 批量导入弹窗 -->
    <el-dialog
      v-model="importDialogVisible"
      title="批量导入用户"
      width="560px"
      destroy-on-close
      @closed="resetImportDialog"
    >
      <el-alert
        title="请先下载导入模板，按模板格式填写后上传（.xlsx）。每行独立校验：失败行跳过并提示原因，不影响其他行。未填密码时系统生成随机初始密码（导入结果中查看，首登强制修改）"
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
        <el-alert
          v-if="importResult.success > 0"
          title="新账号初始密码由系统随机生成强口令（未在模板中填写密码时），首次登录需强制修改密码"
          type="warning"
          :closable="false"
          show-icon
          style="margin-bottom: 10px"
        />
        <el-table v-if="importResult.errors?.length" :data="importResult.errors" border size="small" max-height="220">
          <el-table-column prop="row" label="行号" width="70" align="center" />
          <el-table-column prop="username" label="用户名" width="140" />
          <el-table-column prop="reason" label="失败原因" min-width="200" show-overflow-tooltip />
        </el-table>
      </template>
    </el-dialog>

    <!-- Add/Edit Dialog -->
    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑用户' : '新增用户'"
      width="500px"
      destroy-on-close
      @closed="resetForm"
    >
      <el-form @submit.prevent ref="formRef" :model="formData" :rules="formRules" label-width="90px">
        <el-form-item label="用户名" prop="username">
          <el-input v-model="formData.username" placeholder="请输入用户名" :disabled="isEdit" />
        </el-form-item>
        <el-form-item v-if="!isEdit" label="密码" prop="password">
          <el-input v-model="formData.password" type="password" placeholder="请输入密码" show-password />
        </el-form-item>
        <el-form-item label="真实姓名" prop="realName">
          <el-input v-model="formData.realName" placeholder="请输入真实姓名" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="formData.phone" placeholder="请输入手机号" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="formData.email" placeholder="请输入邮箱" />
        </el-form-item>
        <el-form-item label="性别" prop="gender">
          <el-radio-group v-model="formData.gender">
            <el-radio :value="0">未知</el-radio>
            <el-radio :value="1">男</el-radio>
            <el-radio :value="2">女</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="角色" prop="roleIds">
          <el-select v-model="selectedRoleIds" multiple placeholder="请选择" style="width: 100%">
            <el-option v-for="role in roleList" :key="role.id" :label="role.roleName" :value="role.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="角色组" prop="groupIds">
          <el-select
            v-model="selectedGroupIds"
            multiple
            placeholder="请选择（登录时加载组内全部角色权限）"
            style="width: 100%"
          >
            <el-option v-for="group in roleGroupList" :key="group.id" :label="group.groupName" :value="group.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="单位">
          <el-tree-select
            v-model="formData.departmentId"
            :data="deptTreeData"
            :props="{ label: 'name', value: 'id', children: 'children' }"
            placeholder="请选择单位"
            clearable
            check-strictly
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="岗位">
          <el-select v-model="formData.post" placeholder="请选择岗位" clearable filterable style="width: 100%">
            <el-option label="系统管理员" value="系统管理员" />
            <el-option label="会议管理员" value="会议管理员" />
            <el-option label="会议秘书" value="会议秘书" />
            <el-option label="运维工程师" value="运维工程师" />
            <el-option label="值班工程师" value="值班工程师" />
            <el-option label="网络工程师" value="网络工程师" />
            <el-option label="音视频工程师" value="音视频工程师" />
            <el-option label="普通员工" value="普通员工" />
            <el-option label="单位负责人" value="单位负责人" />
          </el-select>
        </el-form-item>
        <!--AI-GEN:2026-10-16 [NEW] by [GLM] ZR（默认驾驶舱：创建时选择，首页可切换覆盖）-->
        <el-form-item v-if="!isEdit" label="默认驾驶舱">
          <el-select
            v-model="defaultPanelId"
            placeholder="默认驾驶舱（可切换为已发布大屏）"
            clearable
            filterable
            style="width: 100%"
          >
            <el-option v-for="p in publishedPanels" :key="p.id" :label="p.name" :value="String(p.id)" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="isEdit" label="状态" prop="status">
          <el-radio-group v-model="formData.status">
            <el-radio :value="1">正常</el-radio>
            <el-radio :value="0">禁用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitLoading" @click="handleSubmit"> 确定 </el-button>
      </template>
    </el-dialog>

    <!-- Reset Password Dialog：确认段（密码由系统生成，管理员不再输入） //@AI-GEN:2026-11-18 [MOD] by [GLM] CHB -->
    <el-dialog v-model="resetPwdVisible" title="重置密码" width="420px" destroy-on-close>
      <el-alert type="warning" :closable="false" show-icon class="reset-pwd-tip">
        <p>系统将为用户 <b>{{ resetPwdUserName }}</b> 生成 <b>12 位强随机密码</b>（含大小写字母、数字、特殊字符）。</p>
        <p>重置后该用户当前密码立即失效，且下次登录须先修改密码。</p>
      </el-alert>
      <template #footer>
        <el-button @click="resetPwdVisible = false">取消</el-button>
        <el-button type="primary" :loading="resetPwdLoading" @click="submitResetPwd"> 生成并重置 </el-button>
      </template>
    </el-dialog>

    <!-- Reset Password Result Dialog：生成密码一次性展示 -->
    <el-dialog v-model="resetPwdResultVisible" title="密码重置成功" width="460px" destroy-on-close @close="resetPwdResult = ''">
      <el-alert type="error" :closable="false" show-icon>
        <p>请立即复制并告知该用户新密码，<b>关闭本窗口后将无法再次查看</b>。</p>
      </el-alert>
      <div class="reset-pwd-result">
        <span class="reset-pwd-value">{{ resetPwdResult }}</span>
        <el-button type="primary" size="small" @click="copyGeneratedPwd">复制</el-button>
      </div>
      <p class="reset-pwd-note">该用户下次登录将强制要求修改密码。</p>
      <template #footer>
        <el-button type="primary" @click="resetPwdResultVisible = false">我已保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue';
import { Search, RefreshLeft, Plus, Upload, Download } from '@element-plus/icons-vue';
import {
  getUserPage,
  getUserVO,
  createUser,
  updateUser,
  deleteUser,
  resetPassword,
  updateStatus,
  importUsers,
  downloadImportTemplate,
  exportUsers
} from '@/api/user-manage';
import { getMyPublishedPanels, setPanelHomeScope } from '@/api/bi'; //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR（默认驾驶舱）
import { getRoleList } from '@/api/role';
import { getRoleGroupList } from '@/api/roleGroup';
import { getDeptTree } from '@/api/department';
import { ElMessage, ElMessageBox } from 'element-plus';
import { hasPermission, ensurePermission } from '@/utils/permission';
import { formatDateTime } from '@/utils/formatDate';
import { PASSWORD_PATTERN } from '@/utils/validators';

// Gender mapping
const genderMap = { 0: '未知', 1: '男', 2: '女' };

// Role list
const roleList = ref([]);

// Department tree data
const deptTreeData = ref([]);
const deptFlatMap = ref({});

// Search form
const searchForm = reactive({
  username: '',
  status: undefined,
  departmentId: undefined
});

// Pagination
const pageParams = reactive({
  pageNum: 1,
  pageSize: 10
});
const total = ref(0);

// Table
const tableData = ref([]);
const loading = ref(false);
const tableRef = ref(null);
// 勾选行（导出范围）：勾了只导勾选项，未勾选按当前搜索条件导出全部匹配
const selection = ref([]);
const exporting = ref(false);

// PRG-08 行级操作反馈：记录在途动作（'动作:行id'），触发按钮据此显示行级转圈并禁用同组其他按钮 //@AI-GEN:2026-11-17 [NEW] by [GLM] CHB
const rowAction = ref('');

// Dialog
const dialogVisible = ref(false);
const isEdit = ref(false);
const submitLoading = ref(false);
const formRef = ref(null);
const currentUserId = ref(null);

const formData = reactive({
  username: '',
  password: '',
  realName: '',
  phone: '',
  email: '',
  gender: 0,
  status: 1,
  departmentId: undefined,
  post: ''
});

// Selected role IDs (as array for el-select multiple)
const selectedRoleIds = ref([]);
// Selected role group IDs (as array for el-select multiple)
const selectedGroupIds = ref([]);

const formRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 2, max: 50, message: '用户名长度应在2-50个字符之间', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        const len = new Blob([value]).size;
        if (len > 100) {
          callback(new Error('用户名字节长度不能超过100字节（中文占3字节）'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    // 与后端 SysUserCreateRequest（8-128位+四类字符 @Size/@Pattern）一致，原 6 位无复杂度规则提交必被后端拒
    { pattern: PASSWORD_PATTERN, message: '至少8位，需包含大写字母、小写字母、数字和特殊字符', trigger: 'blur' }
  ],
  realName: [
    { max: 50, message: '真实姓名不能超过50个字符', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        const len = new Blob([value]).size;
        if (len > 150) {
          callback(new Error('真实姓名字节长度不能超过150字节'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ],
  phone: [
    {
      validator: (rule, value, callback) => {
        if (!value) {
          callback();
          return;
        }
        if (!/^1[3-9]\d{9}$/.test(value)) {
          callback(new Error('手机号格式不正确'));
        } else {
          callback();
        }
      },
      trigger: 'blur'
    }
  ],
  email: [
    {
      type: 'email',
      message: '邮箱格式不正确',
      trigger: 'blur'
    },
    { max: 100, message: '邮箱不能超过100个字符', trigger: 'blur' }
  ]
};

//@AI-GEN:2026-10-16 [NEW] by [GLM] ZR（默认驾驶舱选项与选择值）
const defaultPanelId = ref('');
const publishedPanels = ref([]);
async function loadPublishedPanelsForForm() {
  try {
    const res = await getMyPublishedPanels();
    publishedPanels.value = res.data || [];
  } catch (e) {
    console.error(e);
  }
}

// Reset password dialog：密码由系统生成（后端返回明文一次性展示） //@AI-GEN:2026-11-18 [MOD] by [GLM] CHB
const resetPwdVisible = ref(false);
const resetPwdLoading = ref(false);
const resetPwdUserId = ref(null);
const resetPwdUserName = ref('');
const resetPwdResultVisible = ref(false);
const resetPwdResult = ref('');

// Load role list
const loadRoleList = async () => {
  try {
    const res = await getRoleList();
    roleList.value = res.data || [];
  } catch (e) {
    console.error('Failed to load role list', e);
  }
};

// Load role group list (角色组下拉)
const roleGroupList = ref([]);
//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR 角色组下拉
const loadRoleGroupList = async () => {
  try {
    const res = await getRoleGroupList();
    roleGroupList.value = res.data || [];
  } catch (e) {
    console.error('Failed to load role group list', e);
  }
};

// Load department tree
const loadDeptTree = async () => {
  try {
    const res = await getDeptTree();
    if (res.code === 200) {
      deptTreeData.value = res.data || [];
      // Build flat map for ID->name lookup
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

// Get department name by ID
const getDeptName = deptId => {
  if (!deptId) return '-';
  return deptFlatMap.value[deptId] || '-';
};

// Map roleIds string to role names
const getRoleNames = roleIds => {
  if (!roleIds) return '-';
  const ids = String(roleIds)
    .split(',')
    .map(id => id.trim());
  const names = ids
    .map(id => {
      const role = roleList.value.find(r => String(r.id) === id);
      return role ? role.roleName : null;
    })
    .filter(Boolean);
  return names.length > 0 ? names.join(', ') : roleIds;
};

// Map groupIds string to role group names
//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
const getGroupNames = groupIds => {
  if (!groupIds) return '-';
  const ids = String(groupIds)
    .split(',')
    .map(id => id.trim());
  const names = ids
    .map(id => {
      const group = roleGroupList.value.find(g => String(g.id) === id);
      return group ? group.groupName : null;
    })
    .filter(Boolean);
  return names.length > 0 ? names.join(', ') : '-';
};

// ===== 用户详情 =====
const detailVisible = ref(false);
const detailUser = ref(null);
//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR 用户详情
const handleShowDetail = row => {
  detailUser.value = row;
  detailVisible.value = true;
};

// ===== 批量导入 =====
const importDialogVisible = ref(false);
const importing = ref(false);
const importFile = ref(null);
const importResult = ref(null);

const resetImportDialog = () => {
  importFile.value = null;
  importResult.value = null;
};

//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
const handleDownloadTemplate = async () => {
  try {
    const res = await downloadImportTemplate();
    const blob = new Blob([res], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = '用户导入模板.xlsx';
    a.click();
    URL.revokeObjectURL(url);
  } catch (e) {
    console.error('下载模板失败:', e);
    ElMessage.error('下载模板失败');
  }
};

//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR 批量导入
//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB 导入弹窗入口函数化挂权限守卫（原模板内联开弹窗无法拦截）
const openImportDialog = () => {
  if (!ensurePermission('user:add')) return;
  importDialogVisible.value = true;
};

const handleImport = async () => {
  if (!ensurePermission('user:add')) return;
  if (!importFile.value) return;
  importing.value = true;
  try {
    const formData = new FormData();
    formData.append('file', importFile.value);
    const res = await importUsers(formData);
    importResult.value = res.data;
    if (res.data?.fail === 0) {
      ElMessage.success(`导入成功：共 ${res.data.total} 行`);
    }
    fetchData();
  } catch (e) {
    console.error('导入失败:', e);
    ElMessage.error(e?.message || '导入失败');
  } finally {
    importing.value = false;
  }
};

// Fetch user page
const fetchData = async () => {
  loading.value = true;
  try {
    const params = {
      pageNum: pageParams.pageNum,
      pageSize: pageParams.pageSize,
      username: searchForm.username || undefined,
      status: searchForm.status !== undefined && searchForm.status !== '' ? searchForm.status : undefined,
      departmentId: searchForm.departmentId || undefined
    };
    const res = await getUserPage(params);
    tableData.value = res.data.records || [];
    total.value = Number(res.data.total) || 0;
    // 列表刷新（搜索/翻页/增删改）后清空勾选，避免导出已不在当前结果集中的隐藏行
    tableRef.value?.clearSelection();
  } catch (e) {
    console.error('Failed to fetch user list', e);
  } finally {
    loading.value = false;
  }
};

// Search
const handleSearch = () => {
  pageParams.pageNum = 1;
  fetchData();
};

// Reset
const handleReset = () => {
  searchForm.username = '';
  searchForm.status = undefined;
  searchForm.departmentId = undefined;
  pageParams.pageNum = 1;
  fetchData();
};

// Pagination
const handleCurrentChange = val => {
  pageParams.pageNum = val;
  fetchData();
};

const handleSizeChange = val => {
  pageParams.pageSize = val;
  pageParams.pageNum = 1;
  fetchData();
};

// ===== 导出 =====
const handleSelectionChange = rows => {
  selection.value = rows || [];
};

/**
 * 导出用户 xlsx：
 * 有勾选 → 只导出勾选行；无勾选 → 按当前搜索条件导出全部匹配用户（后端不分页）。
 * 列与列顺序由后端与列表页对齐（不含操作列）。
 */
const handleExport = async () => {
  if (!ensurePermission('user:export')) return;
  exporting.value = true;
  try {
    const ids = selection.value.map(row => row.id).filter(Boolean);
    const payload = ids.length
      ? { ids }
      : {
          username: searchForm.username || undefined,
          status: searchForm.status !== undefined && searchForm.status !== '' ? searchForm.status : undefined,
          departmentId: searchForm.departmentId || undefined
        };
    const res = await exportUsers(payload);
    const blob = res instanceof Blob ? res : new Blob([res]);
    // 后端业务失败（如无可导出数据）以 JSON 返回，blob 分支需转回提示，避免下载到一份错误 JSON
    if (blob.type && blob.type.includes('json')) {
      let message = '导出失败';
      try {
        message = JSON.parse(await blob.text())?.message || message;
      } catch {
        // 非 JSON 报文沿用默认提示
      }
      throw new Error(message);
    }
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = '用户数据.xlsx';
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
    ElMessage.success(ids.length ? `已导出 ${ids.length} 条勾选用户` : '已按当前搜索条件导出全部用户');
  } catch (e) {
    ElMessage.error(e?.message || '导出失败');
  } finally {
    exporting.value = false;
  }
};

// Reset form
const resetForm = () => {
  formData.username = '';
  formData.password = '';
  formData.realName = '';
  formData.phone = '';
  formData.email = '';
  formData.gender = 0;
  formData.status = 1;
  formData.departmentId = undefined;
  formData.post = '';
  selectedRoleIds.value = [];
  selectedGroupIds.value = [];
  currentUserId.value = null;
  isEdit.value = false;
  formRef.value?.resetFields();
};

const handleAdd = () => {
  if (!ensurePermission('user:add')) return;
  isEdit.value = false;
  defaultPanelId.value = '';
  loadPublishedPanelsForForm(); //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR（默认驾驶舱选项）
  dialogVisible.value = true;
};

// Edit
// 【等保2.0】列表 phone/email 已脱敏，编辑前拉取详情获取完整值，避免把掩码回写入库 //AI-GEN:2026-10-23 [MOD] by [GLM] CHB
// @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题53）改用 /admin/user/vo（getUserVO）：/admin/user/detail 对非本人返回
// SEC-010 脱敏数据，管理员编辑他人时掩码被回写入库；vo 接口返回未脱敏数据且后端要求 user:edit 权限，与本页编辑按钮权限一致
const handleEdit = async row => {
  if (!ensurePermission('user:edit')) return;
  // PRG-08 编辑按钮行级转圈：详情回填期间按钮 loading（豁免全局遮罩）//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
  rowAction.value = 'edit:' + row.id;
  try {
    try {
      const res = await getUserVO(row.id);
      row = res.data || row;
    } catch (e) {
      console.warn('拉取用户详情失败，使用列表数据兜底', e);
    }
    isEdit.value = true;
    currentUserId.value = row.id;
    formData.username = row.username;
    formData.realName = row.realName;
    formData.phone = row.phone;
    formData.email = row.email;
    formData.gender = row.gender ?? 0;
    formData.status = row.status ?? 1;
    formData.departmentId = row.departmentId ?? undefined;
    formData.post = row.post || '';
    // 角色ID保持为字符串，与后端 SysRoleVO.id 的 ToStringSerializer 序列化类型一致
    selectedRoleIds.value = row.roleIds
      ? String(row.roleIds)
          .split(',')
          .map(id => id.trim())
          .filter(id => id !== '')
      : [];
    selectedGroupIds.value = row.groupIds
      ? String(row.groupIds)
          .split(',')
          .map(id => id.trim())
          .filter(id => id !== '')
      : [];
    dialogVisible.value = true;
  } finally {
    rowAction.value = '';
  }
};

// Submit add/edit
const handleSubmit = async () => {
  if (!formRef.value) return;
  // 校验失败时 validate() 会 reject 字段错误对象，须在此消化，避免冒泡到全局错误页
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) return;
  submitLoading.value = true;
  try {
    if (isEdit.value) {
      await updateUser(currentUserId.value, {
        realName: formData.realName,
        phone: formData.phone,
        email: formData.email,
        gender: formData.gender,
        status: formData.status,
        roleIds: selectedRoleIds.value.join(','),
        groupIds: selectedGroupIds.value.join(','),
        departmentId: formData.departmentId || null,
        post: formData.post || null
      });
      ElMessage.success('更新成功');
    } else {
      const res = await createUser({
        username: formData.username,
        password: formData.password,
        realName: formData.realName,
        phone: formData.phone,
        email: formData.email,
        gender: formData.gender,
        roleIds: selectedRoleIds.value.join(','),
        groupIds: selectedGroupIds.value.join(','),
        departmentId: formData.departmentId || null,
        post: formData.post || null
      });
      // 默认驾驶舱：创建成功后写该用户的 USER 级首页绑定（AI-GEN:2026-10-16 [NEW] by [GLM] ZR）
      const newUserId = res.data?.id ?? res.data?.userId ?? res.data;
      if (defaultPanelId.value && newUserId) {
        try {
          await setPanelHomeScope(defaultPanelId.value, { scopeType: 'USER', targetUserId: newUserId });
        } catch (e) {
          console.error('默认驾驶舱设置失败:', e);
        }
      }
      ElMessage.success('创建成功');
    }
    dialogVisible.value = false;
    fetchData();
  } catch (e) {
    console.error('Submit failed', e);
    ElMessage.error(e?.message || '提交失败');
  } finally {
    submitLoading.value = false;
  }
};

// Delete
const handleDelete = row => {
  if (!ensurePermission('user:delete')) return;
  ElMessageBox.confirm(`确定要删除用户「${row.username}」吗？`, '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(async () => {
      // PRG-08 删除按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
      rowAction.value = 'del:' + row.id;
      try {
        await deleteUser(row.id);
        ElMessage.success('删除成功');
        fetchData();
      } catch (e) {
        console.error('Delete failed', e);
      } finally {
        rowAction.value = '';
      }
    })
    .catch(() => {});
};

// Reset password
const handleResetPwd = row => {
  if (!ensurePermission('user:reset-password')) return;
  resetPwdUserId.value = row.id;
  resetPwdUserName.value = row.realName || row.username || '';
  resetPwdVisible.value = true;
};

// 系统生成模式：不传密码，后端生成并一次性返回明文 //@AI-GEN:2026-11-18 [MOD] by [GLM] CHB
const submitResetPwd = async () => {
  resetPwdLoading.value = true;
  try {
    const res = await resetPassword(resetPwdUserId.value, {});
    resetPwdVisible.value = false;
    resetPwdResult.value = res.data || '';
    resetPwdResultVisible.value = true;
  } catch (e) {
    console.error('Reset password failed', e);
  } finally {
    resetPwdLoading.value = false;
  }
};

const copyGeneratedPwd = async () => {
  try {
    await navigator.clipboard.writeText(resetPwdResult.value);
    ElMessage.success('已复制到剪贴板');
  } catch {
    ElMessage.warning('复制失败，请手动选择复制');
  }
};

// Toggle status
const handleToggleStatus = row => {
  if (!ensurePermission('user:status')) return;
  const newStatus = row.status === 1 ? 0 : 1;
  const actionText = newStatus === 1 ? '启用' : '禁用';
  ElMessageBox.confirm(`确定要${actionText}用户「${row.username}」吗？`, '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(async () => {
      // PRG-08 启用/禁用按钮行级转圈：确认弹窗关闭后转圈（豁免全局遮罩）//@AI-GEN:2026-11-17 [MOD] by [GLM] CHB
      rowAction.value = 'status:' + row.id;
      try {
        await updateStatus(row.id, { status: newStatus });
        ElMessage.success(`${actionText}成功`);
        fetchData();
      } catch (e) {
        console.error('Toggle status failed', e);
      } finally {
        rowAction.value = '';
      }
    })
    .catch(() => {});
};

// Init
onMounted(() => {
  loadRoleList();
  loadRoleGroupList();
  loadDeptTree();
  fetchData();
});
</script>

<style scoped>
/* 页面外壳、卡片、表格、操作列、分页样式统一由全局 styles/terminal-design.css 的 .tm-page 提供 */

/* 重置密码：生成密码一次性展示 //@AI-GEN:2026-11-18 [NEW] by [GLM] CHB */
.reset-pwd-tip p {
  margin: 2px 0;
  line-height: 1.6;
}
.reset-pwd-result {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin: 14px 0;
  padding: 12px 16px;
  background: var(--el-fill-color-light, #f5f7fa);
  border: 1px dashed var(--el-border-color, #dcdfe6);
  border-radius: 6px;
}
.reset-pwd-value {
  font-family: 'Courier New', monospace;
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 1px;
  word-break: break-all;
  user-select: all;
}
.reset-pwd-note {
  margin: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary, #909399);
}
</style>
