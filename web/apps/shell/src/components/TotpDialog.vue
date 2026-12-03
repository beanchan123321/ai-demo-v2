<template>
  <el-drawer
    :model-value="modelValue"
    title="双因素认证（TOTP）" size="min(92vw, 420px)"
    @update:model-value="$emit('update:modelValue', $event)"
    @open="loadStatus"
   class="ai-drawer">
    <!-- 已启用：可停用 -->
    <template v-if="enabled && !binding">
      <el-alert
        type="success"
        :closable="false"
        show-icon
        title="已启用双因素认证"
        description="登录时除账号密码外还需输入验证器动态码（第二鉴别因素）。"
      />
      <el-form @submit.prevent label-width="90px" style="margin-top: 16px">
        <el-form-item label="动态码">
          <el-input v-model="code" placeholder="输入当前 6 位动态码" maxlength="6" />
        </el-form-item>
      </el-form>
      <el-button type="danger" plain :loading="loading" @click="disable">停用双因素</el-button>
    </template>

    <!-- 绑定流程：扫码 → 输入动态码确认 -->
    <template v-else-if="binding">
      <el-steps :active="0" simple style="margin-bottom: 16px">
        <el-step title="扫码绑定" />
        <el-step title="验证启用" />
      </el-steps>
      <div class="qr-box">
        <img v-if="qrDataUrl" :src="qrDataUrl" alt="TOTP 绑定二维码" />
        <div class="secret-text">
          无法扫码？手动输入密钥：
          <code>{{ secret }}</code>
        </div>
      </div>
      <el-form @submit.prevent label-width="90px" style="margin-top: 8px">
        <el-form-item label="动态码">
          <el-input v-model="code" placeholder="输入验证器显示的 6 位动态码" maxlength="6" @keyup.enter="enable" />
        </el-form-item>
      </el-form>
      <el-button type="primary" :loading="loading" @click="enable">验证并启用</el-button>
    </template>

    <!-- 未启用：引导开启 -->
    <template v-else>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="未启用双因素认证"
        description="启用后登录需要「账号密码 + 验证器动态码」两个因素（等保三级要求），推荐管理员账号开启。支持 Google Authenticator、阿里云身份宝等标准 TOTP 应用。"
      />
      <el-button type="primary" style="margin-top: 16px" :loading="loading" @click="bind">开始绑定</el-button>
    </template>
  </el-drawer>
</template>

<script setup>
import { ref } from 'vue';
import QRCode from 'qrcode';
import { notifySuccess, notifyError, notifyWarning } from '@web/shared/utils/notify';
import { totpStatus, totpBind, totpEnable, totpDisable } from '@web/shared/src/api/user';

defineProps({ modelValue: Boolean });
defineEmits(['update:modelValue']);

const enabled = ref(false);
const binding = ref(false);
const loading = ref(false);
const code = ref('');
const secret = ref('');
const qrDataUrl = ref('');

async function loadStatus() {
  try {
    const res = await totpStatus();
    enabled.value = !!res.data?.enabled;
    binding.value = false;
    code.value = '';
  } catch (e) {
    console.warn('TOTP 状态查询失败', e);
  }
}

async function bind() {
  loading.value = true;
  try {
    const res = await totpBind();
    secret.value = res.data?.secret || '';
    qrDataUrl.value = await QRCode.toDataURL(res.data?.otpauthUrl || '', { width: 180, margin: 1 });
    binding.value = true;
    code.value = '';
  } catch (e) {
    notifyError(e?.message || '绑定失败');
  } finally {
    loading.value = false;
  }
}

async function enable() {
  if (!/^\d{6}$/.test(code.value)) {
    notifyWarning('请输入 6 位动态码');
    return;
  }
  loading.value = true;
  try {
    await totpEnable(code.value);
    notifySuccess('双因素认证已启用');
    enabled.value = true;
    binding.value = false;
    code.value = '';
  } catch (e) {
    notifyError(e?.message || '动态码错误');
  } finally {
    loading.value = false;
  }
}

async function disable() {
  if (!/^\d{6}$/.test(code.value)) {
    notifyWarning('请输入当前动态码以确认停用');
    return;
  }
  loading.value = true;
  try {
    await totpDisable(code.value);
    notifySuccess('双因素认证已停用');
    enabled.value = false;
    code.value = '';
  } catch (e) {
    notifyError(e?.message || '动态码错误');
  } finally {
    loading.value = false;
  }
}
</script>

<style scoped>
.qr-box {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}
.secret-text {
  font-size: 12px;
  color: var(--ai-text-secondary);
  word-break: break-all;
  text-align: center;
}
.secret-text code {
  
  color: var(--ai-color-primary);
}
</style>
