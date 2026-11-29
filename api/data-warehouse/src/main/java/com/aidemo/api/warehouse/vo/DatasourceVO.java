// by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
// by [GLM] CHB N4/COD-DATA-01 掩码缺口：apiDefinitions[].auth 掩码 keyValue/clientSecret/password/token/secret；
// headers 键名小写包含 authorization/cookie/token/secret/key 一律掩码（原仅精确匹配 authorization/cookie/x-api-key）；
// 掩码哨兵沿用现有 "******" 常量，编辑回显由 DatasourceServiceImpl#mergeMaskedConfiguration 的 auth 还原分支闭环
// by [GLM] CHB - Sonar S3776/S1192/S1117：脱敏逻辑提取私有方法、JSON 字段名提常量、lambda 参数 name 改 fieldName
package com.aidemo.api.warehouse.vo;
import com.aidemo.api.warehouse.entity.DwDatasource;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import java.time.LocalDateTime;
@Slf4j
@Data
@Schema(description = "数据源VO")
public class DatasourceVO {
    private static final String FIELD_PASSWORD = "password";
    private static final String FIELD_PRIVATE_KEY = "privateKey";
    private static final String FIELD_SSH = "ssh";
    private static final String FIELD_API_DEFINITIONS = "apiDefinitions";
    private static final String FIELD_HEADERS = "headers";
    private static final String FIELD_AUTH = "auth";
    @JsonSerialize(using = ToStringSerializer.class)
    @Schema(description = "ID")
    private Long id;
    @Schema(description = "数据源名称")
    private String name;
    @Schema(description = "描述")
    private String description;
    @Schema(description = "类型: mysql / api")
    private String type;
    @Schema(description = "连接配置(JSON, 脱敏返回)")
    private String configuration;
    @Schema(description = "状态: success / error / unknown")
    private String status;
    @Schema(description = "数据库版本")
    private String version;
    @Schema(description = "创建人")
    private String createBy;
    @Schema(description = "创建时间")
    private LocalDateTime createTime;
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;
    public static DatasourceVO fromEntity(DwDatasource entity) {
        DatasourceVO vo = new DatasourceVO();
        BeanUtils.copyProperties(entity, vo);
        return vo;
    }
    private static final ObjectMapper MASK_MAPPER = JsonMapperFactory.create();
    private static final String MASK = "******";
    /**
     * 脱敏 configuration：使用 JSON 解析精确处理敏感字段
     * - 通用：任意类型隐藏顶层 password 与 ssh.password/ssh.privateKey
     * - API: 隐藏 Authorization/Bearer 等认证 header（键名小写含 authorization/cookie/token/secret/key）
     *       及 apiDefinitions[].auth 的 keyValue/clientSecret/password/token/secret
     * // by [GLM] ZR 等保整改：由仅 mysql 扩展为全类型（postgresql/doris/ssh 凭据此前漏掩）
     * // by [GLM] CHB N4：auth 凭据与 header 键名模糊匹配补掩
     */
    public void maskSensitiveFields() {
        if (configuration == null) {
            return;
        }
        try {
            ObjectNode root = (ObjectNode) MASK_MAPPER.readTree(configuration);
            maskRootCredentials(root);
            maskApiDefinitions(root);
            configuration = MASK_MAPPER.writeValueAsString(root);
        } catch (Exception e) {
            log.warn("脱敏 configuration 失败, 使用原始值: {}", e.getMessage());
        }
    }
    /** 通用：顶层 password 与 ssh.password/ssh.privateKey 掩码 */
    private void maskRootCredentials(ObjectNode root) {
        if (root.has(FIELD_PASSWORD)) {
            root.put(FIELD_PASSWORD, MASK);
        }
        if (root.has(FIELD_SSH) && root.get(FIELD_SSH).isObject()) {
            ObjectNode ssh = (ObjectNode) root.get(FIELD_SSH);
            if (ssh.has(FIELD_PASSWORD)) {
                ssh.put(FIELD_PASSWORD, MASK);
            }
            if (ssh.has(FIELD_PRIVATE_KEY)) {
                ssh.put(FIELD_PRIVATE_KEY, MASK);
            }
        }
    }
    /** API 类型：逐个 apiDefinition 掩码 headers 与 auth 凭据 */
    private void maskApiDefinitions(ObjectNode root) {
        if (!"api".equals(type) || !root.has(FIELD_API_DEFINITIONS) || !root.get(FIELD_API_DEFINITIONS).isArray()) {
            return;
        }
        for (JsonNode apiDef : root.get(FIELD_API_DEFINITIONS)) {
            if (!apiDef.isObject()) {
                continue;
            }
            ObjectNode defNode = (ObjectNode) apiDef;
            maskSensitiveHeaders(defNode);
            maskAuthCredentials(defNode);
        }
    }
    /** headers：键名小写包含 authorization/cookie/token/secret/key 即掩码 */
    private void maskSensitiveHeaders(ObjectNode defNode) {
        if (!defNode.has(FIELD_HEADERS) || !defNode.get(FIELD_HEADERS).isObject()) {
            return;
        }
        ObjectNode headers = (ObjectNode) defNode.get(FIELD_HEADERS);
        headers.fieldNames().forEachRemaining(fieldName -> {
            String lower = fieldName.toLowerCase();
            if (isSensitiveHeaderName(lower)) {
                headers.put(fieldName, MASK);
            }
        });
    }
    /** 敏感 header 名判定（小写包含即命中）// by [GLM] CHB S1067 提取 */
    private static boolean isSensitiveHeaderName(String lower) {
        return lower.contains("authorization") || lower.contains("cookie")
                || lower.contains("token") || isSensitiveHeaderKeySuffix(lower);
    }
    /** header 名敏感后缀判定：secret/key 前缀分段（S1067 条件数收敛） */
    private static boolean isSensitiveHeaderKeySuffix(String lower) {
        return lower.contains("secret") || lower.contains("key");
    }
    /** 敏感 auth 字段名判定（精确匹配 OAuth/签名类凭据键）// by [GLM] CHB S1067 提取 */
    private static boolean isSensitiveAuthName(String lower) {
        return lower.equals("keyvalue") || lower.equals("clientsecret")
                || lower.equals(FIELD_PASSWORD) || isSensitiveAuthTokenName(lower);
    }
    /** auth 字段名 token/secret 精确匹配分段（S1067 条件数收敛） */
    private static boolean isSensitiveAuthTokenName(String lower) {
        return lower.equals("token") || lower.equals("secret");
    }
    /** auth：OAuth/签名类凭据（keyValue/clientSecret/password/token/secret）掩码 */
    private void maskAuthCredentials(ObjectNode defNode) {
        if (!defNode.has(FIELD_AUTH) || !defNode.get(FIELD_AUTH).isObject()) {
            return;
        }
        ObjectNode auth = (ObjectNode) defNode.get(FIELD_AUTH);
        auth.fieldNames().forEachRemaining(fieldName -> {
            String lower = fieldName.toLowerCase();
            if (isSensitiveAuthName(lower)) {
                auth.put(fieldName, MASK);
            }
        });
    }
}
