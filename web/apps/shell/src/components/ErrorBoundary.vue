<template>
  <div v-if="error" class="error-boundary">
    <el-result icon="error" title="页面出错了" :sub-title="errorText">
      <template #extra>
        <el-button type="primary" @click="handleReset">重新加载</el-button>
        <el-button @click="handleBack">返回首页</el-button>
      </template>
    </el-result>
  </div>
  <slot v-else />
</template>

<script setup>
import { ref, computed, onErrorCaptured } from 'vue';
import { useRouter } from 'vue-router';

const router = useRouter();
const error = ref(null);

// 从各种“错误”形态中提取可读信息：
// - 标准 Error 实例 -> e.message
// - request 拦截器业务失败 reject 的普通对象 { code, message, data } -> e.message / e.msg
// - 直接 throw 的字符串 / 数字 -> 原值
// 这样即使异步接口拒绝冒泡到此处，也能展示真实错误信息，而不是笼统的“组件渲染时发生未知错误”。
function extractMessage(e) {
  if (!e) return '';
  if (typeof e === 'string') return e;
  if (typeof e === 'number') return String(e);
  if (e.message) return e.message;
  if (e.msg) return e.msg;
  if (e.code) return `请求失败（code=${e.code}）`;
  try {
    const s = JSON.stringify(e);
    if (s && s !== '{}') return s;
  } catch {
    /* ignore */
  }
  return '';
}

const errorText = computed(() => {
  const msg = extractMessage(error.value);
  // 没有任何可读信息时，给出一个中性兜底，避免误导用户以为“是渲染/组件问题”。
  return msg || '页面发生异常，请稍后重试';
});

/** 判定是否为接口层错误（request 拦截器已统一 toast 提示） */
function isApiError(e) {
  if (!e || typeof e !== 'object') return false;
  return e.isApiError === true || e.isAxiosError === true || !!e.config || !!e.response;
}

/**
 * 判定是否为 Element Plus 表单校验失败对象。
 * formRef.validate() 不传 callback 时，校验失败会 reject 形如
 * { fieldName: [{ message: '请填写xxx', fieldValue: '', field: 'fieldName' }] } 的普通对象；
 * 若页面 submit 里 await 未 catch，就会冒泡到这里被当成「页面故障」。
 * 这类错误表单项下方已有红字提示，不是页面异常。
 */
function isFormValidationError(e) {
  if (!e || typeof e !== 'object') return false;
  const keys = Object.keys(e);
  if (!keys.length) return false;
  return keys.every(
    k =>
      Array.isArray(e[k]) &&
      e[k].length > 0 &&
      e[k].every(item => item && typeof item === 'object' && ('message' in item || 'field' in item))
  );
}

onErrorCaptured(err => {
  // 表单校验失败只做局部提示，不能把整页替换成错误页
  if (isFormValidationError(err)) {
    console.warn('[ErrorBoundary] 忽略表单校验错误（已由表单项内联提示）:', Object.keys(err));
    return false;
  }
  // 【体验修复】接口失败（如 503 无可用实例、超时）只做局部提示，
  // 不能把整页替换成错误页——否则一个列表请求失败会让整个功能都不可用。
  if (isApiError(err)) {
    console.warn('[ErrorBoundary] 忽略接口层错误（已由 request 拦截器提示）:', err?.message);
    return false;
  }
  console.error('[ErrorBoundary] 捕获到组件渲染/异步错误:', err);
  error.value = err;
  // 返回 false 阻止错误继续向上传播
  return false;
});

function handleReset() {
  error.value = null;
}

function handleBack() {
  error.value = null;
  router.push('/dashboard');
}
</script>

<style scoped>
.error-boundary {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 400px;
  padding: 40px 20px;
}
</style>
