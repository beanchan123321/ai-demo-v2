/**
 * 数据源类型的展示元数据（B11-4）。
 *
 * 此前列表页把「类型 → 标签文案 / el-tag type / 图标颜色」写了三份重复三元表达式，
 * 新增一种数据源要改三处、且颜色写的是字面色值。这里收敛为单一映射：
 * - tone 是视觉语义，由样式类消费（见 DatasourceList.vue 的 .ds-type--*）；
 * - tagType 是 Element Plus el-tag 的语义类型；
 * - label 是展示名（产品名，非业务话术）。
 *
 * 未登记类型统一回落 neutral，不再在模板里各自兜底。
 */
export const DATASOURCE_TYPE_META = Object.freeze({
  mysql: { label: 'MySQL', tone: 'primary', tagType: '' },
  postgresql: { label: 'PostgreSQL', tone: 'danger', tagType: 'danger' },
  opengauss: { label: 'OpenGauss', tone: 'danger', tagType: 'danger' },
  doris: { label: 'Doris', tone: 'warning', tagType: 'warning' },
  excel: { label: 'Excel', tone: 'success', tagType: 'success' }
});

const FALLBACK = Object.freeze({ label: 'API', tone: 'neutral', tagType: '' });

export function datasourceTypeMeta(type) {
  return DATASOURCE_TYPE_META[String(type ?? '').trim().toLowerCase()] || FALLBACK;
}

export function datasourceTypeLabel(type) {
  return datasourceTypeMeta(type).label;
}

export function datasourceTypeTone(type) {
  return datasourceTypeMeta(type).tone;
}

export function datasourceTypeTagType(type) {
  return datasourceTypeMeta(type).tagType;
}
