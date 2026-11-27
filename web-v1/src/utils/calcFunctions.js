//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
/**
 * 计算字段常用函数字典（参照 DataEase 函数引用面板）。
 * 以 MySQL 标量函数为主（行级计算，不含聚合函数），点击插入表达式光标处。
 * { expr: 插入文本, desc: 说明, dialects?: 可用方言（缺省=全方言通用） }
 * 方言取值：mysql / doris / postgres（postgresql 与 opengauss 归并为 postgres）。
 */
export const CALC_FUNCTIONS = [
  { expr: 'ABS(x)', desc: '绝对值' },
  { expr: 'ACOS(x)', desc: '反余弦' },
  { expr: 'ASIN(x)', desc: '反正弦' },
  { expr: 'ATAN(x)', desc: '反正切' },
  { expr: 'CASE expr WHEN v1 THEN r1 [WHEN v2 THEN r2] [ELSE m] END', desc: '条件分支' },
  { expr: 'CEIL(x)', desc: '向上取整' },
  { expr: 'CHAR_LENGTH(str)', desc: '字符数' },
  { expr: 'CONCAT(s1, s2, ...)', desc: '字符串拼接' },
  { expr: 'CONCAT_WS(sep, s1, s2, ...)', desc: '指定分隔符拼接' },
  { expr: 'COS(x)', desc: '余弦' },
  { expr: 'CURDATE()', desc: '当前日期', dialects: ['mysql', 'doris'] },
  { expr: 'CURTIME()', desc: '当前时间', dialects: ['mysql', 'doris'] },
  { expr: 'DATE(x)', desc: '提取日期部分' },
  { expr: 'DATE_ADD(date, INTERVAL n unit)', desc: '日期加', dialects: ['mysql', 'doris'] },
  { expr: 'DATE_SUB(date, INTERVAL n unit)', desc: '日期减', dialects: ['mysql', 'doris'] },
  { expr: 'DATE_FORMAT(date, format)', desc: '日期格式化', dialects: ['mysql', 'doris'] },
  { expr: 'DATEDIFF(d1, d2)', desc: '两日期相差天数', dialects: ['mysql', 'doris'] },
  { expr: 'DAY(date)', desc: '提取日' },
  { expr: 'DAYOFWEEK(date)', desc: '星期几', dialects: ['mysql', 'doris'] },
  { expr: 'DAYOFYEAR(date)', desc: '一年中第几天', dialects: ['mysql', 'doris'] },
  { expr: 'EXP(x)', desc: 'e 的 x 次方' },
  { expr: 'FLOOR(x)', desc: '向下取整' },
  { expr: 'FORMAT(x, n)', desc: '千分位格式化保留 n 位', dialects: ['mysql', 'doris'] },
  { expr: 'HOUR(time)', desc: '提取小时' },
  { expr: 'IF(cond, t, f)', desc: '条件判断', dialects: ['mysql', 'doris'] },
  { expr: 'IFNULL(x, y)', desc: '为空时取 y', dialects: ['mysql', 'doris'] },
  { expr: 'INSERT(str, pos, len, newstr)', desc: '字符串替换插入', dialects: ['mysql', 'doris'] },
  { expr: 'INSTR(str, substr)', desc: '子串位置', dialects: ['mysql', 'doris'] },
  { expr: 'LCASE(str)', desc: '转小写', dialects: ['mysql', 'doris'] },
  { expr: 'LEFT(str, n)', desc: '左侧 n 个字符' },
  { expr: 'LENGTH(str)', desc: '字节长度' },
  { expr: 'LOCATE(substr, str)', desc: '子串首次出现位置', dialects: ['mysql', 'doris'] },
  { expr: 'LOG(x)', desc: '自然对数' },
  { expr: 'LOG10(x)', desc: '以 10 为底对数' },
  { expr: 'LOWER(str)', desc: '转小写' },
  { expr: 'LPAD(str, n, pad)', desc: '左侧填充' },
  { expr: 'LTRIM(str)', desc: '去左空格' },
  { expr: 'MINUTE(time)', desc: '提取分钟' },
  { expr: 'MONTH(date)', desc: '提取月份' },
  { expr: 'NOW()', desc: '当前日期时间' },
  { expr: 'NULLIF(a, b)', desc: '相等则返回 NULL' },
  { expr: 'PI()', desc: '圆周率' },
  { expr: 'POWER(x, y)', desc: 'x 的 y 次方' },
  { expr: 'QUARTER(date)', desc: '季度', dialects: ['mysql', 'doris'] },
  { expr: 'RADIANS(x)', desc: '角度转弧度' },
  { expr: 'RAND()', desc: '随机数', dialects: ['mysql', 'doris'] },
  { expr: 'REPEAT(str, n)', desc: '重复字符串' },
  { expr: 'REPLACE(str, from, to)', desc: '替换子串' },
  { expr: 'RIGHT(str, n)', desc: '右侧 n 个字符' },
  { expr: 'ROUND(x, n)', desc: '四舍五入保留 n 位' },
  { expr: 'RPAD(str, n, pad)', desc: '右侧填充' },
  { expr: 'RTRIM(str)', desc: '去右空格' },
  { expr: 'SECOND(time)', desc: '提取秒' },
  { expr: 'SIGN(x)', desc: '符号' },
  { expr: 'SIN(x)', desc: '正弦' },
  { expr: 'SQRT(x)', desc: '平方根' },
  { expr: 'STR_TO_DATE(str, format)', desc: '字符串转日期', dialects: ['mysql', 'doris'] },
  { expr: 'SUBSTRING(str, pos, len)', desc: '截取子串' },
  { expr: 'SUBSTRING_INDEX(str, delim, count)', desc: '按分隔符截取', dialects: ['mysql', 'doris'] },
  { expr: 'TAN(x)', desc: '正切' },
  { expr: 'TIMESTAMPDIFF(unit, d1, d2)', desc: '两日期差值', dialects: ['mysql', 'doris'] },
  { expr: 'TRIM(str)', desc: '去两端空格' },
  { expr: 'UCASE(str)', desc: '转大写', dialects: ['mysql', 'doris'] },
  { expr: 'UNIX_TIMESTAMP()', desc: 'UNIX 时间戳', dialects: ['mysql', 'doris'] },
  { expr: 'UPPER(str)', desc: '转大写' },
  { expr: 'WEEK(date)', desc: '一年中第几周', dialects: ['mysql', 'doris'] },
  { expr: 'YEAR(date)', desc: '提取年份' }
];

// @AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题#50）按数据源类型过滤函数面板：MySQL/Doris 专属函数不展示给 PostgreSQL/OpenGauss 数据源
const DIALECT_BY_DS_TYPE = {
  mysql: 'mysql',
  doris: 'doris',
  postgresql: 'postgres',
  opengauss: 'postgres'
};

/**
 * 按数据源类型返回可用函数列表：
 * - mysql→mysql、doris→doris、postgresql/opengauss→postgres；
 * - 未登记映射的类型（api/excel/未知）返回全量；函数未标 dialects 视为全方言可用。
 */
export function filterCalcFunctions(dsType) {
  const dialect = DIALECT_BY_DS_TYPE[String(dsType || '').toLowerCase()];
  if (!dialect) return CALC_FUNCTIONS;
  return CALC_FUNCTIONS.filter(fn => !fn.dialects || fn.dialects.includes(dialect));
}
