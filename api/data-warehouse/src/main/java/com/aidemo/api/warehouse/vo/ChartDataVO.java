// by [GLM] CHB
package com.aidemo.api.warehouse.vo;
import com.aidemo.api.warehouse.provider.QueryResult;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;
import java.util.Map;
/**
 * 图表数据响应
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChartDataVO {
    /** 字段列表 */
    private List<FieldItem> fields;
    /** 数据行 */
    private List<Map<String, Object>> rows;
    /** 总行数 */
    private long total;
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FieldItem {
        /** 查询结果列名（维度=origin_name，度量=f{i} 别名），同时是数据行的取值键 */
        private String name;
        private String originName;
        private String type;
        private int deType;
        /** 字段中文显示名（来自数据集字段元数据），前端仅用于展示，可为 null */
        private String label;
    }
    public static ChartDataVO fromQueryResult(QueryResult qr) {
        ChartDataVO vo = new ChartDataVO();
        if (qr.getFields() != null) {
            vo.setFields(qr.getFields().stream().map(f -> {
                FieldItem item = new FieldItem();
                item.setName(f.getName());
                item.setOriginName(f.getName());
                item.setType(f.getType());
                item.setDeType(mapDeType(f.getType()));
                item.setLabel(f.getComment());
                return item;
            }).toList());
        }
        vo.setRows(qr.getRows());
        vo.setTotal(qr.getTotal());
        return vo;
    }
    private static int mapDeType(String sqlType) {
        if (sqlType == null) {
            return 0;
        }
        String upper = sqlType.toUpperCase();
        if (upper.contains("INT") || upper.contains("BIGINT")) {
            return 2;
        }
        if (upper.contains("DECIMAL") || upper.contains("FLOAT") || upper.contains("DOUBLE") || upper.contains("NUMERIC")) {
            return 3;
        }
        if (upper.contains("DATE") || upper.contains("TIME")) {
            return 1;
        }
        return 0;
    }
}
