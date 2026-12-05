import js from '@eslint/js'
import globals from 'globals'
import pluginVue from 'eslint-plugin-vue'

export default [
  {
    // .artifacts 存放运行产物与验收脚本（.cjs 探针），不属于产品源码
    ignores: ['**/node_modules/**', '**/dist/**', '**/.mf/**', 'test-results/**', 'playwright-report/**', '**/.artifacts/**', '.artifacts/**']
  },
  js.configs.recommended,
  ...pluginVue.configs['flat/recommended'],
  {
    files: ['**/*.{js,mjs,vue}'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: {
        ...globals.browser,
        ...globals.node,
        // vite define 注入的构建时间（web/build/remote-config.js），运行时由打包替换为字符串
        __BUILD_TIME__: 'readonly'
      }
    },
    rules: {
      'no-var': 'error',
      eqeqeq: ['error', 'always', { null: 'ignore' }],
      'no-console': 'off',
      'vue/multi-word-component-names': 'off',
      'vue/no-v-html': 'warn'
    }
  },
  {
    // ADV-159 门禁：业务微应用禁止裸调 ElMessage / ElNotification，统一走 @web/shared/utils/notify
    files: ['apps/**/*.{js,mjs,vue}'],
    rules: {
      'no-restricted-imports': [
        'error',
        {
          paths: [
            {
              name: 'element-plus',
              importNames: ['ElMessage', 'ElNotification'],
              message: '禁止直接引入 ElMessage / ElNotification，请统一使用 @web/shared/utils/notify。'
            }
          ]
        }
      ]
    }
  }
]
