<template>
  <el-dialog v-model="visible" title="发布驾驶舱" width="520px" :close-on-click-modal="false">
    <el-form @submit.prevent label-width="100px">
      <el-form-item label="发布范围">
        <el-radio-group v-model="publishForm.scope" @change="handleScopeChange">
          <el-radio value="ALL">全部用户</el-radio>
          <el-radio value="SELECTED">指定用户</el-radio>
          <el-radio value="ROLE">指定角色</el-radio>
          <el-radio value="ROLE_GROUP">指定角色组</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item v-if="publishForm.scope === 'SELECTED'" label="授权用户" required>
        <el-select
          v-model="publishForm.targetUserIds"
          multiple
          filterable
          remote
          :remote-method="searchPublishUsers"
          collapse-tags
          collapse-tags-tooltip
          :loading="publishUsersLoading"
          placeholder="输入用户名搜索并选择用户"
          style="width: 100%"
        >
          <el-option
            v-for="user in publishUsers"
            :key="user.id"
            :label="user.realName || user.username || String(user.id)"
            :value="String(user.id)"
          />
        </el-select>
      </el-form-item>
      <el-form-item v-if="publishForm.scope === 'ROLE'" label="授权角色" required>
        <el-select
          v-model="publishForm.targetRoleIds"
          multiple
          filterable
          collapse-tags
          collapse-tags-tooltip
          placeholder="选择可查看此驾驶舱的角色"
          style="width: 100%"
        >
          <el-option
            v-for="r in roleOptions"
            :key="r.id"
            :label="r.roleName || r.name || String(r.id)"
            :value="String(r.id)"
          />
        </el-select>
      </el-form-item>
      <el-form-item v-if="publishForm.scope === 'ROLE_GROUP'" label="授权角色组" required>
        <el-select
          v-model="publishForm.targetRoleGroupIds"
          multiple
          filterable
          collapse-tags
          collapse-tags-tooltip
          placeholder="选择可查看此驾驶舱的角色组"
          style="width: 100%"
        >
          <el-option
            v-for="g in roleGroupOptions"
            :key="g.id"
            :label="g.groupName || String(g.id)"
            :value="String(g.id)"
          />
        </el-select>
      </el-form-item>
      <el-alert
        v-if="publishForm.scope === 'ALL'"
        title="所有已登录用户都可以查看此驾驶舱。"
        type="info"
        :closable="false"
        show-icon
      />
      <el-alert
        v-if="publishForm.scope === 'ROLE'"
        title="所选角色下的用户可以查看此驾驶舱。"
        type="info"
        :closable="false"
        show-icon
      />
      <el-alert
        v-if="publishForm.scope === 'ROLE_GROUP'"
        title="所选角色组内的用户可以查看此驾驶舱。"
        type="info"
        :closable="false"
        show-icon
      />
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="publishing" @click="submitPublish">确认发布</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref, reactive, computed, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { publishPanel } from '@/api/bi';
import { getRoleGroupList } from '@/api/roleGroup';
import { getRoleList } from '@/api/role';
import { getUserPage } from '@/api/user-manage';

const props = defineProps({
  /** v-model：弹窗显隐。AI-GEN:2026-10-30 [FIX] by [GLM] ZR
   *  此前未声明 modelValue，父组件 v-model 经 $attrs 透传覆盖内部 visible：
   *  取消/确认后内部置 false 会被父级 true 盖回（取消失效、弹窗关不上） */
  modelValue: { type: Boolean, default: false },
  /** 目标大屏 ID（雪花数字符串） */
  panelId: { type: String, default: '' },
  /** 当前发布范围（回显） */
  currentScope: { type: String, default: 'ALL' }
});
const emit = defineEmits(['update:modelValue', 'published']);

const visible = computed({
  get: () => props.modelValue,
  set: v => emit('update:modelValue', v)
});
const publishing = ref(false);
const publishForm = reactive({ scope: 'ALL', targetUserIds: [], targetRoleIds: [], targetRoleGroupIds: [] });
const roleOptions = ref([]);
const roleGroupOptions = ref([]);
const publishUsers = ref([]);
const publishUsersLoading = ref(false);
let publishUsersSearchTimer = null;
let publishUsersRequestId = 0;

/** 打开时重置表单并预加载选项（AI-GEN:2026-10-16 [NEW] by [GLM] ZR） */
watch(
  () => props.modelValue,
  v => {
    if (!v) return;
    publishForm.scope = ['SELECTED', 'ROLE', 'ROLE_GROUP'].includes(props.currentScope) ? props.currentScope : 'ALL';
    publishForm.targetUserIds = [];
    publishForm.targetRoleIds = [];
    publishForm.targetRoleGroupIds = [];
    if (publishForm.scope === 'SELECTED') searchPublishUsers('');
    if (roleOptions.value.length === 0) {
      getRoleList()
        .then(res => {
          roleOptions.value = (res.data || []).filter(r => r.status === 1 || r.status === undefined);
        })
        .catch(e => console.error(e));
    }
    if (roleGroupOptions.value.length === 0) {
      getRoleGroupList()
        .then(res => {
          roleGroupOptions.value = res.data || [];
        })
        .catch(e => console.error(e));
    }
  }
);

const searchPublishUsers = (query = '') => {
  if (publishUsersSearchTimer) clearTimeout(publishUsersSearchTimer);
  const requestId = ++publishUsersRequestId;
  publishUsersLoading.value = true;
  publishUsersSearchTimer = setTimeout(async () => {
    try {
      const params = { pageNum: 1, pageSize: 200, status: 1 };
      if (query.trim()) params.username = query.trim();
      const res = await getUserPage(params);
      if (requestId !== publishUsersRequestId) return;
      const users = res.data?.records || res.data?.list || [];
      const selectedIds = new Set(publishForm.targetUserIds.map(String));
      const retainedSelections = publishUsers.value.filter(user => selectedIds.has(String(user.id)));
      publishUsers.value = [
        ...new Map([...retainedSelections, ...users].map(user => [String(user.id), user])).values()
      ];
    } catch (e) {
      if (requestId === publishUsersRequestId) {
        console.error(e);
        ElMessage.error('加载用户列表失败');
      }
    } finally {
      if (requestId === publishUsersRequestId) publishUsersLoading.value = false;
    }
  }, 250);
};

const handleScopeChange = scope => {
  if (scope === 'SELECTED') searchPublishUsers('');
};

const submitPublish = async () => {
  if (!props.panelId) return;
  if (publishForm.scope === 'SELECTED' && publishForm.targetUserIds.length === 0) {
    ElMessage.warning('指定用户发布时至少选择一位用户');
    return;
  }
  if (publishForm.scope === 'ROLE' && publishForm.targetRoleIds.length === 0) {
    ElMessage.warning('指定角色发布时至少选择一个角色');
    return;
  }
  if (publishForm.scope === 'ROLE_GROUP' && publishForm.targetRoleGroupIds.length === 0) {
    ElMessage.warning('指定角色组发布时至少选择一个角色组');
    return;
  }
  publishing.value = true;
  try {
    await publishPanel(props.panelId, {
      scope: publishForm.scope,
      targetUserIds: publishForm.scope === 'SELECTED' ? publishForm.targetUserIds : [],
      targetRoleIds: publishForm.scope === 'ROLE' ? publishForm.targetRoleIds : [],
      targetRoleGroupIds: publishForm.scope === 'ROLE_GROUP' ? publishForm.targetRoleGroupIds : []
    });
    //AI-GEN:2026-10-30 [MOD] by [GLM] ZR 成功提示交给父级（此前子组件与 Editor.onPublished 各弹一次，重复两条）
    visible.value = false;
    emit('published', { ...publishForm });
  } catch (e) {
    console.error(e);
  } finally {
    publishing.value = false;
  }
};
</script>
