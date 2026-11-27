<!-- @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S7744 去无用空对象展开、S6397 字符类单字符简写（语义不变） -->
<!-- 个人信息弹窗：查看（含性别行）→ 密码校验 → 编辑（姓名/手机号/邮箱/性别）三步态；手机→邮箱→性别 顺序两态统一 -->
<template>
  <el-dialog
    :model-value="modelValue"
    title="个人信息"
    width="460px"
    @update:model-value="onVisibleChange"
    @open="onOpen"
  >
    <!-- 查看态 -->
    <el-descriptions v-if="mode === 'view'" :column="1" border size="small">
      <el-descriptions-item label="用户名">{{ displayUser.username || '-' }}</el-descriptions-item>
      <el-descriptions-item label="姓名">{{ displayUser.realName || '-' }}</el-descriptions-item>
      <el-descriptions-item label="手机">{{ displayUser.phone || '-' }}</el-descriptions-item>
      <el-descriptions-item label="邮箱">{{ displayUser.email || '-' }}</el-descriptions-item>
      <el-descriptions-item label="性别">{{ genderText }}</el-descriptions-item>
      <el-descriptions-item label="上次登录">{{
        formatDateTime(displayUser.lastLoginTime) || '-'
      }}</el-descriptions-item>
    </el-descriptions>

    <!-- 验密态：先校验登录密码，通过后才允许编辑 -->
    <template v-else-if="mode === 'verify'">
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="修改个人信息前需验证身份"
        description="请输入当前登录密码，校验通过后可修改姓名、手机号、邮箱和性别。"
      />
      <el-form
        ref="verifyFormRef"
        :model="verifyForm"
        :rules="verifyRules"
        label-width="90px"
        style="margin-top: 16px"
        @submit.prevent
      >
        <el-form-item label="登录密码" prop="password">
          <el-input
            v-model="verifyForm.password"
            type="password"
            show-password
            maxlength="128"
            placeholder="请输入当前登录密码"
            @keyup.enter="submitVerify"
          />
        </el-form-item>
      </el-form>
    </template>

    <!-- 编辑态 -->
    <el-form
      v-else
      ref="editFormRef"
      :model="editForm"
      :rules="editRules"
      label-width="90px"
      @submit.prevent
    >
      <el-form-item label="姓名" prop="realName">
        <el-input v-model="editForm.realName" maxlength="50" placeholder="请输入姓名" />
      </el-form-item>
      <el-form-item label="手机号" prop="phone">
        <el-input v-model="editForm.phone" maxlength="20" placeholder="选填，11 位手机号" />
      </el-form-item>
      <el-form-item label="邮箱" prop="email">
        <el-input v-model="editForm.email" maxlength="100" placeholder="选填，如 name@example.com" />
      </el-form-item>
      <el-form-item label="性别" prop="gender">
        <el-select v-model="editForm.gender" style="width: 100%">
          <el-option v-for="opt in GENDER_OPTIONS" :key="opt.value" :value="opt.value" :label="opt.label" />
        </el-select>
      </el-form-item>
      <div class="profile-tip">密码校验有效期 5 分钟，超时后保存会提示重新验证。</div>
    </el-form>

    <template #footer>
      <template v-if="mode === 'view'">
        <el-button @click="close">关闭</el-button>
        <el-button type="primary" @click="startVerify">修改</el-button>
      </template>
      <template v-else-if="mode === 'verify'">
        <el-button @click="backToView">取消</el-button>
        <el-button type="primary" :loading="verifying" @click="submitVerify">下一步</el-button>
      </template>
      <template v-else>
        <el-button @click="backToView">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitEdit">保存</el-button>
      </template>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, nextTick, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { useUserStore } from '@/store/user';
import { getMyProfile, verifyProfilePassword, updateMyProfile } from '@/api/user-manage';
import { formatDateTime } from '@/utils/formatDate';

defineProps({ modelValue: Boolean });
const emit = defineEmits(['update:modelValue']);

const userStore = useUserStore();

/** 弹窗状态：view=查看 / verify=密码校验 / edit=编辑 */
const mode = ref('view');
/** 最近一次从后端拉取的本人资料，避免只依赖登录时写入 localStorage 的快照 */
const profile = ref(null);
const verifying = ref(false);
const saving = ref(false);
const verifyFormRef = ref(null);
const editFormRef = ref(null);
const verifyForm = ref({ password: '' });
const editForm = ref({ realName: '', gender: 0, phone: '', email: '' });

const GENDER_LABELS = { 0: '未知', 1: '男', 2: '女' };
const GENDER_OPTIONS = [
  { value: 1, label: '男' },
  { value: 2, label: '女' },
  { value: 0, label: '未知' }
];

// 后端最新资料优先，缺失的字段（所属单位/权限等）沿用登录快照
const displayUser = computed(() => ({ ...userStore.userInfo, ...profile.value }));
const genderText = computed(() => GENDER_LABELS[displayUser.value.gender] || '未知');

const verifyRules = {
  password: [{ required: true, message: '请输入当前登录密码', trigger: 'blur' }]
};

/** 选填项校验：留空即通过，有值才按格式校验 */
function optionalPattern(regexp, message) {
  return {
    validator: (rule, value, callback) => {
      if (!value) return callback();
      return regexp.test(value) ? callback() : callback(new Error(message));
    },
    trigger: 'blur'
  };
}

const editRules = {
  realName: [
    { required: true, message: '请输入姓名', trigger: 'blur' },
    { max: 50, message: '姓名长度不能超过50个字符', trigger: 'blur' }
  ],
  gender: [{ required: true, message: '请选择性别', trigger: 'change' }],
  phone: [optionalPattern(/^1[3-9]\d{9}$/, '手机号格式不正确')],
  email: [optionalPattern(/^[\w.%+-]+@[\w.-]+\.\w{2,}$/, '邮箱格式不正确')]
};

function onVisibleChange(visible) {
  emit('update:modelValue', visible);
  if (!visible) resetState();
}

function close() {
  emit('update:modelValue', false);
  resetState();
}

/** 关闭即回到查看态并清空密码，避免明文密码驻留在内存 */
function resetState() {
  mode.value = 'view';
  verifyForm.value = { password: '' };
  editForm.value = { realName: '', gender: 0, phone: '', email: '' };
  verifying.value = false;
  saving.value = false;
  nextTick(() => {
    verifyFormRef.value?.clearValidate?.();
    editFormRef.value?.clearValidate?.();
  });
}

async function loadProfile() {
  try {
    const res = await getMyProfile();
    if (res?.data) {
      profile.value = res.data;
    }
  } catch (e) {
    // 拉取失败不阻断查看（回退用登录快照），仅记录便于排查
    console.error('加载个人信息失败:', e);
  }
}

function onOpen() {
  mode.value = 'view';
  verifyForm.value = { password: '' };
  editForm.value = { realName: '', gender: 0, phone: '', email: '' };
  loadProfile();
}

function startVerify() {
  mode.value = 'verify';
  verifyForm.value = { password: '' };
  nextTick(() => verifyFormRef.value?.clearValidate?.());
}

function backToView() {
  mode.value = 'view';
  verifyForm.value = { password: '' };
}

/** 用当前展示数据回填编辑表单 */
function fillEditForm() {
  const src = displayUser.value;
  editForm.value = {
    realName: src.realName || '',
    gender: src.gender === 0 || src.gender === 1 || src.gender === 2 ? src.gender : 0,
    phone: src.phone || '',
    email: src.email || ''
  };
  nextTick(() => editFormRef.value?.clearValidate?.());
}

async function submitVerify() {
  const form = verifyFormRef.value;
  if (!form || verifying.value) return;
  const valid = await form.validate().catch(() => false);
  if (!valid) return;
  verifying.value = true;
  try {
    await verifyProfilePassword(verifyForm.value.password);
    // 校验通过后立即清掉内存中的明文密码，后续保存依赖服务端签发的短时凭据
    verifyForm.value.password = '';
    fillEditForm();
    mode.value = 'edit';
  } catch (e) {
    // 密码错误/超限提示由 request.js 统一弹出，这里只记录
    console.error('个人信息密码校验失败:', e);
  } finally {
    verifying.value = false;
  }
}

async function submitEdit() {
  const form = editFormRef.value;
  if (!form || saving.value) return;
  const valid = await form.validate().catch(() => false);
  if (!valid) return;
  saving.value = true;
  try {
    const res = await updateMyProfile({
      realName: editForm.value.realName.trim(),
      gender: editForm.value.gender,
      phone: editForm.value.phone.trim(),
      email: editForm.value.email.trim()
    });
    const latest = res?.data || {};
    if (latest.id) {
      profile.value = latest;
    }
    // 顶栏姓名/头像与刷新后的登录快照都读 store，必须同步持久化
    const patch = {};
    ['realName', 'gender', 'phone', 'email'].forEach(key => {
      if (latest[key] !== undefined) patch[key] = latest[key];
    });
    userStore.updateUserProfile(patch);
    ElMessage.success('个人信息已更新');
    mode.value = 'view';
  } catch (e) {
    console.error('保存个人信息失败:', e);
    // 编辑凭据过期（后端 403「密码校验已失效」）：退回验密步骤重新验证
    if (e?.code === 403 && String(e.message || '').includes('校验已失效')) {
      backToView();
      startVerify();
    }
  } finally {
    saving.value = false;
  }
}
</script>

<style scoped>
.profile-tip {
  margin-top: -4px;
  font-size: 12px;
  line-height: 18px;
  color: var(--ai-text-secondary, #909399);
}
</style>
