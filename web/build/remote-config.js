// ai-demo-v2 子应用统一 Vite/MF 构建配置（ADV-130 引入，ADV-191 纳入 Sonar 监管）。
// 版权与许可沿用仓库根 LICENSE。
import fs from 'node:fs';
import { defineConfig, loadEnv } from 'vite';
import vue from '@vitejs/plugin-vue';
import { federation } from '@module-federation/vite';
import { fileURLToPath, URL } from 'node:url';

/**
 * 扫描 appDir/src/pages 下的页面组件，生成 MF exposes 条目。
 * 页面目录不存在时返回空数组（子应用可以没有页面）。
 */
export function collectPageEntries(pageDir) {
  if (!fs.existsSync(pageDir)) {
    return [];
  }
  return fs.readdirSync(pageDir)
    .filter(f => f.endsWith('.vue'))
    .map(f => [`./${f.replace(/\.vue$/, '')}`, `./src/pages/${f}`]);
}

/**
 * 子应用统一 Vite/MF 配置（ADV-130）。
 * dev 模式 registerRemotes 必须显式 type:'esm'；build 用 esbuild 压 CSS（Vite 8 lightningcss 崩）。
 */
export function remoteConfig({ appCode, port, appDir }) {
  return defineConfig(({ mode }) => {
    // envDir 与 loadEnv 必须指向 web/（本文件在 web/build/ 下，.. 即 web/），
    // 指到仓库根会让子应用丢失 VITE_SM4_KEY，接口加解密全部失败。
    const env = loadEnv(mode, fileURLToPath(new URL('..', import.meta.url)), '');
    const target = env.VITE_PROXY_TARGET || 'http://127.0.0.1:18081';
    // MF 入口统一挂 /micro/<app>/ 前缀（与 sys_micro_app.entry_url 一致），
    // dev 由 Vite base 直接按前缀服务；build 产物路径同样带前缀，交给网关/静态层分发。
    // standalone 入口（src/main-standalone.js）用 import.meta.env.BASE_URL 读取该值，不重复写死前缀。
    const base = `/micro/${appCode}/`;
    // pageDir 必须基于 appDir（各 app 的 vite.config.js 传入）解析：
    // remote-config.js 位于 web/build/，用 import.meta.url 会错指 build/src/pages。
    let appDirUrl;
    if (appDir instanceof URL) {
      appDirUrl = appDir;
    }
    else if (appDir) {
      appDirUrl = new URL('.', appDir);
    }
    else {
      appDirUrl = new URL('.', import.meta.url);
    }
    const pageDir = fileURLToPath(new URL('./src/pages', appDirUrl));
    const pageEntries = collectPageEntries(pageDir);
    return {
      base,
      define: {
        // 与 V1 ai-admin 对齐：SystemConfig「前端构建时间」等页面读取该全局常量，
        // 统一在各微应用构建时注入，避免 setup 阶段 ReferenceError 连锁白屏。
        __BUILD_TIME__: JSON.stringify(new Date().toISOString())
      },
      plugins: [
        vue(),
        federation({
          name: appCode,
          filename: 'remoteEntry.js',
          exposes: {
            './routes': './src/routes.js',
            ...Object.fromEntries(pageEntries)
          },
          shared: {
            vue: { singleton: true, requiredVersion: false },
            'vue-router': { singleton: true, requiredVersion: false },
            pinia: { singleton: true, requiredVersion: false },
            'element-plus': { singleton: true, requiredVersion: false },
            '@element-plus/icons-vue': { singleton: true, requiredVersion: false }
          }
        })
      ],
      resolve: {
        alias: {
          '@': fileURLToPath(new URL('./src', import.meta.url)),
          '@shared': fileURLToPath(new URL('../../packages/shared/src', import.meta.url))
        }
      },
      envDir: fileURLToPath(new URL('..', import.meta.url)),
      server: {
        port,
        strictPort: true,
        proxy: {
          '/api': { target, changeOrigin: false }
        }
      },
      build: {
        target: 'esnext',
        chunkSizeWarningLimit: 1500,
        cssMinify: 'esbuild'
      }
    };
  });
}
