// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S7758 charCodeAt→codePointAt（BMP 内等价；代理对两半均>127 行为不变）、S5869 去除字符类重复
/**
 * 计算字符串的字节长度（中文按2字节计算）
 */
export function byteLength(str) {
  if (!str) return 0;
  let len = 0;
  for (let i = 0; i < str.length; i++) {
    const code = str.codePointAt(i);
    if (code > 127 || code === 94) {
      len += 2;
    } else {
      len += 1;
    }
  }
  return len;
}

/**
 * 生成字节长度范围校验规则
 * @param {number} maxBytes - 最大字节数
 * @param {string} label - 字段中文名
 * @param {object} opts - 可选参数 { minBytes, required }
 */
export function byteLengthRule(maxBytes, label, opts = {}) {
  const { minBytes = 0, required = false } = opts;
  const rules = [];

  if (required) {
    rules.push({ required: true, message: `请输入${label}`, trigger: 'blur' });
  }

  rules.push({
    validator: (rule, value, callback) => {
      if (!value) {
        if (required) {
          callback(new Error(`请输入${label}`));
        } else {
          callback();
        }
        return;
      }
      const len = byteLength(value);
      if (minBytes > 0 && len < minBytes) {
        callback(new Error(`${label}至少需要${minBytes}字节`));
      } else if (len > maxBytes) {
        callback(new Error(`${label}不能超过${maxBytes}字节（中文按2字节计算）`));
      } else {
        callback();
      }
    },
    trigger: 'blur'
  });

  return rules;
}

/**
 * 生成手机号校验规则
 */
export function phoneRule(required = false) {
  const rules = [];
  if (required) {
    rules.push({ required: true, message: '请输入手机号', trigger: 'blur' });
  }
  rules.push({
    pattern: /^1[3-9]\d{9}$/,
    message: '手机号格式不正确',
    trigger: 'blur'
  });
  return rules;
}

/**
 * 生成邮箱校验规则
 */
export function emailRule(required = false) {
  const rules = [];
  if (required) {
    rules.push({ required: true, message: '请输入邮箱', trigger: 'blur' });
  }
  rules.push({
    type: 'email',
    message: '邮箱格式不正确',
    trigger: 'blur'
  });
  return rules;
}

/**
 * 密码复杂度正则：至少 8 位，含大写字母、小写字母、数字和特殊字符。
 * 与后端 SysUserCreateRequest / SysUserResetPasswordRequest 的 @Pattern 保持一致。
 * 注意：`]` 在字符组内必须转义；`[`、`/` 在字符组内无需转义。
 */
export const PASSWORD_PATTERN = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[@$!%*&#^()_+=\-[\]{};':"\\|,.<>?/]).{8,}$/;

/**
 * 生成密码校验规则
 */
export function passwordRule(required = true) {
  const rules = [];
  if (required) {
    rules.push({ required: true, message: '请输入密码', trigger: 'blur' });
  }
  rules.push({
    pattern: PASSWORD_PATTERN,
    message: '至少8位，需包含大写字母、小写字母、数字和特殊字符',
    trigger: 'blur'
  });
  return rules;
}

/**
 * 生成下拉框必选校验规则
 */
export function selectRequiredRule(label) {
  return [{ required: true, message: `请选择${label}`, trigger: 'change' }];
}
