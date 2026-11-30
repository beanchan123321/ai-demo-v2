// by [GLM] 等保2.0 B2-C3：可逆加密 → 摘要存储，兼容历史明文/ENCv1
package com.aidemo.api.warehouse.config;
import com.aidemo.common.util.SecretCrypto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Map;
/**
 * 发布接口令牌迁移：把库中的明文 / {@code ENCv1} 可逆密文统一改成 {@code SHA-256(盐+明文)} 摘要。
 *
 * <p><b>为什么不再加密（B2-C3）</b>：ENCv1 的密钥与数据库同处一份配置，拿到库即可还原全部令牌；
 * 令牌是长期凭据，服务端没有任何「需要还原明文」的场景（校验只需重算摘要），
 * 因此只存摘要——库泄露也无法反推令牌。
 *
 * <p><b>兼容</b>：迁移是幂等的，逐行处理：
 * <ol>
 *   <li>已有 {@code token_hash} 的行直接跳过；</li>
 *   <li>否则读出 {@code token}（绕过 TypeHandler，拿到原始存储值），ENCv1 则解密，得到明文；</li>
 *   <li>写入新的盐与摘要，并把 {@code token} 置空串。</li>
 * </ol>
 * 迁移后老调用方手里的令牌保持不变，无需重新分发。
 *
 * <p>启动顺序 {@code @Order(35)} 保持不变，早于业务组件。
 */
@Slf4j
@Component
@Order(35)
@RequiredArgsConstructor
public class PublishedApiTokenMigration implements ApplicationRunner {
    private static final int TOKEN_COLUMN_LENGTH = 255;
    private final JdbcTemplate jdbcTemplate;
    @Override
    public void run(ApplicationArguments args) {
        try {
            widenTokenColumn();
            ensureHashColumns();
            migrate();
        } catch (Exception e) {
            log.error("[PublishedApiTokenMigration] 发布接口令牌摘要迁移失败：{}", e.getMessage(), e);
        }
    }
    private void widenTokenColumn() {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT CHARACTER_MAXIMUM_LENGTH AS len FROM information_schema.COLUMNS "
                            + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'dw_published_api' "
                            + "AND COLUMN_NAME = 'token'");
            if (rows.isEmpty()) {
                return;
            }
            Object len = rows.get(0).get("len");
            if (len != null && Long.parseLong(String.valueOf(len)) >= TOKEN_COLUMN_LENGTH) {
                return;
            }
            jdbcTemplate.execute("ALTER TABLE dw_published_api MODIFY COLUMN token VARCHAR("
                    + TOKEN_COLUMN_LENGTH + ") NOT NULL COMMENT '历史令牌（明文/ENCv1，已废弃）'");
            log.info("[PublishedApiTokenMigration] token 列长度由 {} 扩至 {}，用于兼容历史密文", len, TOKEN_COLUMN_LENGTH);
        } catch (Exception e) {
            log.warn("[PublishedApiTokenMigration] token 列长度检查/扩展失败：{}", e.getMessage());
        }
    }
    private void ensureHashColumns() {
        addColumnIfAbsent("token_hash", "VARCHAR(64) DEFAULT NULL COMMENT '令牌摘要 SHA-256(salt+明文)' AFTER token");
        addColumnIfAbsent("token_salt", "VARCHAR(64) DEFAULT NULL COMMENT '令牌盐' AFTER token_hash");
    }
    private void addColumnIfAbsent(String column, String definition) {
        // ADV-152：column 名当前仅来自本类 ensureHashColumns 的固定常量（token_hash/token_salt）；
        // 拼接前补公共标识符白名单防线（^[A-Za-z0-9_$]+$，≤64），definition 为代码内常量非外部输入
        com.aidemo.api.warehouse.util.SqlIdentifier.validate(column);
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'dw_published_api' "
                        + "AND COLUMN_NAME = ?", Integer.class, column);
        if (count != null && count > 0) {
            return;
        }
        jdbcTemplate.execute("ALTER TABLE dw_published_api ADD COLUMN " + column + " " + definition); // NOSONAR: 标识符已过白名单校验
        log.info("[PublishedApiTokenMigration] 已新增列 dw_published_api.{}", column);
    }
    private void migrate() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, name, token, token_hash FROM dw_published_api "
                        + "WHERE token IS NOT NULL AND token <> ''");
        if (rows.isEmpty()) {
            log.info("[PublishedApiTokenMigration] 检查完成：无待迁移令牌");
            return;
        }
        int migrated = 0;
        for (Map<String, Object> row : rows) {
            Object id = row.get("id");
            Object existingHash = row.get("token_hash");
            if (existingHash != null && !String.valueOf(existingHash).isEmpty()) {
                continue;
            }
            String raw = String.valueOf(row.get("token"));
            try {
                String plaintext = SecretCrypto.isEncrypted(raw)
                        ? DatasourceConfigCipher.crypto().decrypt(raw)
                        : raw;
                String salt = PublishedApiTokenCodec.newSalt();
                String hash = PublishedApiTokenCodec.hash(salt, plaintext);
                jdbcTemplate.update(
                        "UPDATE dw_published_api SET token = '', token_hash = ?, token_salt = ? WHERE id = ?",
                        hash, salt, id);
                migrated++;
                log.info("[PublishedApiTokenMigration] 令牌已转为摘要：id={}, name={}", id, row.get("name"));
            } catch (Exception e) {
                log.error("[PublishedApiTokenMigration] 迁移失败，id={}, name={}：{}",
                        id, row.get("name"), e.getMessage());
            }
        }
        log.info("[PublishedApiTokenMigration] 迁移完成：{} 个令牌转为摘要，共扫描 {} 个", migrated, rows.size());
    }
}
