// @AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S2486 忽略异常补注释说明、S7784 深拷贝改 structuredClone（语义不变）；S2486 catch 内 console.warn 实际处理异常（原注释规则不识别）
//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
import { getDatasetFields, getDatasetById } from '@/api/warehouse';

/**
 * 数据集元数据（字段列表 / 数据集详情）短期缓存。
 *
 * 大屏四个媒体组件（终端/MCU/会议/会议室）每次挂载都各自重拉同一 datasetId 的
 * dataset/fields，会议组件还拉 dataset/get——这些是低频变化的元数据。缓存分两层：
 * - sessionStorage（按 datasetId 存完整响应，TTL 内直接复用）：存活于 F5 整页刷新，
 *   刷新大屏时不再重拉元数据；本标签页内编辑数据集字段后最多 TTL 过期可见；
 * - in-flight 合并：同一 datasetId 并发首拉只发一次（多组件同帧挂载场景）。
 * 请求失败不缓存、下次重试。
 */
const TTL_MS = 5 * 60 * 1000;
const STORE_PREFIX = 'datasetMeta:';
const inflight = new Map();

const load = key => {
  try {
    const raw = sessionStorage.getItem(STORE_PREFIX + key);
    if (!raw) return null;
    const saved = JSON.parse(raw);
    if (!saved || typeof saved.at !== 'number' || !saved.res) return null;
    if (Date.now() - saved.at >= TTL_MS) {
      sessionStorage.removeItem(STORE_PREFIX + key);
      return null;
    }
    return saved.res;
  } catch (e) {
    console.warn('[datasetMetaCache] 读取数据集缓存失败', e);
    // 缓存数据损坏/格式不符按无缓存处理（下次重拉即可），吞掉异常是本函数约定行为
    return null;
  }
};

//@AI-GEN:2026-11-09 [FIX] by [GLM] CHB - fields 与 detail 共用同一 key 互相污染：fields 响应先入缓存后，
// getCachedDatasetById 拿到的是字段数组（无 datasourceId/type），真总数链路全部静默失效。按用途命名空间隔离。
const cached = (fetcher, datasetId, kind) => {
  const key = kind + ':' + String(datasetId);
  const hit = load(key);
  if (hit) return Promise.resolve(hit);
  const pending = inflight.get(key);
  if (pending) return pending;
  const promise = fetcher(datasetId)
    .then(res => {
      try {
        sessionStorage.setItem(STORE_PREFIX + key, JSON.stringify({ at: Date.now(), res }));
      } catch (e) {
        /* 存储满/隐私模式：仅退化为每次请求 */
      }
      return res;
    })
    .catch(e => {
      inflight.delete(key);
      throw e;
    });
  // in-flight 共享时也返回独立副本，组件原地修改不会串到其他挂载（接口响应为纯 JSON 数据，structuredClone 等价）
  const shared = promise.then(res => structuredClone(res));
  shared.catch(() => {});
  inflight.set(key, shared);
  return shared;
};

export const getCachedDatasetFields = datasetId => cached(getDatasetFields, datasetId, 'fields');

export const getCachedDatasetById = datasetId => cached(getDatasetById, datasetId, 'detail');
