<template>
  <el-drawer
    :model-value="modelValue"
    @update:model-value="$emit('update:modelValue', $event)"
    title="分享驾驶舱" size="min(92vw, 560px)"
    append-to-body
   class="ai-drawer">
    <el-tabs v-model="activeTab">
      <!-- 公开链接 -->
      <el-tab-pane label="公开链接" name="link">
        
        <div class="link-section" v-loading="linkLoading">
          <el-form @submit.prevent label-width="80px" size="small">
            <el-form-item label="启用链接">
              
              <el-switch v-model="linkEnabled" :loading="linkSaving" @change="toggleLink" />
            </el-form-item>
            <el-form-item label="访问密码">
              <el-switch v-model="linkPwdEnabled" :loading="linkSaving" @change="updateLink" />
            </el-form-item>
            
            <el-form-item label="密码" v-if="linkPwdEnabled">
              <el-input
                v-model="linkPwd"
                type="password"
                show-password
                :placeholder="linkData?.pwdSet ? '留空保持原密码' : '设置访问密码'"
                style="width: 200px"
                maxlength="72"
              />
              <el-button type="primary" size="small" :loading="linkSaving" @click="updateLink" style="margin-left: 8px"
                >保存</el-button>
              <span class="expire-hint" style="margin-left: 8px">至少 8 位</span>
            </el-form-item>
            <el-form-item label="有效期">
              <el-input-number v-model="linkExpireDays" :min="1" :max="90" size="small" style="width: 120px" />
              <span class="expire-hint">天（最长 90，保存后刷新）</span>
              <span class="expire-at" v-if="linkData?.expireTime">至 {{ formatDateTime(linkData.expireTime) }}</span>
            </el-form-item>
            <el-form-item label="链接地址" v-if="linkData">
              <div class="link-url-box">
                <el-input :model-value="fullLinkUrl" readonly>
                  <template #append>
                    <el-button @click="copyLink">复制</el-button>
                  </template>
                </el-input>
              </div>
            </el-form-item>
          </el-form>
        </div>
      </el-tab-pane>

      <!-- 按用户分享 -->
      <el-tab-pane label="按用户" name="user">
        <div class="share-section">
          <div class="share-add">
            
            <el-select
              v-model="selectedUserIds"
              multiple
              filterable
              placeholder="选择用户"
              style="width: 70%"
              :loading="membersLoading"
            >
              <el-option v-for="u in userList" :key="u.id" :label="u.realName || u.username" :value="u.id" />
            </el-select>
            <el-button
              type="primary"
              size="small"
              :loading="sharing"
              :disabled="selectedUserIds.length === 0"
              @click="doShare('user')"
              >分享</el-button>
          </div>
          
          <el-table v-loading="sharesLoading" :data="userShares" size="small" style="margin-top: 12px" empty-text="暂无分享">
            <el-table-column label="用户" min-width="120">
              <template #default="{ row }">{{ row.targetName || row.targetId }}</template>
            </el-table-column>
            <el-table-column label="分享时间" width="170">
              <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="80">
              <template #default="{ row }">
                
                <el-button link type="danger" size="small" :loading="unsharingId === row.id" @click="doUnshare(row.id)"
                  >取消</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <!-- 按角色分享 -->
      <el-tab-pane label="按角色" name="role">
        <div class="share-section">
          <div class="share-add">
            
            <el-select
              v-model="selectedRoleIds"
              multiple
              filterable
              placeholder="选择角色"
              style="width: 70%"
              :loading="membersLoading"
            >
              <el-option v-for="r in roleList" :key="r.id" :label="r.roleName" :value="r.id" />
            </el-select>
            <el-button
              type="primary"
              size="small"
              :loading="sharing"
              :disabled="selectedRoleIds.length === 0"
              @click="doShare('role')"
              >分享</el-button>
          </div>
          
          <el-table v-loading="sharesLoading" :data="roleShares" size="small" style="margin-top: 12px" empty-text="暂无分享">
            <el-table-column label="角色" min-width="120">
              <template #default="{ row }">{{ row.targetName || row.targetId }}</template>
            </el-table-column>
            <el-table-column label="分享时间" width="170">
              <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="80">
              <template #default="{ row }">
                <el-button link type="danger" size="small" :loading="unsharingId === row.id" @click="doUnshare(row.id)"
                  >取消</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>
    </el-tabs>
  </el-drawer>
</template>

<script setup>
import { ref, computed, watch } from 'vue';
import { notifySuccess, notifyError, notifyWarning } from '@web/shared/utils/notify';
import { formatDateTime } from '@web/shared/src/utils/formatDate';
import { copyText } from '@web/shared/src/utils/clipboard';
import { getOrCreateLink, getLink, getPanelShares, sharePanel, unsharePanel } from '@web/shared/src/api/bi';
import request from '@web/shared/src/utils/request';

const props = defineProps({
  modelValue: Boolean,
  panelId: [String, Number]
});
defineEmits(['update:modelValue']);

const activeTab = ref('link');
const linkData = ref(null);
const linkEnabled = ref(false);
const linkPwdEnabled = ref(false);
const linkPwd = ref('');
// 【等保2.0】链接有效期（天）：后端默认 30、上限 90，到期自动拒绝公开访问
const linkExpireDays = ref(30);
const shareList = ref([]);
const selectedUserIds = ref([]);
const selectedRoleIds = ref([]);
const userList = ref([]);
const roleList = ref([]);
const linkLoading = ref(false);
const sharesLoading = ref(false);
const membersLoading = ref(false);
const linkSaving = ref(false);
const sharing = ref(false);
const unsharingId = ref(null);

const userShares = computed(() => shareList.value.filter(s => s.targetType === 'user'));
const roleShares = computed(() => shareList.value.filter(s => s.targetType === 'role'));
const fullLinkUrl = computed(() => {
  if (!linkData.value) return '';
  return `${window.location.origin}/bi/view/${linkData.value.token}`;
});

const loadData = async () => {
  if (!props.panelId) return;
  // 加载链接
  linkLoading.value = true;
  try {
    const res = await getLink(props.panelId);
    if (res.data) {
      linkData.value = res.data;
      linkEnabled.value = res.data.valid === 1;
      linkPwdEnabled.value = res.data.enablePwd === 1;
      // 【等保2.0】密码哈希不回传（pwdSet 仅标记是否已设置），编辑时留空表示保持原密码
      linkPwd.value = '';
      // 迁移的旧链接没有创建者快照：用当前登录用户重建快照并轮换公开 token。
      if (res.data.contextReady === false) {
        const refreshed = await getOrCreateLink(props.panelId, {
          valid: linkEnabled.value ? 1 : 0,
          enablePwd: linkPwdEnabled.value ? 1 : 0,
          pwd: '',
          expireDays: linkExpireDays.value
        });
        linkData.value = refreshed.data;
      }
    }
  } catch { /* 刷新失败沿用当前链接信息，不阻断对话框 */ } finally {
    linkLoading.value = false;
  }
  // 加载分享列表
  sharesLoading.value = true;
  try {
    const res = await getPanelShares(props.panelId);
    shareList.value = res.data || [];
  } catch (e) {
    console.error('加载分享列表失败:', e);
  } finally {
    sharesLoading.value = false;
  }
  // 加载用户列表
  membersLoading.value = true;
  try {
    const res = await request({
      url: '/admin/user/page',
      method: 'post',
      data: { pageNum: 1, pageSize: 200 },
      processing: false
    });
    userList.value = res.data?.records || res.data?.list || [];
  } catch (e) {
    console.error('加载成员用户列表失败:', e);
  } finally {
    membersLoading.value = false;
  }
  // 加载角色列表
  membersLoading.value = true;
  try {
    const res = await request({
      url: '/admin/role/page',
      method: 'post',
      data: { pageNum: 1, pageSize: 100 },
      processing: false
    });
    roleList.value = res.data?.records || res.data?.list || [];
  } catch (e) {
    console.error('加载成员角色列表失败:', e);
  } finally {
    membersLoading.value = false;
  }
};

// 前置校验：开启密码保护时后端强制 ≥8 位（LinkServiceImpl.assertPasswordStrength），前端提前拦截给出行内提示
const ensurePwdValid = () => {
  if (!linkPwdEnabled.value) return true;
  if (!linkPwd.value && !linkData.value?.pwdSet) {
    notifyWarning('请先设置访问密码（至少 8 位）');
    return false;
  }
  if (linkPwd.value && linkPwd.value.length < 8) {
    notifyWarning('访问密码至少 8 位');
    return false;
  }
  return true;
};

const toggleLink = async () => {
  if (!ensurePwdValid()) {
    // 校验失败回滚开关展示态，避免 UI 与后端状态不一致
    linkEnabled.value = linkData.value?.valid === 1;
    linkPwdEnabled.value = linkData.value?.enablePwd === 1;
    return;
  }
  linkSaving.value = true;
  try {
    const res = await getOrCreateLink(props.panelId, {
      valid: linkEnabled.value ? 1 : 0,
      enablePwd: linkPwdEnabled.value ? 1 : 0,
      pwd: linkPwd.value,
      expireDays: linkExpireDays.value
    });
    linkData.value = res.data;
    notifySuccess(linkEnabled.value ? '公开链接已启用' : '公开链接已关闭');
  } catch (e) {
    console.error(e);
  } finally {
    linkSaving.value = false;
  }
};

const updateLink = async () => {
  if (!ensurePwdValid()) return;
  linkSaving.value = true;
  try {
    const res = await getOrCreateLink(props.panelId, {
      valid: linkEnabled.value ? 1 : 0,
      enablePwd: linkPwdEnabled.value ? 1 : 0,
      pwd: linkPwd.value,
      expireDays: linkExpireDays.value
    });
    linkData.value = res.data;
    linkPwd.value = '';
    notifySuccess('链接设置已更新');
  } catch (e) {
    console.error(e);
  } finally {
    linkSaving.value = false;
  }
};

const copyLink = async () => {
  try {
    await copyText(fullLinkUrl.value);
    notifySuccess('链接已复制');
  } catch (e) {
    console.error(e);
    notifyWarning('复制失败，请手动复制');
  }
};

const doShare = async targetType => {
  const ids = targetType === 'user' ? selectedUserIds.value : selectedRoleIds.value;
  if (!ids.length) return;
  sharing.value = true;
  try {
    await sharePanel({ panelId: props.panelId, targetType, targetIds: ids });
    notifySuccess('分享成功');
    if (targetType === 'user') selectedUserIds.value = [];
    else selectedRoleIds.value = [];
    // 刷新列表
    sharesLoading.value = true;
    try {
      const res = await getPanelShares(props.panelId);
      shareList.value = res.data || [];
    } finally {
      sharesLoading.value = false;
    }
  } catch (e) {
    console.error(e);
    notifyError('分享失败');
  } finally {
    sharing.value = false;
  }
};

const doUnshare = async id => {
  unsharingId.value = id;
  try {
    await unsharePanel(id);
    shareList.value = shareList.value.filter(s => s.id !== id);
    notifySuccess('已取消分享');
  } catch (e) {
    console.error(e);
  } finally {
    unsharingId.value = null;
  }
};

watch(
  () => props.modelValue,
  val => {
    if (val) loadData();
  }
);
</script>

<style scoped>
.link-section {
  padding: 8px 0;
}
.link-url-box {
  width: 100%;
}
.expire-hint {
  margin-left: 8px;
  color: var(--ai-text-secondary);
  font-size: var(--ai-font-size-xs);
}
.expire-at {
  margin-left: 8px;
  color: var(--ai-color-warning-strong);
  font-size: var(--ai-font-size-xs);
}
.share-section {
  padding: 8px 0;
}
.share-add {
  display: flex;
  gap: 8px;
  align-items: center;
}
</style>
