import { defineStore } from 'pinia';
import { ref } from 'vue';
import { login, logout as logoutApi } from '../api/user';
import { getMyProfile } from '../api/user-manage';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { getToken, setToken, getUserInfo, setUserInfo, clearAuth, setMustChangePwd } from '../utils/authStorage';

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

  
  function applyLoginResult(loginData) {
    // LoginVO 结构: { token, user: { id, username, ... } }
    // 保存 JWT token
    token.value = loginData.token;
    setToken(token.value);

    // 保存用户信息
    userInfo.value = loginData.user || loginData;
    setUserInfo(userInfo.value);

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
    // 自愈：本地快照缺失/残缺（如历史版本登录产物）但 token 有效时，
    // 拉取本人资料补齐，避免顶栏「未知」与修改密码取不到 userId。
    if (token.value && !userInfo.value?.id) {
      getMyProfile()
        .then(res => {
          if (res.data?.id) {
            userInfo.value = { ...userInfo.value, ...res.data };
            setUserInfo(userInfo.value);
          }
        })
        .catch(e => console.warn('本人资料自愈拉取失败:', e));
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
