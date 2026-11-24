// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S7744 去除无用空对象展开（undefined 展开等价）
//@AI-GEN:2026-11-17 [FIX] by [GLM] CHB - Sonar S9383：3 处 router.push 悬空 Promise 加 void 标注
//@AI-GEN:2026-10-26 [MOD] by [GLM] CHB
import { defineStore } from 'pinia';
import { ref } from 'vue';
import { login, logout as logoutApi } from '@/api/user';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { getToken, setToken, getUserInfo, setUserInfo, clearAuth, setMustChangePwd } from '@/utils/authStorage';

export const useUserStore = defineStore('user', () => {
  const userInfo = ref(null);
  const token = ref(getToken());
  const router = useRouter();

  async function userLogin(loginForm) {
    try {
      const res = await login(loginForm);
      // 双因素：口令通过但需要动态码时 LoginVO 仅含 {needTotp, preAuthToken}，
      // 由 Login.vue 引导第二步，不在此落任何本地状态
      if (res.data?.needTotp) {
        return res.data;
      }
      applyLoginResult(res.data);
      return true;
    } catch {
      // 失败提示由 request.js 响应拦截器统一弹出，这里不再重复弹一次
      return false;
    }
  }

  /**
   * 登录成功（口令/双因素全部通过）后的落地：保存 token/用户信息并按需跳转。
   * 双因素第二步（loginTotp）成功后复用此函数。 //AI-GEN:2026-10-24 [NEW] by [GLM] CHB
   */
  function applyLoginResult(loginData) {
    // LoginVO 结构: { token, user: { id, username, ... } }
    // 保存 JWT token
    token.value = loginData.token;
    setToken(token.value);

    // 保存用户信息
    userInfo.value = loginData.user || loginData;
    setUserInfo(userInfo.value);

    //@AI-GEN:2026-10-13 [NEW] by [GLM] ZR 强制改密跳转
    // 新账号/被重置密码的用户：登录后强制修改密码
    if (loginData.mustChangePwd) {
      setMustChangePwd(true);
      ElMessage.warning('首次登录请先修改密码');
      void router.push('/change-password');
      return;
    }
    setMustChangePwd(false);

    ElMessage.success('登录成功');
    void router.push('/');
  }

  /**
   * 【等保2.0】退出登录 - 先调用后端注销Token，再清除本地状态
   * 等保要求：退出登录时Token应立即失效
   */
  async function logout() {
    try {
      // 先调用后端注销接口，将Token加入黑名单
      if (token.value) {
        await logoutApi();
      }
    } catch (e) {
      // 注销接口失败不阻断退出流程，仅打印日志
      console.warn('注销Token失败，本地状态仍清除:', e);
    } finally {
      // 无论后端是否成功，都清除本地状态
      userInfo.value = null;
      token.value = '';
      clearAuth();
      void router.push('/login');
    }
  }

  function initUserInfo() {
    const storedUserInfo = getUserInfo();
    if (storedUserInfo && Object.keys(storedUserInfo).length > 0) {
      userInfo.value = storedUserInfo;
    }
    const storedToken = getToken();
    if (storedToken) {
      token.value = storedToken;
    }
  }

  /**
   * 合并本人资料变更并持久化到 localStorage：
   * 顶栏头像/姓名与刷新后的登录快照都读这份数据，改资料后必须同步，
   * 否则界面仍显示旧值直到重新登录。
   * @param {object} patch 后端返回的最新用户字段（可含 realName/gender/phone/email 等）
   */
  function updateUserProfile(patch) {
    if (!patch) return;
    userInfo.value = { ...userInfo.value, ...patch };
    setUserInfo(userInfo.value);
  }

  return {
    userInfo,
    token,
    userLogin,
    applyLoginResult,
    logout,
    initUserInfo,
    updateUserProfile
  };
});
