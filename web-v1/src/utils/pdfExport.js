// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S9382 循环内 await 保留串行：逐页截图必须串行控内存（NOSONAR 注明）
//@AI-GEN:2026-11-17 [FIX] by [GLM] CHB - Sonar S6544：条件判断由 Promise 值(document.fonts?.ready)改为容器存在性(document.fonts)
/**
 * @AI-GEN:2026-11-03 [NEW] by [GLM] wenzhenjian（通用导出）：DOM 分页截图生成 A4 PDF
 *
 * 思路：报告组件按 A4 比例（1120 × 1584 px）逐页渲染，本工具逐页 html2canvas 截图后贴入 jsPDF，
 * 因此「一个页元素 = 一页 PDF」，不依赖长图硬切，表格行不会被页边切断。
 * html2canvas / jsPDF 均动态 import，不进入首屏包。
 */

/** A4 纵向在 CSS 像素下的页宽页高（1120 / 1584 ≈ 210 / 297，保证等比铺满，无留白变形） */
export const PDF_PAGE_WIDTH_PX = 1120;
export const PDF_PAGE_HEIGHT_PX = 1584;

const A4_WIDTH_MM = 210;
const A4_HEIGHT_MM = 297;

const nextFrame = () => new Promise(resolve => requestAnimationFrame(() => resolve()));

/** 截图前置等待：字体加载完成 + 两帧渲染，避免截到未绘制完成的图表/文字 */
export async function waitForReportReady() {
  if (document.fonts) {
    await document.fonts.ready;
  }
  await nextFrame();
  await nextFrame();
}

/** yyyy-MM-dd HH:mm:ss */
export function formatDateTime(date = new Date()) {
  const pad = num => String(num).padStart(2, '0');
  return (
    `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ` +
    `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
  );
}

/** 报告文件名：质量趋势报告_2026-10-27_2026-11-02.pdf */
export function buildReportFileName(prefix, beginDate, endDate) {
  const safe = text => String(text || '').replace(/[\\/:*?"<>|\s]/g, '');
  const range = beginDate && endDate ? `_${safe(beginDate)}_${safe(endDate)}` : '';
  return `${safe(prefix)}${range}.pdf`;
}

/**
 * 将若干「按 A4 比例渲染的页元素」逐页截图并拼装为 PDF 下载。
 * 串行处理每页，单页截图后立即释放 canvas，控制内存峰值。
 *
 * @param {Object} options
 * @param {HTMLElement[]} options.pageEls 按页顺序排列的 DOM 元素
 * @param {string} options.fileName 下载文件名
 * @param {number} [options.marginMm] 页边距（mm），默认 12
 * @param {number} [options.scale] 截图倍率，默认 2（约 2240 × 3168 位图）
 */
export async function exportElementPagesToPdf({ pageEls, fileName, marginMm = 12, scale = 2 }) {
  const pages = (pageEls || []).filter(Boolean);
  if (!pages.length) {
    throw new Error('没有可导出的报告内容');
  }

  const [html2canvasModule, jsPdfModule] = await Promise.all([import('html2canvas'), import('jspdf')]);
  const html2canvas = html2canvasModule.default || html2canvasModule;
  const JsPdfClass = jsPdfModule.jsPDF || jsPdfModule.default;
  await waitForReportReady();

  const pdf = new JsPdfClass({ orientation: 'portrait', unit: 'mm', format: 'a4', compress: true });
  const contentWidth = A4_WIDTH_MM - marginMm * 2;
  const contentHeight = A4_HEIGHT_MM - marginMm * 2;

  for (let index = 0; index < pages.length; index += 1) {
    // 刻意串行：每页截图是 2240×3168 级大位图，并发会令所有页同时驻留内存（见函数注释），此处 await 循环为设计约束
    const canvas = await html2canvas(pages[index], { // NOSONAR S9382 串行截图控制内存峰值，不可并行
      scale,
      backgroundColor: '#FFFFFF',
      useCORS: true,
      logging: false,
      windowWidth: PDF_PAGE_WIDTH_PX,
      windowHeight: PDF_PAGE_HEIGHT_PX
    });
    const image = canvas.toDataURL('image/jpeg', 0.92);
    if (index > 0) pdf.addPage();
    pdf.addImage(image, 'JPEG', marginMm, marginMm, contentWidth, contentHeight, undefined, 'FAST');
    // 及时释放位图，避免多页同时驻留内存
    canvas.width = 0;
    canvas.height = 0;
  }

  pdf.save(fileName);
}
