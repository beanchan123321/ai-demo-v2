<template>
  <div class="change-pwd-container">
    <el-card class="pwd-card" shadow="never">
      <div class="pwd-header">
        <el-icon :size="36" color="var(--ai-color-warning-strong)"><WarningFilled /></el-icon>
        <h2>初次登录，请修改密码</h2>
        <p style="color: var(--ai-text-secondary)">为保障账号安全，使用初始密码登录后必须修改密码</p>
      </div>
      <el-form @submit.prevent ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="旧密码" prop="oldPassword">
          <el-input v-model="form.oldPassword" type="password" show-password placeholder="当前使用的密码" />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input
            v-model="form.newPassword"
            type="password"
            show-password
            placeholder="至少8位，含大小写字母、数字和特殊字符"
          />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input v-model="form.confirmPassword" type="password" show-password placeholder="再次输入新密码" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" style="width: 100%" :loading="loading" @click="handleChange"
            >确认修改并重新登录</el-button>
        </el-form-item>
        <el-form-item>
          <el-button link type="info" style="width: 100%" @click="handleLogout">暂不修改，退出登录</el-button>
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<script setup>
import { ref, reactive } from 'vue';
import { notifySuccess, notifyError } from '@web/shared/utils/notify';
import { WarningFilled } from '@element-plus/icons-vue';
import { changePassword } from '@web/shared/src/api/user-manage';
import { useUserStore } from '@web/shared/src/store/user';
import { setMustChangePwd } from '@web/shared/src/utils/authStorage';
import { PASSWORD_PATTERN } from '@web/shared/src/utils/validators';

const userStore = useUserStore();
const formRef = ref(null);
const loading = ref(false);

const pwdPattern = PASSWORD_PATTERN;

const form = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' });
const rules = {
  oldPassword: [{ required: true, message: '请输入旧密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { pattern: pwdPattern, message: '至少8位，需包含大小写字母、数字和特殊字符', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (rule, value, callback) => {
        if (value !== form.newPassword) callback(new Error('两次输入的新密码不一致'));
        else callback();
      },
      trigger: 'blur'
    }
  ]
};

async function handleChange() {
  await formRef.value.validate(async valid => {
    if (!valid) return;
    loading.value = true;
    try {
      const id = userStore.userInfo?.id;
      await changePassword(id, {
        oldPassword: form.oldPassword,
        newPassword: form.newPassword
      });
      notifySuccess('密码修改成功，请使用新密码重新登录');
      setMustChangePwd(false);
      userStore.logout();
    } catch (e) {
      notifyError(e?.message || '修改失败');
    } finally {
      loading.value = false;
    }
  });
}

function handleLogout() {
  setMustChangePwd(false);
  userStore.logout();
}
</script>

<style scoped>
.change-pwd-container {
  display: flex;
  justify-content: center;
  align-items: center;
  min-height: 100vh;
  min-height: 100dvh;
  padding: 16px;
  background: var(--ai-bg-editor);
}
.pwd-card {
  width: min(480px, 100%);
  padding: 10px 16px;
}
@media (max-width: 767.98px) {
  .pwd-card {
    padding: 8px 4px;
  }
  .pwd-card :deep(.el-form-item) {
    display: flex;
    flex-direction: column;
    align-items: stretch;
  }
  .pwd-card :deep(.el-form-item__label) {
    width: auto !important;
    justify-content: flex-start;
    text-align: left;
    margin-bottom: 6px;
  }
  .pwd-card :deep(.el-form-item__content) {
    margin-left: 0 !important;
  }
}
.pwd-header {
  text-align: center;
  margin-bottom: 20px;
}
.pwd-header h2 {
  margin: 10px 0 6px;
  font-size: 20px;
  color: var(--ai-text-primary);
}
</style>
