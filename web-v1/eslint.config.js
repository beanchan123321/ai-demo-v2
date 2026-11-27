import js from '@eslint/js';
import pluginVue from 'eslint-plugin-vue';
import globals from 'globals';

/**
 * ESLint 扁平配置（ESLint 9）。
 *
 * 基线选 vue/flat/essential：先保证"能发现真问题"（未使用变量、v-for 无 key、
 * 改 props、未定义变量），不引入大范围风格规则，避免存量代码一次性爆量。
 * 风格类问题交给 Prettier（.prettierrc.json）单独治理。
 */
export default [
  {
    ignores: ['dist/**', 'dist-*/**', 'node_modules/**', 'playwright-report/**', 'test-results/**', 'public/**']
  },
  js.configs.recommended,
  ...pluginVue.configs['flat/essential'],
  {
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: {
        ...globals.browser,
        ...globals.node,
        // Vite 构建期注入
        __BUILD_TIME__: 'readonly'
      }
    },
    rules: {
      // 页面组件多为单词名（Dashboard/Login），不强制多词
      'vue/multi-word-component-names': 'off',
      // 业务模板大量使用全局注册的 Element Plus 图标组件
      'vue/no-undef-components': 'off',
      // 唯一 v-html 已走 sanitizeHtml，规则无法识别，降为警告
      'vue/no-v-html': 'warn',
      // 存量 == null 惯用法放行（smart 模式允许与 null 比较）
      eqeqeq: ['warn', 'smart'],
      'no-unused-vars': ['error', { args: 'after-used', caughtErrors: 'none', ignoreRestSiblings: true }],
      'no-var': 'error',
      'prefer-const': 'warn',
      // 业务代码统一用 console.warn/error 记录异常，不禁止
      'no-console': 'off',
      // 允许空 catch（多处用于 token 解析等容错）
      'no-empty': ['error', { allowEmptyCatch: true }]
    }
  },
  {
    // 构建/脚本类配置文件放宽 Node 规则
    files: ['*.config.js', 'vite.config.js', 'playwright.config.js'],
    rules: {
      'no-undef': 'off'
    }
  }
];
