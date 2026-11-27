import { defineConfig, loadEnv } from 'vite';
import vue from '@vitejs/plugin-vue';
import { fileURLToPath, URL } from 'node:url';

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  // 联调代理目标走环境变量（.env.local 设置 VITE_PROXY_TARGET），
  // 未设置时默认指向本机 V2 网关（ai-v2-admin-gateway 127.0.0.1:18081）。
  const env = loadEnv(mode, process.cwd(), '');
  const proxyTarget = env.VITE_PROXY_TARGET || 'http://127.0.0.1:18081';

  return {
    plugins: [vue()],
    // @AI-GEN:2026-11-12 [NEW] by [GLM] ZR 构建时刻注入（系统配置页/关于弹窗展示，部署验证用）
    define: {
      __BUILD_TIME__: JSON.stringify(new Date().toISOString())
    },
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url))
      }
    },
    server: {
      port: 3000,
      proxy: {
        // V2 后端联调：全部请求经本地 admin-gateway（SM4 加密链路在拦截器内完成）
        '/api': {
          target: proxyTarget,
          // ADV-129: 保持 Host=localhost:3000 与浏览器 Origin 一致，
          // 否则网关 SecurityCheckFilter 的 CSRF 同源校验会把代理请求判为跨站拦截
          changeOrigin: false
        }
      }
    },
    build: {
      chunkSizeWarningLimit: 1500,
      // 兼容性：压低产物语法基线，适配奇安信可信浏览器等基于旧版 Chromium 的国产浏览器
      // es2019 覆盖可选链/空值合并等语法降级；cssTarget 让 CSS 按 chrome87 基线输出
      target: 'es2019',
      cssTarget: 'chrome70',
      // 关闭 CSS 压缩：压缩器会把「静态值 + clamp()」双写中的静态兜底当冗余删掉，
      // 导致旧内核失去兜底值；关闭后产物体积略增，但兼容性保住
      cssMinify: false,
      rolldownOptions: {
        onLog(level, log, defaultHandler) {
          // 忽略 @vueuse/core 中 INVALID_ANNOTATION 警告
          if (level === 'warn' && log.code === 'INVALID_ANNOTATION') {
            return;
          }
          defaultHandler(level, log);
        },
        output: {
          // 每次构建生成不同的入口文件名，强制浏览器获取最新代码
          entryFileNames: `assets/[name]-[hash]-${Date.now()}.js`,
          chunkFileNames: 'assets/[name]-[hash].js',
          assetFileNames: 'assets/[name]-[hash].[ext]',
          // 代码分割：将大依赖拆分为独立 chunk，减小首屏加载体积
          codeSplitting: {
            groups: [
              {
                name: 'vendor-vue',
                test: /[\\/]node_modules[\\/](vue|vue-router|pinia)[\\/]/
              },
              {
                name: 'vendor-element',
                test: /[\\/]node_modules[\\/](element-plus|@element-plus)[\\/]/
              },
              {
                name: 'vendor-echarts',
                test: /[\\/]node_modules[\\/](echarts|zrender)[\\/]/
              },
              {
                // jsPDF 仅在导出报告时按需加载，单独分包以免拖累其他页面的 vendor-other
                name: 'vendor-jspdf',
                test: /[\\/]node_modules[\\/]jspdf[\\/]/
              },
              {
                name: 'vendor-other',
                test: /[\\/]node_modules[\\/]/
              }
            ]
          }
        }
      }
    }
  };
});
