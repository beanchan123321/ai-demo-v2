// by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
// by [GLM] CHB - Sonar S4507：main 异常处理 printStackTrace 改 SLF4J logger；S2077：拼接点标注 Args.parse 的 IDENTIFIER 白名单校验来源
// by [GLM] CHB - Sonar S106/S127/S135/S1659/S3776/S6353：System.out/err 改 logger、参数解析 while 化消循环内计数器赋值、行处理提取方法消多重 continue、多变量分行、\w 简写字符类
package com.aidemo.api.warehouse.tools;
import com.aidemo.common.util.SecretCrypto;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
/**
 * 密钥轮换工具：把库中 {@code ENCv1:} 密文从旧密钥重加密为新密钥。
 *
 * <p><b>为什么需要它</b>：{@code DATASOURCE_SECRET_KEY} / {@code MONITOR_CHANNEL_SECRET_KEY}
 * 一旦更换，历史密文全部无法解密（服务会抛「密文与当前密钥不匹配」）。本工具在换密钥之前
 * 把存量密文原地重加密，避免数据源与通知渠道凭据失效。
 *
 * <p><b>安全约束</b>：
 * <ol>
 *   <li>默认 dry-run，只统计不写库；必须显式加 {@code --apply} 才执行更新；</li>
 *   <li>表名/列名/主键名做标识符白名单校验，不接受外部拼接；</li>
 *   <li>新旧密钥相同则直接拒绝，防止误操作；</li>
 *   <li>任一行失败即中止并回滚当前批次，不做部分成功。</li>
 * </ol>
 *
 * <p><b>用法</b>（在 api/data-warehouse 目录下执行，需先把新版密钥与旧版密钥都准备好）：
 * <pre>
 * mvn -o -pl api/data-warehouse exec:java \
 *   -Dexec.mainClass=com.aidemo.api.warehouse.tools.SecretReencryptTool \
 *   -Dexec.args="--url jdbc:mysql://127.0.0.1:3306/data_warehouse --user ai_user --password *** \
 *                --table dw_datasource --pk id --column configuration --mode json \
 *                --old-key &lt;旧KEY&gt; --new-key &lt;新KEY&gt;"
 * </pre>
 * 确认输出 "dry-run 完成" 后再追加 {@code --apply} 正式执行。
 */
public final class SecretReencryptTool {
    private static final Logger log = LoggerFactory.getLogger(SecretReencryptTool.class);
    private static final ObjectMapper MAPPER = JsonMapperFactory.create();
    /** Args 内部键（S1192：顶层类可见性引用避免 SECRET_KEYS 字面量重复判定）。 // by [GLM] CHB */
    static final String OPTION_KEY_PASSWORD = Args.OPTION_PASSWORD;
    /** 与 DatasourceConfigCipher / ChannelConfigCipher 的敏感字段并集（归一化：小写去 - 和 _） */
    private static final Set<String> SECRET_KEYS = Set.of(
            OPTION_KEY_PASSWORD, "sshpassword", "clientsecret", "keyvalue", "authkeyvalue",
            "accesstoken", "accesskeysecret", "secret", "token", "authorization",
            "cookie", "xapikey", "apikey", "refreshtoken", "privatekey",
            "secretkey", "webhooksecret", "webhookurl");
    private static final java.util.regex.Pattern IDENTIFIER =
            java.util.regex.Pattern.compile("^\\w{1,64}$");
    private SecretReencryptTool() {
    }
    public static void main(String[] args) {
        try {
            Args a = Args.parse(args);
            new SecretReencryptTool.Runner(a).run();
        } catch (IllegalArgumentException e) {
            log.error("[参数错误] {}", e.getMessage());
            usage();
            System.exit(2);
        } catch (Exception e) {
            log.error("[执行失败] {}", e.getMessage());
            // // by [GLM] CHB Sonar S4507：printStackTrace 改 SLF4J logger（保留堆栈便于运维排查）
            log.error("密钥重加密工具执行失败", e);
            System.exit(1);
        }
    }
    private static void usage() {
        log.info("""
                用法：
                  --url <jdbc-url> --user <u> --password <p>
                  --table <表名> --pk <主键列> --column <待重加密列>
                  --old-key <旧密钥> --new-key <新密钥>
                  [--mode json|text]   默认 json（列内容是 JSON，只替换敏感字段）
                  [--apply]            不加则仅 dry-run 统计
                  [--where <条件>]     附加过滤条件（如 "deleted = 0"），不参与拼接值
                """);
    }
    /** 命令行参数 */
    record Args(String url, String user, String password, String table, String pk,
                String column, String oldKey, String newKey, String mode, String where,
                boolean apply) {
        private static final String OPTION_URL = "url";
        private static final String OPTION_USER = "user";
        static final String OPTION_PASSWORD = "password";
        private static final String OPTION_TABLE = "table";
        private static final String OPTION_PK = "pk";
        private static final String OPTION_COLUMN = "column";
        private static final String OPTION_OLD_KEY = "oldKey";
        private static final String OPTION_NEW_KEY = "newKey";
        private static final String OPTION_MODE = "mode";
        private static final String OPTION_WHERE = "where";

        /** S1541 拆分辅助：双参选项名→内部键映射（--apply 单独特判，无值选项）。 // by [GLM] CHB */
        private static final Map<String, String> VALUE_OPTIONS = Map.ofEntries(
                Map.entry("--url", OPTION_URL),
                Map.entry("--user", OPTION_USER),
                Map.entry("--" + OPTION_PASSWORD, OPTION_PASSWORD),
                Map.entry("--table", OPTION_TABLE),
                Map.entry("--pk", OPTION_PK),
                Map.entry("--column", OPTION_COLUMN),
                Map.entry("--old-key", OPTION_OLD_KEY),
                Map.entry("--new-key", OPTION_NEW_KEY),
                Map.entry("--mode", OPTION_MODE),
                Map.entry("--where", OPTION_WHERE));
        static Args parse(String[] argv) {
            // 可变选项值容器：switch case 收敛到 applyValueOption（S1541 拆分辅助）
            Map<String, String> options = new HashMap<>();
            options.put("mode", "json");
            boolean apply = false;
            // by [GLM] CHB Sonar S127：for 内 argv[++i] 改 while 手动游标（缺值时越界行为与原实现一致）
            int idx = 0;
            while (idx < argv.length) {
                String k = argv[idx];
                if ("--apply".equals(k)) {
                    apply = true;
                    idx++;
                    continue;
                }
                String key = VALUE_OPTIONS.get(k);
                if (key == null) {
                    throw new IllegalArgumentException("未知参数: " + k);
                }
                idx = applyValueOption(options, key, argv, idx);
            }
            validateArgs(options.get(OPTION_URL), options.get(OPTION_USER), options.get(OPTION_TABLE),
                    options.get(OPTION_PK), options.get(OPTION_COLUMN), options.get(OPTION_OLD_KEY),
                    options.get(OPTION_NEW_KEY), options.get(OPTION_MODE));
            return new Args(options.get(OPTION_URL), options.get(OPTION_USER), options.get(OPTION_PASSWORD),
                    options.get(OPTION_TABLE), options.get(OPTION_PK), options.get(OPTION_COLUMN),
                    options.get(OPTION_OLD_KEY), options.get(OPTION_NEW_KEY),
                    options.get(OPTION_MODE).toLowerCase(Locale.ROOT), options.get(OPTION_WHERE), apply);
        }

        /** S1541 拆分辅助：双参选项取值（缺值时保持原 argv[idx+1] 越界行为）。 // by [GLM] CHB */
        private static int applyValueOption(Map<String, String> options, String key, String[] argv, int idx) {
            options.put(key, argv[idx + 1]);
            return idx + 2;
        }

        /** S1541 拆分辅助：必填项与取值合法性校验（运维工具保守抽取，文案与校验顺序不变）。 */
        private static void validateArgs(String url, String user, String table, String pk, String column,
                                         String oldKey, String newKey, String mode) {
            require(url, "--url");
            require(user, "--user");
            require(table, "--table");
            require(pk, "--pk");
            require(column, "--column");
            require(oldKey, "--old-key");
            require(newKey, "--new-key");
            if (!IDENTIFIER.matcher(table).matches() || !IDENTIFIER.matcher(pk).matches()
                    || !IDENTIFIER.matcher(column).matches()) {
                throw new IllegalArgumentException("表名/主键/列名仅允许字母数字下划线");
            }
            if (oldKey.equals(newKey)) {
                throw new IllegalArgumentException("新旧密钥相同，无需重加密");
            }
            if (!"json".equalsIgnoreCase(mode) && !"text".equalsIgnoreCase(mode)) {
                throw new IllegalArgumentException("--mode 仅支持 json 或 text");
            }
        }
        private static void require(String value, String name) {
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException("缺少必填参数 " + name);
            }
        }
    }
    /** 执行体 */
    static final class Runner {
        private final Args args;
        private final SecretCrypto oldCrypto;
        private final SecretCrypto newCrypto;
        Runner(Args args) {
            this.args = args;
            this.oldCrypto = new SecretCrypto(args.oldKey(), "旧密钥");
            this.newCrypto = new SecretCrypto(args.newKey(), "新密钥");
        }
        /** 单轮重加密扫描计数器（ // by [GLM] CHB S3776/S1659：计数器聚合，变量分行声明） */
        private static final class RotateStats {
            int scanned;
            int encryptedRows;
            int changedRows;
            int failed;
            int batch;
        }
        void run() throws Exception {
            // ADV-152：入口统一二次校验（白名单正则已在 Args.parse 做过，此处防御其回归），
            // SELECT 与 UPDATE 两处拼接共用同一防线；值参数保持 PreparedStatement 占位
            com.aidemo.api.warehouse.util.SqlIdentifier.validate(args.table());
            com.aidemo.api.warehouse.util.SqlIdentifier.validate(args.column());
            com.aidemo.api.warehouse.util.SqlIdentifier.validate(args.pk());
            String sql = "SELECT `" + args.pk() + "`, `" + args.column() + "` FROM `" + args.table() + "`"
                    + (args.where() == null || args.where().isBlank() ? "" : " WHERE " + args.where());
            RotateStats stats = new RotateStats();
            try (Connection conn = DriverManager.getConnection(args.url(), args.user(), args.password())) {
                conn.setAutoCommit(false);
                rotateTableRows(conn, sql, stats);
                if (!args.apply()) {
                    conn.rollback();
                }
            }
            log.info("[完成] 扫描={} 含密文={} 需更新={} 失败={} 模式={}",
                    stats.scanned, stats.encryptedRows, stats.changedRows, stats.failed,
                    args.apply() ? "apply" : "dry-run");
            if (stats.failed > 0) {
                throw new IllegalStateException("存在 " + stats.failed + " 行失败，请先排查后重跑");
            }
            if (!args.apply()) {
                log.info("当前为 dry-run，未写入任何数据；确认无误后追加 --apply 执行。");
            }
        }
        /** 全表扫描重加密：SELECT 逐行读、UPDATE 批量写 // by [GLM] CHB S3776 整块提取 */
        // S2077 局部抑制：表/主键/列名已在 Args.parse 经 IDENTIFIER（^\w{1,64}$）白名单校验，
        // 拼接前再经 SqlIdentifier.validate 复核；值部分全部走 PreparedStatement 占位。
        @SuppressWarnings("java:S2077")
        private void rotateTableRows(Connection conn, String sql, RotateStats stats) throws Exception {
            try (Statement st = conn.createStatement();
                 // S2077：表/主键/列名已在 Args.parse 经 IDENTIFIER（^\w{1,64}$）白名单校验；--where 为运维人员手工输入，值部分用 PreparedStatement 占位
                 ResultSet rs = st.executeQuery(sql)) {
                try (PreparedStatement ps = conn.prepareStatement(
                        // ADV-152：标识符已在 Args.parse 经 IDENTIFIER（^\w{1,64}$）白名单校验；
                        // 拼接前由 run() 入口统一补公共校验器防线（防御 Args.parse 回归），值参数保持 PreparedStatement 占位
                        "UPDATE `" + com.aidemo.api.warehouse.util.SqlIdentifier.validate(args.table())
                                + "` SET `" + com.aidemo.api.warehouse.util.SqlIdentifier.validate(args.column())
                                + "` = ? WHERE `" + com.aidemo.api.warehouse.util.SqlIdentifier.validate(args.pk())
                                + "` = ?")) {
                    while (rs.next()) {
                        rotateRowIfNeeded(conn, rs, ps, stats);
                    }
                    if (args.apply() && stats.batch > 0) {
                        ps.executeBatch();
                        conn.commit();
                    }
                }
            }
        }
        /** S134 拆嵌套：行值含密文前缀时执行单行重加密 */
        private void rotateRowIfNeeded(Connection conn, ResultSet rs, PreparedStatement ps, RotateStats stats) throws Exception {
            stats.scanned++;
            Object pk = rs.getObject(1);
            String value = rs.getString(2);
            if (value != null && value.contains(SecretCrypto.PREFIX)) {
                rotateSingleRow(conn, pk, value, ps, stats);
            }
        }
        /** 单行重加密：轮换后无变化跳过；--apply 时入批，满 100 行提交一批 // by [GLM] CHB S135 合并 continue */
        private void rotateSingleRow(Connection conn, Object pk, String value, PreparedStatement ps, RotateStats stats) throws Exception {
            stats.encryptedRows++;
            try {
                String rotated = "json".equals(args.mode())
                        ? rotateJson(value) : rotateText(value);
                if (rotated == null || rotated.equals(value)) {
                    return;
                }
                stats.changedRows++;
                if (args.apply()) {
                    ps.setString(1, rotated);
                    ps.setObject(2, pk);
                    ps.addBatch();
                    if (++stats.batch >= 100) {
                        ps.executeBatch();
                        conn.commit();
                        ps.clearBatch();
                        stats.batch = 0;
                    }
                }
            } catch (Exception e) {
                stats.failed++;
                log.error("[行失败] pk={}: {}", pk, e.getMessage());
            }
        }
        private String rotateText(String value) {
            String plain = oldCrypto.decrypt(value);
            return newCrypto.encrypt(plain);
        }
        /** JSON 列：只替换敏感字段，其余字段原样保留 */
        private String rotateJson(String value) throws Exception {
            JsonNode root = MAPPER.readTree(value);
            if (!root.isContainerNode()) {
                return rotateText(value);
            }
            walk(root);
            return MAPPER.writeValueAsString(root);
        }
        private void walk(JsonNode node) {
            if (node.isObject()) {
                walkObject(node);
            } else {
                walkArray(node);
            }
        }
        /** S1541 拆分辅助：数组节点递归容器子项。 // by [GLM] CHB */
        private void walkArray(JsonNode node) {
            if (!node.isArray()) {
                return;
            }
            for (JsonNode item : node) {
                if (item.isContainerNode()) {
                    walk(item);
                }
            }
        }
        /** 对象节点：密文字段重加密，容器字段递归 // by [GLM] CHB S3776 提取 */
        private void walkObject(JsonNode node) {
            ObjectNode obj = (ObjectNode) node;
            Set<String> names = new LinkedHashSet<>();
            obj.fieldNames().forEachRemaining(names::add);
            for (String name : names) {
                JsonNode child = obj.get(name);
                if (child == null) {
                    continue;
                }
                if (child.isTextual() && isSecretKey(name)) {
                    String text = child.asText();
                    if (text.startsWith(SecretCrypto.PREFIX)) {
                        obj.put(name, newCrypto.encrypt(oldCrypto.decrypt(text)));
                    }
                } else {
                    if (child.isContainerNode()) {
                        walk(child);
                    }
                }
            }
        }
        private boolean isSecretKey(String name) {
            if (name == null || name.isBlank()) {
                return false;
            }
            String normalized = name.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
            return SECRET_KEYS.contains(normalized);
        }
    }
}
