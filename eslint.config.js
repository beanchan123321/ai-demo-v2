import js from '@eslint/js';
import globals from 'globals';
import pluginVue from 'eslint-plugin-vue';

// v2 前端规范：ESLint 9 扁平配置，口径对齐 1.0 工程（BLD-04 修订后 v2 追加 stylelint）
export default [
  {
    ignores: [
      '**/node_modules/**',
      '**/target/**',
      '**/dist/**',
      '**/coverage/**',
      'web/**',
      'playwright-report/**',
      'test-results/**',
      '.artifacts/**',
      'quality/jmeter/results/**',
      'quality/postman/**'
    ]
  },
  js.configs.recommended,
  ...pluginVue.configs['flat/recommended'],
  {
    files: ['**/*.{js,mjs,cjs,vue}'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: { ...globals.browser, ...globals.node }
    },
    rules: {
      'no-var': 'error',
      eqeqeq: ['error', 'always', { null: 'ignore' }],
      'no-console': 'off',
      'vue/no-v-html': 'warn'
    }
  }
];
