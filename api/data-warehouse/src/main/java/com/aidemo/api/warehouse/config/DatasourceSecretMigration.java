package com.aidemo.api.warehouse.config;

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
 * 数据源配置历史明文迁移：启动时把 dw_datasource.configuration 里仍是明文的密码/密钥就地加密。
 *
 * <p>这里刻意用 JdbcTemplate 读「库中原始值」而不是走 Mapper：Mapper 的 TypeHandler 会在读取时解密，
 * 拿到的永远是明文，无法判断库里到底存的是密文还是明文，会导致每次启动都重复加密。</p>
 *
 * <p>幂等：已加密（ENCv1: 前缀）的配置扫描不到明文敏感字段，直接跳过。</p>
 */
//@AI-GEN:2026-10-22 [NEW] by [Bolt]
@Slf4j
@Component
@Order(30)
@RequiredArgsConstructor
public class DatasourceSecretMigration implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        try {
            migrate();
        } catch (Exception e) {
            log.error("[DatasourceSecretMigration] 数据源凭据加密迁移失败：{}", e.getMessage(), e);
        }
    }

    private void migrate() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, name, configuration FROM dw_datasource WHERE deleted = 0");
        if (rows.isEmpty()) {
            return;
        }
        int encrypted = 0;
        for (Map<String, Object> row : rows) {
            Object id = row.get("id");
            String raw = row.get("configuration") == null ? null : String.valueOf(row.get("configuration"));
            if (!DatasourceConfigCipher.hasPlaintextSecrets(raw)) {
                continue;
            }
            try {
                String cipherText = DatasourceConfigCipher.encrypt(raw);
                jdbcTemplate.update("UPDATE dw_datasource SET configuration = ? WHERE id = ?", cipherText, id);
                encrypted++;
                log.info("[DatasourceSecretMigration] 数据源凭据已加密：id={}, name={}", id, row.get("name"));
            } catch (Exception e) {
                log.error("[DatasourceSecretMigration] 加密失败，id={}, name={}：{}", id, row.get("name"), e.getMessage());
            }
        }
        if (encrypted > 0) {
            log.info("[DatasourceSecretMigration] 迁移完成：加密 {} 个数据源，共扫描 {} 个", encrypted, rows.size());
        } else {
            log.info("[DatasourceSecretMigration] 检查完成：{} 个数据源均为密文或无需加密", rows.size());
        }
    }
}
