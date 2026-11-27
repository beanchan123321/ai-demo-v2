<!--@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar 整改：S2486 忽略异常补注释；S2486 catch 内 console.warn 实际处理异常（原注释规则不识别）-->
<!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 存量清偿：行/字段权限表格行内「保存」「删除」按钮补行级 :loading（row._saving/row._deleting），配合 api 层豁免全局遮罩-->
<!--@AI-GEN:2026-11-17 [FIX] by [GLM] CHB OCR：loadPermissions 补请求序号+数据集固定捕获+清空时清旧表并复位 loading-->
<!--@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 行/字段权限配置页补齐权限门控（原整页零权限码）：行操作挂 bi:permission:row、字段操作挂 bi:permission:field，按钮 v-if + handler ensurePermission 双保险-->
<template>
  <div class="permission-page">
    <div class="page-header">
      <h2>数据权限配置</h2>
      <div class="header-actions">
        <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（数据集选项加载局部 loading）-->
        <el-select
          v-model="selectedDatasetId"
          placeholder="选择数据集"
          filterable
          :loading="datasetOptionsLoading"
          @change="loadPermissions"
          style="width: 240px"
        >
          <el-option v-for="ds in datasets" :key="ds.id" :label="ds.name" :value="ds.id" />
        </el-select>
      </div>
    </div>

    <div v-if="!selectedDatasetId" class="empty-state">
      <el-empty description="请先选择一个数据集" :image-size="120" />
    </div>

    <div v-else class="permission-content">
      <!-- 行级权限 -->
      <el-card shadow="never" class="perm-card">
        <template #header>
          <div class="card-header">
            <span>行级权限（数据过滤）</span>
            <el-button type="primary" size="small" @click="addRowPerm" v-if="hasPermission('bi:permission:row')"
              ><el-icon><Plus /></el-icon>添加规则</el-button>
          </div>
        </template>
        <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（行权限列表局部 loading）-->
        <el-table v-loading="rowLoading" :data="rowPermissions" size="small" stripe>
          <el-table-column label="目标类型" width="100">
            <template #default="{ row }">
              <el-select v-model="row.targetType" size="small" style="width: 80px">
                <el-option label="用户" value="user" />
                <el-option label="角色" value="role" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="目标ID" width="160">
            <template #default="{ row }">
              <el-input v-model="row.targetId" size="small" placeholder="用户/角色ID" style="width: 140px" />
            </template>
          </el-table-column>
          <el-table-column label="过滤字段" min-width="120" show-overflow-tooltip>
            <template #default="{ row }">
              <el-select v-model="row.fieldName" size="small" filterable style="width: 100%">
                <el-option v-for="f in datasetFields" :key="f.id" :label="f.name" :value="f.originName || f.name" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="操作符" width="120">
            <template #default="{ row }">
              <el-select v-model="row.operator" size="small" style="width: 100px">
                <el-option label="等于" value="eq" />
                <el-option label="不等于" value="neq" />
                <el-option label="包含" value="in" />
                <el-option label="不包含" value="notin" />
                <el-option label="模糊匹配" value="like" />
                <el-option label="范围" value="between" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="过滤值" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">
              <el-input v-model="row.filterValue" size="small" placeholder="值（多值逗号分隔，范围用逗号分隔上下限）" />
            </template>
          </el-table-column>
          <el-table-column label="启用" width="60" align="center">
            <template #default="{ row }">
              <el-switch v-model="row.enabled" :active-value="1" :inactive-value="0" size="small" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120" align="center">
            <template #default="{ row, $index }">
              <!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 行内保存/删除期间转圈（row._saving/row._deleting）-->
              <el-button
                link
                type="primary"
                size="small"
                :loading="row._saving"
                @click="saveRowPerm(row)"
                v-if="hasPermission('bi:permission:row')"
                >保存</el-button>
              <el-button
                link
                type="danger"
                size="small"
                :loading="row._deleting"
                @click="removeRowPerm($index, row)"
                v-if="hasPermission('bi:permission:row')"
                >删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>

      <!-- 字段级权限 -->
      <el-card shadow="never" class="perm-card" style="margin-top: 16px">
        <template #header>
          <div class="card-header">
            <span>字段级权限（隐藏/脱敏）</span>
            <el-button type="primary" size="small" @click="addFieldPerm" v-if="hasPermission('bi:permission:field')"
              ><el-icon><Plus /></el-icon>添加规则</el-button>
          </div>
        </template>
        <!--@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（字段权限列表局部 loading，getDatasetFields 字段列表共用此 loading 上下文）-->
        <el-table v-loading="fieldLoading" :data="fieldPermissions" size="small" stripe>
          <el-table-column label="字段" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">
              <el-select v-model="row.fieldName" size="small" filterable style="width: 100%">
                <el-option v-for="f in datasetFields" :key="f.id" :label="f.name" :value="f.originName || f.name" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="目标类型" width="100">
            <template #default="{ row }">
              <el-select v-model="row.targetType" size="small" style="width: 80px">
                <el-option label="用户" value="user" />
                <el-option label="角色" value="role" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="目标ID" width="160">
            <template #default="{ row }">
              <el-input v-model="row.targetId" size="small" placeholder="用户/角色ID" style="width: 140px" />
            </template>
          </el-table-column>
          <el-table-column label="权限" width="120">
            <template #default="{ row }">
              <el-select v-model="row.permission" size="small" style="width: 100px">
                <el-option label="隐藏" value="hidden" />
                <el-option label="脱敏" value="masked" />
                <el-option label="可见" value="visible" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="脱敏规则" width="120" v-if="fieldPermissions.some(fp => fp.permission === 'masked')">
            <template #default="{ row }">
              <el-select
                v-if="row.permission === 'masked'"
                v-model="row.maskRule"
                size="small"
                clearable
                style="width: 100px"
              >
                <el-option label="手机号" value="phone" />
                <el-option label="邮箱" value="email" />
                <el-option label="身份证" value="idcard" />
              </el-select>
              <span v-else>—</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120" align="center">
            <template #default="{ row, $index }">
              <!--@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 行内保存/删除期间转圈（row._saving/row._deleting）-->
              <el-button
                link
                type="primary"
                size="small"
                :loading="row._saving"
                @click="saveFieldPerm(row)"
                v-if="hasPermission('bi:permission:field')"
                >保存</el-button>
              <el-button
                link
                type="danger"
                size="small"
                :loading="row._deleting"
                @click="removeFieldPerm($index, row)"
                v-if="hasPermission('bi:permission:field')"
                >删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  listRowPermissions,
  saveRowPermission,
  deleteRowPermission,
  listFieldPermissions,
  saveFieldPermission,
  deleteFieldPermission
} from '@/api/bi';
import { getDatasetPage, getDatasetFields } from '@/api/warehouse';
import { fetchAllPages } from '@/utils/fetchAllPages';
//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB 引入权限工具（码源 zz-20261105-bi-api-paths.sql）
import { hasPermission, ensurePermission } from '@/utils/permission';

const datasets = ref([]);
const selectedDatasetId = ref(null);
const datasetFields = ref([]);
const rowPermissions = ref([]);
const fieldPermissions = ref([]);
//@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（数据集下拉/行权限表/字段权限表局部 loading）
const datasetOptionsLoading = ref(false);
const rowLoading = ref(false);
const fieldLoading = ref(false);

const loadDatasets = async () => {
  datasetOptionsLoading.value = true;
  try {
    const { records } = await fetchAllPages(getDatasetPage);
    datasets.value = records;
  } catch (e) {
    console.error(e);
  } finally {
    datasetOptionsLoading.value = false;
  }
};

let permLoadSeq = 0;
const loadPermissions = async () => {
  if (!selectedDatasetId.value) {
    // 数据集被清空：同步清掉旧数据，避免残留上一个数据集的行/字段权限
    rowPermissions.value = [];
    fieldPermissions.value = [];
    datasetFields.value = [];
    rowLoading.value = false;
    fieldLoading.value = false;
    return;
  }
  // 快速切换数据集时用序号丢弃过期响应，loading 也只由最后一次请求复位（OCR medium）
  const datasetId = selectedDatasetId.value;
  const seq = ++permLoadSeq;
  //@AI-GEN:2026-11-17 [MOD] by [GLM] ZCH - PRG-07 补局部反馈+豁免（行/字段权限查询局部 loading；getDatasetFields 与 fieldLoading 同批覆盖）
  rowLoading.value = true;
  fieldLoading.value = true;
  try {
    // 行/字段权限是两套独立权限码：只查当前用户有权的一项，避免 Promise.all 被另一侧的 403 整体击穿
    const canRow = hasPermission('bi:permission:row');
    const canField = hasPermission('bi:permission:field');
    const [rowRes, fieldRes, fieldsRes] = await Promise.all([
      canRow ? listRowPermissions(datasetId) : Promise.resolve({ data: [] }),
      canField ? listFieldPermissions(datasetId) : Promise.resolve({ data: [] }),
      getDatasetFields(datasetId)
    ]);
    if (seq !== permLoadSeq) return; // 已切换到别的数据集：丢弃过期响应
    rowPermissions.value = rowRes.data || [];
    fieldPermissions.value = fieldRes.data || [];
    datasetFields.value = (fieldsRes.data || []).filter(f => f.checked !== 0);
  } catch (e) {
    console.error(e);
  } finally {
    if (seq === permLoadSeq) {
      rowLoading.value = false;
      fieldLoading.value = false;
    }
  }
};

const addRowPerm = () => {
  if (!ensurePermission('bi:permission:row')) return;
  rowPermissions.value.push({
    targetType: 'user',
    targetId: null,
    fieldName: '',
    operator: 'eq',
    filterValue: '',
    enabled: 1,
    _isNew: true
  });
};

const saveRowPerm = async row => {
  if (!ensurePermission('bi:permission:row')) return;
  if (!row.targetId || !row.fieldName || !row.filterValue) return ElMessage.warning('请填写完整');
  //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 行内保存按钮转圈
  row._saving = true;
  try {
    await saveRowPermission({
      ...row,
      targetId: String(row.targetId || '').trim(),
      datasetId: selectedDatasetId.value,
      _isNew: undefined
    });
    ElMessage.success('已保存');
    row._isNew = false;
    await loadPermissions();
  } catch (e) {
    console.warn('[bi-permission] 行权限保存失败', e);
    // 保存失败仅提示（拦截器已输出错误详情），行保持原状态待重试
    ElMessage.error('保存失败');
  } finally {
    row._saving = false;
  }
};

const removeRowPerm = async (idx, row) => {
  if (!ensurePermission('bi:permission:row')) return;
  try {
    await ElMessageBox.confirm('删除此行权限规则？', '确认', { type: 'warning' });
  } catch (e) {
    if (e !== 'cancel') console.error(e);
    return;
  }
  //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 确认框关闭后行删除按钮转圈
  row._deleting = true;
  try {
    if (row.id && !row._isNew) await deleteRowPermission(row.id);
    rowPermissions.value.splice(idx, 1);
    ElMessage.success('已删除');
  } catch (e) {
    console.error(e);
  } finally {
    row._deleting = false;
  }
};

const addFieldPerm = () => {
  if (!ensurePermission('bi:permission:field')) return;
  fieldPermissions.value.push({
    targetType: 'user',
    targetId: null,
    fieldName: '',
    permission: 'hidden',
    maskRule: null,
    _isNew: true
  });
};

const saveFieldPerm = async row => {
  if (!ensurePermission('bi:permission:field')) return;
  if (!row.targetId || !row.fieldName) return ElMessage.warning('请填写完整');
  //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 行内保存按钮转圈
  row._saving = true;
  try {
    await saveFieldPermission({
      ...row,
      targetId: String(row.targetId || '').trim(),
      datasetId: selectedDatasetId.value,
      _isNew: undefined
    });
    ElMessage.success('已保存');
    row._isNew = false;
    await loadPermissions();
  } catch (e) {
    console.warn('[bi-permission] 字段权限保存失败', e);
    // 保存失败仅提示（拦截器已输出错误详情），行保持原状态待重试
    ElMessage.error('保存失败');
  } finally {
    row._saving = false;
  }
};

const removeFieldPerm = async (idx, row) => {
  if (!ensurePermission('bi:permission:field')) return;
  try {
    await ElMessageBox.confirm('删除此字段权限？', '确认', { type: 'warning' });
  } catch (e) {
    if (e !== 'cancel') console.error(e);
    return;
  }
  //@AI-GEN:2026-11-17 [MOD] by [GLM] CHB PRG-08 确认框关闭后行删除按钮转圈
  row._deleting = true;
  try {
    if (row.id && !row._isNew) await deleteFieldPermission(row.id);
    fieldPermissions.value.splice(idx, 1);
    ElMessage.success('已删除');
  } catch (e) {
    console.error(e);
  } finally {
    row._deleting = false;
  }
};

onMounted(() => {
  loadDatasets();
});
</script>

<style scoped>
.permission-page {
  padding: 20px;
}
.page-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}
.page-header h2 {
  margin: 0;
  font-size: 18px;
}
.empty-state {
  padding: 60px 0;
}
.perm-card {
  border-radius: 8px;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
</style>
