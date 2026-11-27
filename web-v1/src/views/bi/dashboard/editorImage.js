// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6551 FileReader 结果按字符串收窄、S6582 可选链（语义不变）
//@AI-GEN:2026-11-13 [NEW] by [GLM] ZCH 大屏图片上传压缩工具（从 Editor.vue 外置）
/**
 * 图片上传前处理：15MB 上限、最长边 1920 重采样。
 * 解码/重采样/编码优先走 Web Worker(OffscreenCanvas)，主线程兜底；gif/ico 不重采样。
 */

export const readImageFile = file =>
  new Promise((resolve, reject) => {
    const reader = new FileReader();
    // readAsDataURL 结果恒为字符串，显式收窄避免隐式对象字符串化（Sonar S6551）
    reader.onload = () => resolve(typeof reader.result === 'string' ? reader.result : '');
    reader.onerror = () => reject(new Error('图片读取失败'));
    reader.readAsDataURL(file);
  });

// AI-GEN:2026-11-09 [MOD] by [GLM] ZR 图片上传限制 15MB；解码/重采样/编码挪到 Web Worker（OffscreenCanvas），
// 主线程不卡顿；最长边 >1920px 的图自动重采样（浏览器 OOM 主要由解码位图像素尺寸驱动，缩到 1920px 后解码内存有界）。
// gif/ico 不重采样（会丢动画/多尺寸帧），仅允许 ≤15MB 原样上传
export const DASHBOARD_IMG_MAX_BYTES = 15 * 1024 * 1024;
export const DASHBOARD_IMG_MAX_SIDE = 1920;

export const dataUrlBytes = u => {
  const i = u.indexOf(',');
  return Math.ceil(((u.length - i - 1) * 3) / 4);
};

let dashboardImgWorker = null;
const getDashboardImgWorker = () => {
  if (dashboardImgWorker) return dashboardImgWorker;
  const code = `
    self.onmessage = async (e) => {
      const { buf, type, maxSide, quality } = e.data
      try {
        const blob = new Blob([buf], { type })
        const bmp = await createImageBitmap(blob)
        const scale = Math.min(1, maxSide / Math.max(bmp.width, bmp.height))
        if (scale >= 1) {
          self.postMessage({ ok: true, noResize: true, w: bmp.width, h: bmp.height })
          return
        }
        const w = Math.max(1, Math.round(bmp.width * scale))
        const h = Math.max(1, Math.round(bmp.height * scale))
        const oc = new OffscreenCanvas(w, h)
        const ctx = oc.getContext('2d')
        if (type !== 'image/png') { ctx.fillStyle = '#ffffff'; ctx.fillRect(0, 0, w, h) }
        ctx.drawImage(bmp, 0, 0, w, h)
        const out = await oc.convertToBlob({ type: type === 'image/png' ? 'image/png' : 'image/jpeg', quality })
        const dataUrl = new FileReaderSync().readAsDataURL(out)
        self.postMessage({ ok: true, dataUrl, w, h })
      } catch (err) {
        self.postMessage({ ok: false, error: String((err && err.message) || err) })
      }
    }`;
  dashboardImgWorker = new Worker(URL.createObjectURL(new Blob([code], { type: 'application/javascript' })));
  return dashboardImgWorker;
};

const compressViaWorker = file =>
  new Promise((resolve, reject) => {
    if (typeof OffscreenCanvas === 'undefined' || typeof createImageBitmap === 'undefined') {
      reject(new Error('no-worker-support'));
      return;
    }
    try {
      const w = getDashboardImgWorker();
      const onMsg = e => {
        cleanup();
        e.data.ok ? resolve(e.data) : reject(new Error(e.data.error));
      };
      const onErr = () => {
        cleanup();
        reject(new Error('worker error'));
      };
      const cleanup = () => {
        w.removeEventListener('message', onMsg);
        w.removeEventListener('error', onErr);
      };
      w.addEventListener('message', onMsg);
      w.addEventListener('error', onErr);
      file
        .arrayBuffer()
        .then(buf => {
          w.postMessage({ buf, type: file.type, maxSide: DASHBOARD_IMG_MAX_SIDE, quality: 0.9 }, [buf]);
        })
        .catch(err => {
          cleanup();
          reject(err instanceof Error ? err : new Error(String(err)));
        });
    } catch (e) {
      reject(e instanceof Error ? e : new Error(String(e)));
    }
  });

// 主线程兜底（不支持 OffscreenCanvas/Worker 的环境）
const compressOnMainThread = (file, dataUrl) =>
  new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => {
      try {
        const scale = Math.min(1, DASHBOARD_IMG_MAX_SIDE / Math.max(img.naturalWidth || 1, img.naturalHeight || 1));
        if (scale >= 1) {
          resolve({ dataUrl, compressed: false });
          return;
        }
        const w = Math.max(1, Math.round(img.naturalWidth * scale));
        const h = Math.max(1, Math.round(img.naturalHeight * scale));
        const canvas = document.createElement('canvas');
        canvas.width = w;
        canvas.height = h;
        const ctx = canvas.getContext('2d');
        if (file.type !== 'image/png') {
          ctx.fillStyle = '#ffffff';
          ctx.fillRect(0, 0, w, h);
        }
        ctx.drawImage(img, 0, 0, w, h);
        const out = canvas.toDataURL(file.type === 'image/png' ? 'image/png' : 'image/jpeg', 0.9);
        resolve({ dataUrl: out, compressed: true, width: w, height: h });
      } catch (e) {
        reject(e instanceof Error ? e : new Error('图片压缩失败'));
      }
    };
    img.onerror = () => reject(new Error('图片解析失败'));
    img.src = dataUrl;
  });

export const compressImageForDashboard = async (file, dataUrl) => {
  if (file.type === 'image/gif' || file.type === 'image/ico' || file.type === 'image/x-icon') {
    if (file.size > DASHBOARD_IMG_MAX_BYTES) {
      throw new Error('gif/ico 图片不能超过 15MB，请压缩后再上传');
    }
    return { dataUrl, compressed: false };
  }
  try {
    const r = await compressViaWorker(file);
    if (r.noResize) return { dataUrl, compressed: false };
    if (dataUrlBytes(r.dataUrl) > DASHBOARD_IMG_MAX_BYTES) {
      throw new Error(
        `图片压缩后仍超过 15MB（约 ${Math.round((dataUrlBytes(r.dataUrl) / 1024 / 1024) * 10) / 10}MB），请缩小图片尺寸后再上传`
      );
    }
    return { dataUrl: r.dataUrl, compressed: true, width: r.w, height: r.h };
  } catch (e) {
    if (e?.message === 'no-worker-support') {
      return compressOnMainThread(file, dataUrl);
    }
    throw e;
  }
};
