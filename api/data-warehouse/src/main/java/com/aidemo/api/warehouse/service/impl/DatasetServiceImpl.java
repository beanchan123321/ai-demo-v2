// by [GLM] CHB - Sonar 残项：S107 预览分支参数打包 record、S1172 删未用参数、S8491 悬空 Javadoc 归位、S1192 复用 TYPE_EXCEL、S125 注释改写
// by [GLM] CHB - 数据集预览分页上提顶层 ORDER BY，修复按日期等维度展示时结果乱序
// by [GLM] CHB - 数据集列表页数据源名称批查（selectByIds），消除逐行 selectById 的 N+1（压测 P1：每页最多 1+200 次查询）
// by [GLM] CHB - SEC-010：计算字段表达式校验改调 BiSqlValidator AST 白名单（替代 contains 黑名单），试算 SQL 改为「SELECT (表达式) FROM ( 原SQL先过 BiSqlValidator ) t LIMIT 1」防表达式逃逸、Doris 表名补标识符白名单；SEC-025 对外异常文案收敛
package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.client.DataBiClient; // by CHB（引用关系改走服务调用，不跨库）
import com.aidemo.api.warehouse.client.MonitorRefClient; // by CHB（监控侧引用：监控规则/AI 报告任务）
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.entity.DwPublishedApi; // by [GLM] ZR（发布接口引用通道）
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMetaMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.provider.ApiProvider;
import com.aidemo.api.warehouse.provider.BiProvider;
import com.aidemo.api.warehouse.provider.FieldInfo;
import com.aidemo.api.warehouse.provider.ProviderFactory;
import com.aidemo.api.warehouse.provider.QueryResult;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.service.PublishedApiParamGuard;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.support.SemanticRoleResolver;
import com.aidemo.api.warehouse.vo.DatasetCalcFieldRequest;
import com.aidemo.api.warehouse.vo.DatasetFieldBatchEditRequest;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.api.warehouse.vo.DatasetPreviewRequest;
import com.aidemo.api.warehouse.vo.DatasetTableRequest;
import com.aidemo.api.warehouse.vo.DatasetTableVO;
import com.aidemo.api.warehouse.vo.DatasetUserContext;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.PageBounds;
import com.alibaba.druid.pool.DruidDataSource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Locale;
import java.util.stream.Collectors;
import com.aidemo.common.util.SqlLikeEscape;
@Slf4j
@Service
@RequiredArgsConstructor
public class DatasetServiceImpl implements DatasetService {
    /** 等保加固：预览 LIMIT 硬上限 // by [GLM] ZR */
    private static final int MAX_PREVIEW_LIMIT = 1000;
    /** 数据集类型与 SQL 拼接片段常量（S1192） */
    private static final String TYPE_EXCEL = "excel";
    private static final String TYPE_DORIS = "doris";
    private static final String SQL_SELECT_PREFIX = "SELECT ";
    private static final String SQL_WHERE_PREFIX = " WHERE ";
    private static final String SQL_LIMIT_PREFIX = " LIMIT ";
    private static final String SQL_OFFSET_PREFIX = " OFFSET ";
    /**
     * ADV-152 统一动态标识符白名单（Sonar S2077）：统一委托公共校验器
     * {@link com.aidemo.api.warehouse.util.SqlIdentifier#validateOrThrow}
     * （内部走 {@code validate}：^[A-Za-z0-9_$]+$，≤64 字符），IAE→BusinessException
     * 映射集中在公共校验器，异常摘要经截断，避免各服务重复拼接原始标识符。
     */
    private static String sanitizeIdentifier(String identifier) {
        return com.aidemo.api.warehouse.util.SqlIdentifier.validateOrThrow(identifier, "Doris 标识符");
    }
    /** Doris 明细分页 COUNT 模板（表名经 sanitizeIdentifier 白名单后拼接，值无参数） */
    private static final String DORIS_COUNT_SQL = "SELECT COUNT(*) FROM `%s`";
    /** Doris 物化表 COUNT 模板（datahub 库，表名经 sanitizeIdentifier 白名单后拼接） */
    private static final String DORIS_MATERIALIZED_COUNT_SQL = "SELECT COUNT(*) FROM `datahub`.`%s`";
    private static final String DEFAULT_FIELD_TYPE = "VARCHAR";
    private static final String FIELD_TABLE = "table";
    private static final String FIELD_API_DEFINITION_INDEX = "apiDefinitionIndex";
    private static final String FIELD_PARAMS = "params";
    /** 简单标识符白名单（字母/数字/下划线；S6353 \w 简写） */
    private static final String SIMPLE_IDENTIFIER_REGEX = "^\\w+$";
    /**
     * 【等保2.0 B3-3】分页参数硬上限。pageSize 无上限时调用方可一次拉全表（放大为 DB 压力与
     * 内存/带宽消耗），pageNum 过大时 {@code (pageNum - 1) * pageSize} 会 int 溢出成负数 offset，
     * 进而生成非法 LIMIT/OFFSET。上限统一由 com.aidemo.common.util.PageBounds 提供。
     */
    private static final int DEFAULT_PAGE_SIZE = 100;
    private static int safePageNum(Integer pageNum) {
        return PageBounds.safePageNum(pageNum);
    }
    private static int safePageSize(Integer pageSize) {
        // 数据集预览默认一页 100 行（比后台管理列表的 10 行更贴合数据浏览习惯）
        return PageBounds.safePageSize(pageSize, DEFAULT_PAGE_SIZE);
    }
    private static int safeOffset(int pageNum, int pageSize) {
        return PageBounds.safeOffset(pageNum, pageSize);
    }
    /**
     * 【等保2.0 B3-6】数据库错误对外收敛。原始异常信息常带表名/列名/SQL 片段/内网地址/账号，
     * 直接回显给前端等于交出库结构（可被用来枚举表、构造注入）。统一改为固定文案 + 错误编号，
     * 完整堆栈只落服务端日志，运维凭编号定位。
     */
    private BusinessException dbError(String scene, Exception e) {
        String errorId = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        log.error("{}失败 errorId={}", scene, errorId, e);
        return new BusinessException(scene + "失败，请稍后重试或联系管理员（错误编号 " + errorId + "）");
    }
    private final DwDatasetTableMapper tableMapper;
    private final DwDatasetFieldMapper fieldMapper;
    private final DwDatasourceMapper datasourceMapper;
    private final ProviderFactory providerFactory;
    private final ObjectMapper objectMapper;
    private final BiSqlValidator biSqlValidator;
    private final SqlParamInjector sqlParamInjector;
    private final DorisConfig dorisConfig;
    private final com.aidemo.api.warehouse.mapper.DwPublishedApiMapper publishedApiMapper; // by [GLM] ZR（引用关系与删除拦截纳入发布接口通道）
    private final PublishedApiParamGuard publishedApiParamGuard; // by [GLM] ZR（编辑已发布数据集时的参数准入复核）
    private final DataBiClient dataBiClient; // by CHB（大屏引用关系走 data-bi 服务调用）
    private final MonitorRefClient monitorRefClient; // by CHB（监控规则/AI 报告任务引用走 monitor-service）
    private final DwDatasetFieldMetaMapper fieldMetaMapper; // 字段语义角色声明（管理页与 catalog 共用解析）
    /**
     * 引用检查服务不可用时的删除策略开关（默认 fail-closed 拦截）。
     * 仅单模块调试环境（data-bi/monitor 未启动）临时置 true 放行；生产保持 false。
     * 改此值需重启生效（@Value 非 RefreshScope）。 // by [GLM] CHB（P1 fail-open 修复）
     */
    @org.springframework.beans.factory.annotation.Value("${warehouse.ref-check.fail-open:false}")
    private boolean refCheckFailOpen;

    private com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient sharedDorisJdbcClient;
    private final java.util.concurrent.atomic.AtomicReference<com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient> fallbackDorisJdbcClient =
            new java.util.concurrent.atomic.AtomicReference<>();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSharedDorisJdbcClient(com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient sharedDorisJdbcClient) {
        this.sharedDorisJdbcClient = sharedDorisJdbcClient;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.aidemo.api.warehouse.mapper.DwSyncTaskMapper syncTaskMapper;

    private JdbcTemplate getDorisJdbcTemplate() {
        if (sharedDorisJdbcClient != null) {
            return sharedDorisJdbcClient.getJdbcTemplate();
        }
        com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient cached = fallbackDorisJdbcClient.get();
        if (cached == null) {
            com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient created =
                    new com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient(dorisConfig);
            cached = fallbackDorisJdbcClient.compareAndSet(null, created) ? created : fallbackDorisJdbcClient.get();
        }
        return cached.getJdbcTemplate();
    }
    /**
     * 分页查询数据集
     *
     * @param groupId  分组 ID
     * @param keyword  关键词
     * @param pageNum  页码
     * @param pageSize 每页数量
     * @return 分页结果
     */
    @Override
    public PageResult<DatasetTableVO> page(Long groupId, String keyword, int pageNum, int pageSize) {
        log.info("数据集分页查询, groupId={}, keyword={}", groupId, keyword);
        int total = tableMapper.countList(groupId, keyword);
        int pn = safePageNum(pageNum);
        int ps = safePageSize(pageSize);
        int offset = safeOffset(pn, ps);
        // by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        List<DwDatasetTable> list = tableMapper.selectList(groupId, SqlLikeEscape.escape(keyword), offset, ps);
        Map<Long, String> dsNames = datasourceNamesOf(list);
        List<DatasetTableVO> voList = list.stream()
                .map(t -> toVO(t, dsNames))
                .collect(Collectors.toList());
        return PageResult.of(voList, (long) total, pn, ps);
    }
    /**
     * 根据 ID 查询数据集详情
     *
     * @param id 数据集 ID
     * @return 数据集详情
     */
    @Override
    public DatasetTableVO getById(Long id) {
        log.info("[getById] 查询数据集详情, id={}", id);
        DwDatasetTable t = tableMapper.selectById(id);
        if (t == null) {
            throw new BusinessException("数据集不存在");
        }
        return toVO(t);
    }
    @Override
    public DwDatasetTable getEntityById(Long id) {
        DwDatasetTable t = tableMapper.selectById(id);
        if (t == null) {
            throw new BusinessException("数据集不存在");
        }
        return t;
    }
    /**
     * 根据分组 ID 查询数据集列表
     *
     * @param groupId 分组 ID
     * @return 数据集列表
     */
    @Override
    public List<DatasetTableVO> listByGroupId(Long groupId) {
        log.info("[listByGroupId] 查询分组下数据集, groupId={}", groupId);
        return tableMapper.selectByGroupId(groupId).stream()
                .map(this::toVO)
                .collect(Collectors.toList());
    }
    /**
     * 【等保2.0】数据集写操作所有权校验：仅创建者本人（或超管 admin、历史无主数据集）可修改/删除，
     * 防止同角色普通用户横向篡改他人数据集。
     */
    @Override
    public void assureWriteAccess(Long tableId, String operatorName) {
        DwDatasetTable table = tableMapper.selectById(tableId);
        if (table == null) {
            throw new BusinessException("数据集不存在");
        }
        String owner = table.getCreateBy();
        if (isOwnerUnrestricted(owner, operatorName)) {
            return;
        }
        log.warn("【等保2.0】数据集所有权拦截: operator={}, owner={}, tableId={}", operatorName, owner, tableId);
        throw new BusinessException(403, "仅数据集创建者可执行该操作");
    }

    /** S1067 条件链拆分：无主数据集/创建者本人/超管直接放行 */
    private static boolean isOwnerUnrestricted(String owner, String operatorName) {
        return owner == null || owner.isBlank() || owner.equals(operatorName) || "admin".equals(operatorName);
    }

    /** 【等保2.0】按字段定位所属数据集后做所有权校验 */
    @Override
    public void assureFieldWriteAccess(Long fieldId, String operatorName) {
        DwDatasetField field = fieldMapper.selectById(fieldId);
        if (field == null) {
            throw new BusinessException("字段不存在");
        }
        assureWriteAccess(field.getTableId(), operatorName);
    }
    /**
     * 创建数据集并自动提取字段
     *
     * @param request 创建请求
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(DatasetTableRequest request, String operatorName) {
        log.info("创建数据集: name={}, type={}, operator={}", request.getName(), request.getType(), operatorName);
        // 名称唯一性校验
        if (tableMapper.selectByName(request.getName()) != null) {
            throw new BusinessException("数据集名称已存在");
        }
        // SQL 类型：JSqlParser 校验仅允许 SELECT
        if ("sql".equals(request.getType()) && request.getInfo() != null) {
            try {
                JsonNode infoNode = objectMapper.readTree(request.getInfo());
                String sql = infoNode.has("sql") ? infoNode.get("sql").asText() : null;
                if (sql != null) {
                    // 含 ${param} 占位符时先替换为哑元 1 再做语法校验（JSqlParser 解析不了占位符原文）
                    // by [GLM] ZR
                    biSqlValidator.validate(stripSqlPlaceholders(sql));
                }
            } catch (BusinessException e) {
                throw e;
            } catch (Exception e) {
                // by [GLM] CHB SEC-025：对外固定文案，原始异常落日志
                log.warn("SQL 数据集配置解析失败", e);
                throw new BusinessException("SQL 配置解析失败，请检查 JSON 格式与 SQL 语法");
            }
        }
        DwDatasetTable table = new DwDatasetTable();
        table.setId(IdUtil.nextId());
        table.setName(request.getName());
        table.setGroupId(request.getGroupId());
        table.setDatasourceId(request.getDatasourceId());
        table.setType(request.getType());
        table.setInfo(request.getInfo());
        // 【等保2.0】记录创建者（网关注入的操作人），作为后续写操作所有权校验凭据
        table.setCreateBy(operatorName);
        tableMapper.insert(table);
        // 自动提取字段
        extractFields(table);
    }
    /**
     * 更新数据集配置
     *
     * @param id      数据集 ID
     * @param request 更新请求
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @org.springframework.cache.annotation.CacheEvict(value = "dw:fields", allEntries = true)
    public void update(Long id, DatasetTableRequest request, String operatorName) {
        log.info("更新数据集, id={}, operator={}", id, operatorName);
        assureWriteAccess(id, operatorName);
        DwDatasetTable table = tableMapper.selectById(id);
        if (table == null) {
            throw new BusinessException("数据集不存在");
        }
        // 名称唯一性（排除自身）
        DwDatasetTable existing = tableMapper.selectByName(request.getName());
        if (existing != null && !existing.getId().equals(id)) {
            throw new BusinessException("数据集名称已存在");
        }
        // SQL 类型：JSqlParser 校验仅允许 SELECT // by [GLM] CHB S1541 提取 validateSqlDatasetConfig
        validateSqlDatasetConfig(request);
        // by [GLM] ZR 编辑准入：已启用开放接口的数据集不允许新增/变更出依赖登录用户
        // 上下文的系统注入参数（开放接口免登录，运行期必然失败）；历史遗留坏参数不阻断改名等无关编辑
        DwPublishedApi published = publishedApiMapper.selectByDatasetId(id);
        if (published != null && published.getStatus() != null && published.getStatus() == 1) {
            publishedApiParamGuard.assertNoNewBlockedParams(table.getInfo(), request.getInfo(), id);
        }
        table.setName(request.getName());
        table.setGroupId(request.getGroupId());
        table.setDatasourceId(request.getDatasourceId());
        table.setType(request.getType());
        table.setInfo(request.getInfo());
        tableMapper.updateById(table);
        // 重新提取字段（SQL 变更或字段定义更新时自动刷新）
        extractFields(table);
    }
    /** S1541 拆分辅助：SQL 类型数据集 JSqlParser 校验（含占位符替换哑元）。 // by [GLM] CHB */
    private void validateSqlDatasetConfig(DatasetTableRequest request) {
        if (!"sql".equals(request.getType()) || request.getInfo() == null) {
            return;
        }
        try {
            JsonNode infoNode = objectMapper.readTree(request.getInfo());
            String sql = infoNode.has("sql") ? infoNode.get("sql").asText() : null;
            if (sql != null) {
                // 含 ${param} 占位符时先替换为哑元 1 再做语法校验（JSqlParser 解析不了占位符原文）
                // by [GLM] ZR
                biSqlValidator.validate(stripSqlPlaceholders(sql));
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            // by [GLM] CHB SEC-025：对外固定文案，原始异常落日志
            log.warn("SQL 数据集配置解析失败", e);
            throw new BusinessException("SQL 配置解析失败，请检查 JSON 格式与 SQL 语法");
        }
    }
    /**
     * 删除数据集及字段
     * 数据集引用关系：大屏（图表+过滤组件）与已发布开放接口两块 // by [GLM] ZR
     *（ // by [GLM] ZR 返回结构扩展：panels + publishedApis，同步过滤组件与发布接口引用）
     *
     * @param id 数据集 ID
     */
    @Override
    public Map<String, Object> getRefPanels(Long datasetId) {
        Map<String, Object> result = new HashMap<>();
        // 引用大屏清单由 data-bi 提供（图表/过滤组件/画布组件三条通道），本服务不跨库查询
        // by CHB
        // 展示路径对"未知(null)"降级为空清单（仅影响展示，不涉及删除安全） // by [GLM] CHB
        List<Map<String, Object>> refPanelsView = dataBiClient.listRefPanels(datasetId);
        result.put("panels", refPanelsView == null ? Collections.emptyList() : refPanelsView);
        // 监控侧引用由 monitor-service 提供（监控规则 + AI 报告任务）
        // by CHB
        List<Map<String, Object>> monRefsView = monitorRefClient.listDatasetRefs(datasetId);
        result.put("monitors", monRefsView == null ? Collections.emptyList() : monRefsView);
        DwPublishedApi api = publishedApiMapper.selectByDatasetId(datasetId);
        if (api != null) {
            Map<String, Object> pub = new HashMap<>();
            pub.put("apiCode", api.getApiCode());
            pub.put("name", api.getName());
            pub.put("status", api.getStatus());
            result.put("publishedApi", pub);
        } else {
            result.put("publishedApi", null);
        }
        return result;
    }
    /**
     * 收集引用资源名称用于删除拦截提示；label 非空时追加「（监控规则）」等来源后缀。
     */
    // by CHB
    private void appendRefName(List<String> names, Map<String, Object> item, String label) {
        if (item == null) {
            return;
        }
        Object name = item.get("name");
        if (name == null) {
            return;
        }
        String text = String.valueOf(name).trim();
        if (text.isEmpty()) {
            return;
        }
        if (label != null && !label.isBlank()) {
            text = text + "（" + label + "）";
        }
        if (!names.contains(text)) {
            names.add(text);
        }
    }
    @Override
    @Transactional(rollbackFor = Exception.class)
    @org.springframework.cache.annotation.CacheEvict(value = "dw:fields", allEntries = true)
    public void delete(Long id, String operatorName) {
        log.info("删除数据集, id={}, operator={}", id, operatorName);
        assureWriteAccess(id, operatorName);
        DwDatasetTable table = tableMapper.selectById(id);
        if (table == null) {
            throw new BusinessException("数据集不存在");
        }
        assertNotReferenced(id);
        cleanupPublishedApi(id);
        // 删除字段
        fieldMapper.deleteByTableId(id);
        // 软删除数据集
        tableMapper.deleteById(id);
    }
    /** 大屏/监控规则/AI 报告任务引用检查，命中或服务不可用（fail-closed）时拦截删除（ // by [GLM] CHB S3776 整块提取） */
    private void assertNotReferenced(Long id) {
        // 被数据大屏/监控规则/AI 报告任务引用时禁止删除并列出占用清单
        // by [GLM] ZR
        // by [GLM] ZR（口径合并过滤组件引用）
        // by CHB（改调 data-bi/monitor-service；服务不可用时降级不拦截，仅记 WARN）
        // by [GLM] CHB（P1修 fail-open：引用服务不可用≠无引用，默认 fail-closed 拦截删除，
        //  单模块调试环境可用 warehouse.ref-check.fail-open=true 临时放行，COD-GEN-02）
        List<Map<String, Object>> biRefs = dataBiClient.listRefPanels(id);
        List<Map<String, Object>> monitorRefs = monitorRefClient.listDatasetRefs(id);
        if (biRefs == null || monitorRefs == null) {
            assertRefServiceAvailable(id, biRefs == null, monitorRefs == null);
        }
        List<String> refPanels = new ArrayList<>();
        if (biRefs != null) {
            biRefs.forEach(item -> appendRefName(refPanels, item, null));
        }
        if (monitorRefs != null) {
            monitorRefs.forEach(item -> appendRefName(refPanels, item,
                "REPORT_TASK".equals(String.valueOf(item.get("type"))) ? "AI 报告任务" : "监控规则"));
        }
        if (!refPanels.isEmpty()) {
            String shown = String.join("、", refPanels.subList(0, Math.min(5, refPanels.size())));
            if (refPanels.size() > 5) {
                shown += " 等 " + refPanels.size() + " 个";
            }
            throw new BusinessException("该数据集被以下资源引用，无法删除：" + shown + "。请先处理依赖关系。");
        }
    }
    /** 引用检查服务不可用：fail-open 放行（仅记 WARN）或默认 fail-closed 拦截 */
    private void assertRefServiceAvailable(Long id, boolean biUnavailable, boolean monitorUnavailable) {
        String unavailable = (biUnavailable ? "[data-bi]" : "") + (monitorUnavailable ? "[monitor-service]" : "");
        if (refCheckFailOpen) {
            log.warn("[delete] 引用检查服务不可用{}，fail-open 放行删除: id={}", unavailable, id);
            return;
        }
        throw new BusinessException("引用检查服务暂不可用" + unavailable
                + "，无法确认数据集引用关系，为防止误删已拦截。如为单模块调试环境，"
                + "可配置 warehouse.ref-check.fail-open=true 后重试。");
    }
    /** 已发布开放接口（启用中）禁止删除；停用记录随数据集级联清理 // by [GLM] ZR */
    private void cleanupPublishedApi(Long id) {
        DwPublishedApi pub = publishedApiMapper.selectByDatasetId(id);
        if (pub == null) {
            return;
        }
        if (pub.getStatus() != null && pub.getStatus() == 1) {
            throw new BusinessException("该数据集已发布开放接口（编码 " + pub.getApiCode()
                    + "），请先停用或删除发布接口后再删除数据集。");
        }
        publishedApiMapper.deleteById(pub.getId());
    }
    /**
     * 数据预览（支持 db/sql/api/excel 类型）
     *
     * @param request 预览请求
     * @return 查询结果
     */
    @Override
    // by [GLM] ZR 预览支持计算字段显式列与表头回填
    public QueryResult preview(DatasetPreviewRequest request) {
        return preview(request, null);
    }
    /** 带用户上下文的预览（SQL 参数系统注入需要） // by [GLM] ZR */
    public QueryResult preview(DatasetPreviewRequest request, Long userId) {
        // by [GLM] CHB
        // 只传 tableId（数据集 ID）时，按数据集自身定义补齐 type/info/datasourceId/dorisTable。
        // 供监控规则等内部调用方使用，避免调用方自行拼装 info（历史上曾把数据集中文名当物理表名传入）
        if ((request.getType() == null || request.getType().isBlank()) && request.getTableId() != null) {
            resolveFromDataset(request.getTableId(), request);
        }
        log.info("数据预览, datasourceId={}, type={}, dorisTable={}, tableId={}",
                request.getDatasourceId(), request.getType(), request.getDorisTable(), request.getTableId());
        // Excel 类型：直接从 Doris 表查询，无需数据源
        if (TYPE_EXCEL.equals(request.getType())) {
            return previewExcel(request);
        }
        return previewViaProvider(request, userId); // by [GLM] CHB S3776 数据源校验与分支分发提取
    }
    /** 非 Excel 类型的预览分发：数据源校验 → db/sql/api 分支 // by [GLM] CHB S3776 提取 */
    private QueryResult previewViaProvider(DatasetPreviewRequest request, Long userId) {
        if (request.getDatasourceId() == null) {
            throw new BusinessException("数据源ID不能为空");
        }
        DwDatasource ds = datasourceMapper.selectById(request.getDatasourceId());
        if (ds == null) {
            throw new BusinessException("数据源不存在");
        }
        BiProvider provider = providerFactory.getProvider(ds.getType());
        String config = ds.getConfiguration();
        int limit = Math.min(request.getLimit() != null ? request.getLimit() : 100, MAX_PREVIEW_LIMIT); // by [GLM] ZR 等保加固
        String type = request.getType();
        String info = request.getInfo();
        int pageNum = safePageNum(request.getPageNum());
        int pageSize = safePageSize(request.getPageSize());
        SqlParamInjector.UserContext resolvedContext = resolvePreviewUserContext(request, userId);
        if ("db".equals(type)) {
            return previewDbType(new DbPreviewBranch(request, ds, provider, config, info, resolvedContext,
                    pageNum, pageSize, limit));
        }
        if ("sql".equals(type)) {
            return previewSql(previewSqlBranch(
                    new SqlPreviewBranch(request, ds, provider, config, info, pageNum, pageSize, resolvedContext)));
        }
        if ("api".equals(type)) {
            return previewApiType(request, provider, config, info, limit, pageNum, pageSize);
        }
        throw new BusinessException("不支持的数据集类型: " + type);
    }
    /** S1541 拆分辅助：预览用户上下文解析（显式携带优先，回退按 userId）。 // by [GLM] CHB */
    private SqlParamInjector.UserContext resolvePreviewUserContext(DatasetPreviewRequest request, Long userId) {
        // 用户上下文：调用方显式携带的优先（定时任务/服务调用无登录会话），否则回退按 X-User-Id 解析
        SqlParamInjector.UserContext userContext = toUserContext(request);
        if (userContext == null) {
            userContext = sqlParamInjector.loadUser(userId);
        }
        return userContext;
    }
    /** sql 类型预览分支入参（S107 参数打包） */
    private record SqlPreviewBranch(DatasetPreviewRequest request, DwDatasource datasource, BiProvider provider,
                                    String config, String info, int pageNum, int pageSize,
                                    SqlParamInjector.UserContext userContext) {}
    /** S1541 拆分辅助：sql 类型预览分支上下文（字段清单 + 方言引号）。 // by [GLM] CHB */
    private SqlPreviewContext previewSqlBranch(SqlPreviewBranch branch) {
        DatasetPreviewRequest request = branch.request();
        DwDatasource ds = branch.datasource();
        BiProvider provider = branch.provider();
        String config = branch.config();
        String info = branch.info();
        int pageNum = branch.pageNum();
        int pageSize = branch.pageSize();
        SqlParamInjector.UserContext userContext = branch.userContext();
        List<DwDatasetField> dsFields = request.getTableId() != null
                ? fieldMapper.selectByTableId(request.getTableId()) : List.of();
        // MySQL/Doris 用反引号，PostgreSQL/openGauss 用双引号，否则列名引用会直接语法报错
        String sqlQuote = ("mysql".equals(ds.getType()) || TYPE_DORIS.equals(ds.getType())) ? "`" : "\"";
        return new SqlPreviewContext(provider, config, info, pageNum, pageSize,
                dsFields, userContext, request.getParams(), sqlQuote);
    }
    /** db 类型预览分支上下文（S107 参数打包） */
    private record DbPreviewBranch(DatasetPreviewRequest request, DwDatasource datasource, BiProvider provider,
                                   String config, String info, SqlParamInjector.UserContext userContext,
                                   int pageNum, int pageSize, int limit) {}
    /** db 类型预览分支：行级参数注入 → PG 系直查或统一 previewDb（ // by [GLM] CHB S3776 整块提取/S107 参数打包） */
    private QueryResult previewDbType(DbPreviewBranch branch) {
        DatasetPreviewRequest request = branch.request();
        DwDatasource ds = branch.datasource();
        BiProvider provider = branch.provider();
        String config = branch.config();
        String info = branch.info();
        SqlParamInjector.UserContext userContext = branch.userContext();
        int pageNum = branch.pageNum();
        int pageSize = branch.pageSize();
        int limit = branch.limit();
        List<DwDatasetField> dsFields = request.getTableId() != null
                ? fieldMapper.selectByTableId(request.getTableId()) : List.of();
        // 表数据集参数条件（飞书 5.3 延伸）：行级过滤 // by [GLM] ZR
        java.util.Set<String> allowedCols = new java.util.HashSet<>();
        for (DwDatasetField f : dsFields) {
            if (f.getOriginName() != null && !f.getOriginName().isBlank()) {
                allowedCols.add(f.getOriginName());
            }
        }
        String paramWhere = sqlParamInjector.buildDbConditions(
                extractParamsDef(info), request.getParams(), userContext,
                allowedCols, "mysql".equals(ds.getType()) || TYPE_DORIS.equals(ds.getType()) ? "`" : "\"",
                ds.getType());
        if ("postgresql".equals(ds.getType()) || "opengauss".equals(ds.getType())) {
            return previewDbPgProvider(provider, config, info, dsFields, paramWhere, limit);
        }
        DbPreviewContext ctx = new DbPreviewContext(provider, ds.getType(), config, info,
                request.getDorisTable(), dsFields, paramWhere, pageNum, pageSize);
        return previewDb(ctx);
    }
    /** PG/openGauss 源表直查：双引号标识符 + 行数落日志排障 */
    private QueryResult previewDbPgProvider(BiProvider provider, String config, String info,
                                            List<DwDatasetField> dsFields, String paramWhere, int limit) {
        log.info("PostgreSQL preview, tableName={}", extractTableName(info));
        String tableName = extractTableName(info);
        if (tableName == null || tableName.isBlank()) {
            throw new BusinessException("未指定表名");
        }
        // // by [GLM] ZR PG/OpenGauss 标识符用双引号（原直用 MySQL 反引号风格，大小写列名报 column does not exist）
        String selectList = toPgIdentifiers(buildExplicitSelectList(dsFields));
        // 【等保/正确性】PostgreSQL/openGauss 会把未加引号的标识符折叠为小写，
        // 表名若为大小写混合（如 HcMeetingRoomTerminal）会报 relation does not exist。
        // 统一按段加双引号，保留用户配置的原始大小写；支持 schema.table 两段式。
        String sql = SQL_SELECT_PREFIX + selectList + " FROM " + quotePg(tableName)
                + (paramWhere != null ? SQL_WHERE_PREFIX + paramWhere : "") + SQL_LIMIT_PREFIX + limit;
        // 【排障】把实际语句与结果行数落日志，避免"查到 0 行"时无从判断是条件过滤还是表为空
        log.info("[PG预览] 字段数={}, 语句={}", dsFields.size(), sql);
        QueryResult result = provider.executeQuery(config, sql, limit);
        log.info("[PG预览] 返回行数={}", result.getRows() == null ? 0 : result.getRows().size());
        applyCalcFieldMeta(result, dsFields);
        return result;
    }
    /** api 类型预览分支：物化表优先，未物化回退实时拉取（ // by [GLM] CHB S3776 整块提取） */
    private QueryResult previewApiType(DatasetPreviewRequest request, BiProvider provider, String config,
                                       String info, int limit, int pageNum, int pageSize) {
        // 物化优先：调度刷新后数据落 Doris，预览走物化表分页 // by [GLM] ZR
        String dorisTable = request.getDorisTable();
        // 前端未显式传 dorisTable 时按数据集自身的 doris_sync 路由 // by [GLM] ZR
        if (dorisTable == null || dorisTable.isBlank()) {
            dorisTable = resolveApiDorisTable(request);
        }
        if (dorisTable != null && !dorisTable.isBlank()) {
            QueryResult materialized = previewApiMaterialized(dorisTable, request.getTableId(), pageNum, pageSize);
            if (materialized != null) {
                return materialized;
            }
        }
        return previewApi(provider, config, info, limit);
    }
    /** S1541 拆分辅助：api 类型按数据集 doris_sync 路由物化表名。 // by [GLM] CHB */
    private String resolveApiDorisTable(DatasetPreviewRequest request) {
        if (request.getTableId() == null) {
            return null;
        }
        DwDatasetTable self = tableMapper.selectById(request.getTableId());
        if (isDorisSyncEnabled(self) && self.getDorisTable() != null && !self.getDorisTable().isBlank()) {
            return self.getDorisTable();
        }
        return null;
    }
    /** S1067 拆分辅助：单表自身是否启用 Doris 同步。 // by [GLM] CHB */
    private boolean isDorisSyncEnabled(DwDatasetTable self) {
        return self != null && self.getDorisSync() != null && self.getDorisSync() == 1;
    }
    /**
     * 将调用方携带的用户上下文转换为参数注入上下文
     *
     * @return 未携带时返回 null，由调用方回退到 X-User-Id 解析
     */
    // by [GLM] CHB
    private SqlParamInjector.UserContext toUserContext(DatasetPreviewRequest request) {
        DatasetUserContext uc = request.getUserContext();
        if (uc == null) {
            return null;
        }
        boolean empty = uc.getUserId() == null && (uc.getUsername() == null || uc.getUsername().isBlank())
                && uc.getDeptId() == null;
        if (empty) {
            return null;
        }
        return new SqlParamInjector.UserContext(uc.getUserId(), uc.getUsername(), uc.getRealName(),
                uc.getDeptId(), uc.getDeptIds());
    }
    /**
     * 按数据集 ID 补齐预览请求参数（type/info/datasourceId/dorisTable）
     * <p>内部调用方只需传 tableId，数据集定义（SQL、参数、物化表）由服务端统一解析</p>
     */
    // by [GLM] CHB
    private void resolveFromDataset(Long tableId, DatasetPreviewRequest request) {
        DwDatasetTable self = tableMapper.selectById(tableId);
        if (self == null || (self.getDeleted() != null && self.getDeleted() == 1)) {
            throw new BusinessException("数据集不存在或已删除，tableId=" + tableId);
        }
        if (self.getType() == null || self.getType().isBlank()) {
            throw new BusinessException("数据集未配置类型，tableId=" + tableId);
        }
        request.setType(self.getType());
        request.setInfo(self.getInfo());
        if (request.getDatasourceId() == null) {
            request.setDatasourceId(self.getDatasourceId());
        }
        if (request.getDorisTable() == null || request.getDorisTable().isBlank()) {
            request.setDorisTable(self.getDorisTable());
        }
    }
    /**
     * Excel 导入数据集预览：直接从 Doris 表查询数据，支持分页
     */
    private QueryResult previewExcel(DatasetPreviewRequest request) {
        String dorisTable = request.getDorisTable();
        if (dorisTable == null || dorisTable.isBlank()) {
            throw new BusinessException("Excel 数据集未关联 Doris 表，无法预览");
        }
        // 安全校验：表名只允许字母、数字、下划线
        if (!dorisTable.matches(SIMPLE_IDENTIFIER_REGEX)) {
            throw new BusinessException("Doris 表名格式非法");
        }
        JdbcTemplate jdbc = getDorisJdbcTemplate();
        int pageNum = safePageNum(request.getPageNum());
        int pageSize = safePageSize(request.getPageSize());
        int offset = safeOffset(pageNum, pageSize);
        // ADV-152 评审 #4：明细分页 SELECT 与 COUNT 一致走公共白名单校验，
        // 消除同方法 COUNT 已 sanitize 而 SELECT 裸拼接的动态 SQL 拼接面（Sonar S2077）。
        long total = jdbc.queryForObject(DORIS_COUNT_SQL.formatted(sanitizeIdentifier(dorisTable)), Long.class); // NOSONAR: 标识符已过白名单校验
        String sql = SQL_SELECT_PREFIX + "* FROM `" + sanitizeIdentifier(dorisTable) + "`" + SQL_LIMIT_PREFIX + pageSize + SQL_OFFSET_PREFIX + offset;
        List<java.util.Map<String, Object>> rows = jdbc.queryForList(sql); // NOSONAR: 标识符已过白名单校验
        // 查找数据集表元数据，获取原始表头（origin_name）
        DwDatasetTable datasetTable = tableMapper.selectByDorisTable(dorisTable);
        Map<String, String> colToOriginName = new HashMap<>();
        Map<String, String> colToSqlType = new HashMap<>();
        if (datasetTable != null) {
            List<DwDatasetField> fields = fieldMapper.selectByTableId(datasetTable.getId());
            for (DwDatasetField f : fields) {
                colToOriginName.put(f.getName(), f.getOriginName());
                colToSqlType.put(f.getName(), f.getType());
            }
        }
        // 从查询结果构建 FieldInfo 列表
        List<FieldInfo> fieldInfos = new ArrayList<>();
        if (!rows.isEmpty()) {
            for (String col : rows.get(0).keySet()) {
                FieldInfo fi = new FieldInfo();
                fi.setName(col);
                fi.setType(colToSqlType.getOrDefault(col, DEFAULT_FIELD_TYPE));
                fi.setComment(colToOriginName.getOrDefault(col, col));
                fieldInfos.add(fi);
            }
        }
        QueryResult result = new QueryResult();
        result.setFields(fieldInfos);
        result.setRows(rows);
        result.setTotal(total);
        return result;
    }
    /**
     * 获取数据集字段列表
     *
     * @param tableId 数据集表 ID
     * @return 字段列表
     */
    @Override
    @org.springframework.cache.annotation.Cacheable(value = "dw:fields", key = "#tableId")
    public List<DatasetFieldVO> getFields(Long tableId) {
        log.info("[getFields] 查询数据集字段, tableId={}", tableId);
        List<DatasetFieldVO> fields = fieldMapper.selectByTableId(tableId).stream()
                .map(DatasetFieldVO::fromEntity)
                .collect(Collectors.toList());
        applySemanticRoles(tableId, fields);
        return fields;
    }

    /**
     * 为字段补齐语义角色与来源：声明优先、推断兜底。
     *
     * <p>管理页与 Agent 读同一份结果，避免「页面看到的值」与「下游用的值」不一致。
     */
    private void applySemanticRoles(Long datasetId, List<DatasetFieldVO> fields) {
        if (fields == null || fields.isEmpty()) {
            return;
        }
        Map<String, DwDatasetFieldMeta> metaByColumn = new LinkedHashMap<>();
        List<DwDatasetFieldMeta> metas = fieldMetaMapper.selectByDatasetId(datasetId);
        if (metas != null) {
            for (DwDatasetFieldMeta meta : metas) {
                if (meta.getFieldName() != null) {
                    metaByColumn.put(meta.getFieldName().trim().toLowerCase(Locale.ROOT), meta);
                }
            }
        }
        for (DatasetFieldVO field : fields) {
            String colName = field.getOriginName() != null && !field.getOriginName().isBlank()
                    ? field.getOriginName() : field.getName();
            DwDatasetFieldMeta meta = colName == null
                    ? null : metaByColumn.get(colName.trim().toLowerCase(Locale.ROOT));
            field.setSemanticRole(SemanticRoleResolver.resolveRole(colName, field, meta));
            field.setRoleSource(SemanticRoleResolver.resolveRoleSource(meta));
        }
    }
    /**
     * 批量编辑字段属性（维度/度量/启用）
     *
     * @param request 批量编辑请求
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @org.springframework.cache.annotation.CacheEvict(value = "dw:fields", allEntries = true)
    public void batchEditFields(DatasetFieldBatchEditRequest request) {
        log.info("批量编辑字段, count={}", request.getFields().size());
        for (DatasetFieldBatchEditRequest.FieldEditItem item : request.getFields()) {
            DwDatasetField field = new DwDatasetField();
            field.setId(item.getId());
            field.setName(item.getName());
            field.setGroupType(item.getGroupType());
            field.setDeType(item.getDeType());
            field.setChecked(item.getChecked());
            // 字段长度/主键标记（字段抽屉维护） // by [GLM] ZR
            field.setFieldLength(item.getFieldLength());
            field.setIsPrimary(item.getIsPrimary());
            fieldMapper.updateById(field);
        }
    }
    /**
     * 删除字段
     *
     * @param id 字段 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @org.springframework.cache.annotation.CacheEvict(value = "dw:fields", allEntries = true)
    public void deleteField(Long id) {
        log.info("[deleteField] 删除字段, id={}", id);
        // 引用防护：被复制字段（extField=2 引用 [id]）引用的源字段不可删除 // by [GLM] ZR
        List<DwDatasetField> siblings = fieldMapper.selectByTableId(
                java.util.Optional.ofNullable(fieldMapper.selectById(id)).map(DwDatasetField::getTableId).orElse(0L));
        for (DwDatasetField sib : siblings) {
            if (sib.getExtField() != null && sib.getExtField() == 2
                    && sib.getOriginName() != null && sib.getOriginName().equals("[" + id + "]")) {
                throw new BusinessException("该字段被引用字段「" + sib.getName() + "」引用，无法删除");
            }
        }
        fieldMapper.deleteById(id);
        log.info("[deleteField] 字段删除完成, id={}", id);
    }
    // ── 内部方法 ──────────────────────────────────────────────
    /** 把 MySQL 反引号标识符风格（`col`、表达式内引用与 AS 别名）转换为 PG 双引号风格 // by [GLM] ZR */
    private String toPgIdentifiers(String mysqlStyle) {
        if (mysqlStyle == null || !mysqlStyle.contains("`")) {
            return mysqlStyle;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("`([^`]+)`").matcher(mysqlStyle);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String ident = m.group(1);
            if (ident.contains("`")) { // 嵌套异常保底
                m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement('"' + ident.replace("'", "''") + '"'));
            } else {
                m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement('"' + ident + '"'));
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }
    /**
     * PostgreSQL/openGauss 标识符引用：按 "." 分段加双引号，保留原始大小写。
     * 未加引号时 PG 会折叠为小写，导致大小写混合的表名报 relation does not exist。
     */
    private String quotePg(String identifier) {
        String[] parts = identifier.trim().split("\\.");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i].trim();
            if (part.startsWith("\"") && part.endsWith("\"")) {
                sb.append(part);
            } else {
                sb.append('"').append(part.replace("\"", "\"\"")).append('"');
            }
            if (i < parts.length - 1) {
                sb.append('.');
            }
        }
        return sb.toString();
    }
    /** 从 info JSON 中提取表名（ // by [GLM] CHB S8491 悬空 Javadoc 归位） */
    private String extractTableName(String info) {
        if (info == null || info.isBlank()) {
            return null;
        }
        try {
            JsonNode infoNode = objectMapper.readTree(info);
            return infoNode.has(FIELD_TABLE) ? infoNode.get(FIELD_TABLE).asText() : null;
        } catch (Exception e) {
            log.warn("解析 table name from info failed: {}", info, e);
            return null;
        }
    }
    /**
     * 从数据源自动提取字段元数据
     */
    private void extractFields(DwDatasetTable table) {
        try {
            DwDatasource ds = datasourceMapper.selectById(table.getDatasourceId());
            if (ds == null) {
                log.warn("数据源不存在, datasourceId={}", table.getDatasourceId());
                return;
            }
            List<FieldInfo> fieldInfos = extractFieldsByType(table, ds);
            if (fieldInfos == null) {
                return;
            }
            if (fieldInfos.isEmpty()) {
                log.warn("未提取到字段, tableId={}", table.getId());
                return;
            }
            rebuildPhysicalFields(table, fieldInfos);
        } catch (Exception e) {
            log.error("提取字段失败, tableId={}", table.getId(), e);
            // 不阻断创建流程，字段可以后续手动添加
        }
    }
    /** 按数据集类型提取字段元数据；未知类型返回 null（ // by [GLM] CHB S3776 整块提取） */
    private List<FieldInfo> extractFieldsByType(DwDatasetTable table, DwDatasource ds) throws Exception {
        BiProvider provider = providerFactory.getProvider(ds.getType());
        String config = ds.getConfiguration();
        switch (table.getType()) {
            case "db" -> {
                JsonNode infoNode = objectMapper.readTree(table.getInfo());
                String tableName = infoNode.get(FIELD_TABLE).asText();
                return provider.getTableFields(config, tableName);
            }
            case "sql" -> {
                JsonNode infoNode = objectMapper.readTree(table.getInfo());
                return extractSqlFields(infoNode, provider, config);
            }
            case "api" -> {
                JsonNode infoNode = objectMapper.readTree(table.getInfo());
                int apiIndex = infoNode.has(FIELD_API_DEFINITION_INDEX) ? infoNode.get(FIELD_API_DEFINITION_INDEX).asInt() : 0;
                // 通过 getTableFields 获取 API 定义推断的字段
                return provider.getTableFields(config, String.valueOf(apiIndex));
            }
            default -> {
                log.warn("未知数据集类型: {}", table.getType());
                return null;
            }
        }
    }
    /** 重建物理字段行：计算字段保留，匹配到的物理字段沿用原 ID 和用户配置（ // by [GLM] CHB S3776 整块提取） */
    private void rebuildPhysicalFields(DwDatasetTable table, List<FieldInfo> fieldInfos) {
        Map<String, DwDatasetField> existingPhysicalFields = loadExistingPhysicalFields(table.getId());
        List<DwDatasetField> fields = new ArrayList<>();
        for (int i = 0; i < fieldInfos.size(); i++) {
            fields.add(buildPhysicalFieldRow(table, fieldInfos.get(i),
                    existingPhysicalFields.get(fieldInfos.get(i).getName() == null ? ""
                            : fieldInfos.get(i).getName().toLowerCase(Locale.ROOT))));
        }
        // 仅重建物理字段行，计算字段继续保留；匹配到的物理字段沿用原 ID 和用户配置。
        fieldMapper.deletePhysicalByTableId(table.getId());
        fieldMapper.batchInsert(fields);
        syncColumnSecurityMetaFromTask(table, fields);
        log.info("提取字段完成, tableId={}, count={}", table.getId(), fields.size());
    }

    /**
     * 将关联 CDC/同步任务的字段敏感分级与脱敏标记透传至 dw_dataset_field_meta（供 BI / Ontology 按权限展示）。
     */
    private void syncColumnSecurityMetaFromTask(DwDatasetTable table, List<DwDatasetField> fields) {
        if (syncTaskMapper == null || fieldMetaMapper == null || fields == null || fields.isEmpty()) {
            return;
        }
        try {
            String dorisTable = resolveDatasetPhysicalTable(table);
            if (dorisTable == null || dorisTable.isBlank()) {
                return;
            }
            String normalizedTarget = dorisTable.replace(dorisConfig.getDatabase() + ".", "").toLowerCase(Locale.ROOT);
            List<com.aidemo.api.warehouse.entity.DwSyncTask> tasks = syncTaskMapper.selectList(null, 0, 200);
            com.aidemo.api.warehouse.entity.DwSyncTask matched = null;
            for (var t : tasks) {
                if (t.getTargetTable() == null || t.getColumnPolicies() == null || t.getColumnPolicies().isBlank()) {
                    continue;
                }
                String base = t.getTargetTable().replace(dorisConfig.getDatabase() + ".", "").toLowerCase(Locale.ROOT);
                String cdcPhysical = "cdc".equalsIgnoreCase(t.getSyncMode()) ? base + "_cdc_data" : base;
                if (normalizedTarget.equals(base) || normalizedTarget.equals(cdcPhysical)) {
                    matched = t;
                    break;
                }
            }
            if (matched == null) {
                return;
            }
            List<com.aidemo.api.warehouse.vo.ColumnPolicyDTO> policies = objectMapper.readValue(
                    matched.getColumnPolicies(),
                    new com.fasterxml.jackson.core.type.TypeReference<List<com.aidemo.api.warehouse.vo.ColumnPolicyDTO>>() {});
            Map<String, com.aidemo.api.warehouse.vo.ColumnPolicyDTO> policyMap = new HashMap<>();
            for (var p : policies) {
                if (p != null && p.getColumnName() != null) {
                    policyMap.put(p.getColumnName().toLowerCase(Locale.ROOT), p);
                }
            }
            Map<String, DwDatasetFieldMeta> existingMetaMap = new HashMap<>();
            List<DwDatasetFieldMeta> existingMetas = fieldMetaMapper.selectByDatasetId(table.getId());
            if (existingMetas != null) {
                for (var m : existingMetas) {
                    if (m.getFieldName() != null) {
                        existingMetaMap.put(m.getFieldName().toLowerCase(Locale.ROOT), m);
                    }
                }
            }
            List<DwDatasetFieldMeta> toUpsert = new ArrayList<>();
            for (DwDatasetField f : fields) {
                String col = f.getOriginName();
                if (col == null) {
                    continue;
                }
                var p = policyMap.get(col.toLowerCase(Locale.ROOT));
                if (p == null) {
                    continue;
                }
                boolean masked = "MASK".equalsIgnoreCase(p.getAction());
                String level = p.getSensitiveLevel();
                boolean sensitive = "PII".equalsIgnoreCase(level) || "CREDENTIAL".equalsIgnoreCase(level);
                if (!sensitive && !masked) {
                    continue;
                }
                DwDatasetFieldMeta old = existingMetaMap.get(col.toLowerCase(Locale.ROOT));
                DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
                meta.setId(old != null ? old.getId() : IdUtil.nextId());
                meta.setDatasetId(table.getId());
                meta.setFieldName(col);
                meta.setDisplayName(old != null ? old.getDisplayName() : f.getName());
                meta.setAlias(old != null ? old.getAlias() : null);
                meta.setEnumValues(old != null ? old.getEnumValues() : null);
                meta.setIsSensitive(sensitive ? 1 : (old != null && old.getIsSensitive() != null ? old.getIsSensitive() : 0));
                meta.setSensitiveLevel(level);
                meta.setIsMasked(masked ? 1 : 0);
                meta.setMaskRule(masked ? p.getMaskRule() : null);
                meta.setIsIndexed(old != null ? old.getIsIndexed() : 0);
                meta.setDescription(old != null ? old.getDescription() : null);
                meta.setSemanticRole(old != null ? old.getSemanticRole() : null);
                toUpsert.add(meta);
            }
            if (!toUpsert.isEmpty()) {
                fieldMetaMapper.batchInsert(toUpsert);
            }
        } catch (Exception e) {
            log.debug("同步 CDC 字段敏感/脱敏元数据到数据集失败（忽略）: tableId={}, err={}", table.getId(), e.getMessage());
        }
    }

    private String resolveDatasetPhysicalTable(DwDatasetTable table) {
        if (table.getDorisTable() != null && !table.getDorisTable().isBlank()) {
            return table.getDorisTable();
        }
        if ("db".equalsIgnoreCase(table.getType()) && table.getInfo() != null) {
            try {
                JsonNode node = objectMapper.readTree(table.getInfo());
                if (node.hasNonNull(FIELD_TABLE)) {
                    return node.get(FIELD_TABLE).asText();
                }
            } catch (Exception ignored) {
                // ignore
            }
        }
        return null;
    }
    /** 已有物理字段按 origin_name 小写索引（extField 为 null 或 0 视为物理字段） */
    private Map<String, DwDatasetField> loadExistingPhysicalFields(Long tableId) {
        // 按原始字段名合并刷新结果：已有物理字段的用户配置（显示名、维度/度量、数据类型设置、启用状态及 ID）必须保留。
        Map<String, DwDatasetField> existingByName = new HashMap<>();
        for (DwDatasetField existing : fieldMapper.selectByTableId(tableId)) {
            if (existing.getExtField() == null || existing.getExtField() == 0) {
                String key = existing.getOriginName();
                if (key != null && !key.isBlank()) {
                    existingByName.put(key.toLowerCase(Locale.ROOT), existing);
                }
            }
        }
        return existingByName;
    }
    /** 单个物理字段行构建：旧字段沿用用户设置，新字段按类型推断默认值 */
    private DwDatasetField buildPhysicalFieldRow(DwDatasetTable table, FieldInfo fi, DwDatasetField existing) {
        DwDatasetField f = new DwDatasetField();
        f.setTableId(table.getId());
        f.setOriginName(fi.getName());
        f.setType(fi.getType());
        f.setComment(fi.getComment());
        applyExistingSettings(f, existing, fi);
        // 新字段按类型推断默认维度/度量；旧字段保留用户设置。
        f.setGroupType(resolveGroupType(existing == null ? null : existing.getGroupType(),
                f.getDeType() == null ? 0 : f.getDeType()));
        f.setExtField(0);
        // 字段长度/主键标记（API 字段映射产物，db/sql 类型为 null） // by [GLM] ZR
        f.setFieldLength(fi.getLength());
        f.setIsPrimary(Boolean.TRUE.equals(fi.getPrimaryKey()) ? 1 : 0);
        // API 字段映射的重命名：comment 承载显示名 // by [GLM] ZR（S1541/S1067 拆分辅助）
        maybeApplyApiFieldRename(f, table, fi);
        return f;
    }
    /** S1541 拆分辅助：旧物理字段沿用用户设置（ID、显示名、类型设置、启用态），新字段按类型推断。 // by [GLM] CHB */
    private void applyExistingSettings(DwDatasetField f, DwDatasetField existing, FieldInfo fi) {
        f.setId(existing != null ? existing.getId() : IdUtil.nextId());
        f.setName(existing != null && existing.getName() != null
                ? existing.getName() : fi.getName());
        f.setDeType(existing != null && existing.getDeType() != null
                ? existing.getDeType() : mapDeType(fi.getType()));
        f.setChecked(existing != null && existing.getChecked() != null
                ? existing.getChecked() : 1);
    }
    /** S1541/S1067 拆分辅助：API 字段 comment 非空且与列名不同时作为显示名重命名。 // by [GLM] CHB */
    private void maybeApplyApiFieldRename(DwDatasetField f, DwDatasetTable table, FieldInfo fi) {
        if ("api".equalsIgnoreCase(table.getType()) && isApiRenameEligible(fi)) {
            f.setName(fi.getComment());
        }
    }
    /** S1067 拆分辅助：comment 可作为 API 显示名的谓词。 // by [GLM] CHB */
    private boolean isApiRenameEligible(FieldInfo fi) {
        return fi.getComment() != null && !fi.getComment().isBlank()
                && !fi.getComment().equals(fi.getName());
    }
    /**
     * 提取 SQL 类型数据集的字段定义。
     * <p>优先执行 {@code SQL LIMIT 0} 读取真实结果集元数据，这样 LEFT JOIN 关联表的
     * 字段也能被完整提取；仅当执行失败（如数据源不可用）时，才回退使用前端传入的
     * {@code info.fields}。历史实现以前端字段优先，导致关联表字段大量缺失。</p>
     *
     * @param infoNode 数据集 info JSON
     * @param provider 对应数据源类型的 BI 提供者
     * @param config   数据源连接配置（JSON 字符串）
     * @return 字段列表（可能为空，调用方已做空判断）
     */
    private List<FieldInfo> extractSqlFields(JsonNode infoNode, BiProvider provider, String config) {
        String sql = infoNode.hasNonNull("sql") ? infoNode.get("sql").asText() : null;
        if (sql != null && !sql.isBlank()) {
            try {
                List<FieldInfo> byMeta = provider.executeQuery(config, sql + " LIMIT 0", 0).getFields();
                if (byMeta != null && !byMeta.isEmpty()) {
                    log.info("SQL 类型通过结果集元数据解析到 {} 个字段（含关联表）", byMeta.size());
                    return byMeta;
                }
                log.warn("SQL 结果集元数据为空，回退使用 info.fields");
            } catch (Exception e) {
                log.warn("SQL 执行取列失败，回退使用 info.fields: {}", e.getMessage());
            }
        }
        JsonNode fieldsNode = infoNode.get("fields");
        if (fieldsNode != null && fieldsNode.isArray() && !fieldsNode.isEmpty()) {
            List<FieldInfo> fallback = new ArrayList<>();
            for (JsonNode fn : fieldsNode) {
                FieldInfo fi = new FieldInfo();
                fi.setName(readText(fn, "displayName", readText(fn, "code", readText(fn, "column", ""))));
                fi.setType(readText(fn, "dataType", DEFAULT_FIELD_TYPE));
                fallback.add(fi);
            }
            log.info("SQL 类型从 info.fields 解析到 {} 个字段（回退）", fallback.size());
            return fallback;
        }
        return List.of();
    }
    /**
     * 安全读取 JSON 节点的文本值
     */
    private String readText(JsonNode node, String field, String defaultValue) {
        return node.hasNonNull(field) ? node.get(field).asText() : defaultValue;
    }
    /** 维度/度量归组：用户已设置值优先，否则数值型（deType 2/3）归 q、其余归 d（ // by [GLM] CHB S3358 提取嵌套三元） */
    private static String resolveGroupType(String userSetting, int deType) {
        if (userSetting != null) {
            return userSetting;
        }
        return (deType >= 2 && deType <= 3) ? "q" : "d";
    }
    /** 计算字段保存前置校验：类型支持 + 名称非空 + 表达式过 AST 白名单，返回清洗后名称（ // by [GLM] CHB S3776 整块提取） */
    private String assertCalcFieldUsable(DwDatasetTable table, DatasetCalcFieldRequest request) {
        if ("api".equalsIgnoreCase(table.getType())) {
            throw new BusinessException("API 类型数据集不支持计算字段");
        }
        String name = request.getName() == null ? "" : request.getName().trim();
        if (name.isEmpty()) {
            throw new BusinessException("字段名称不能为空");
        }
        validateCalcExpression(request.getExpression());
        return name;
    }
    /** 计算字段名与既有字段（除自身）查重 */
    private void assertCalcFieldNameUnique(DatasetCalcFieldRequest request, List<DwDatasetField> all, String name) {
        boolean nameDup = all.stream().anyMatch(f -> name.equals(f.getName())
                && (request.getId() == null || !request.getId().equals(f.getId())));
        if (nameDup) {
            throw new BusinessException("字段名称已存在: " + name);
        }
    }
    /** 定位编辑目标或新建行（列序取全表最大 +1，类型标记 calc） */
    private DwDatasetField resolveCalcTargetField(DatasetCalcFieldRequest request, List<DwDatasetField> all) {
        if (request.getId() != null) {
            DwDatasetField existing = fieldMapper.selectById(request.getId());
            if (existing == null || existing.getExtField() == null || existing.getExtField() != 1) {
                throw new BusinessException("计算字段不存在");
            }
            return existing;
        }
        DwDatasetField f = new DwDatasetField();
        f.setId(IdUtil.nextId());
        f.setTableId(request.getTableId());
        int maxIdx = all.stream().mapToInt(fi -> fi.getColumnIndex() == null ? 0 : fi.getColumnIndex()).max().orElse(-1);
        f.setColumnIndex(maxIdx + 1);
        f.setType("calc");
        f.setExtField(1);
        return f;
    }
    /** 试算目标表表达式（tableExpr）与是否走 Doris（useDoris） */
    private record CalcTrialTable(String tableExpr, boolean useDoris) {}
    /** 按数据集类型解析试算目标：db/excel 优先 Doris 物化表，sql 包裹为派生表（ // by [GLM] CHB S3776 整块提取） */
    private CalcTrialTable resolveCalcTrialTable(DwDatasetTable table) {
        return switch (table.getType() == null ? "" : table.getType()) {
            case "db" -> resolveCalcTrialTableForDb(table);
            case "sql" -> resolveCalcTrialTableForSql(table);
            case TYPE_EXCEL -> resolveCalcTrialTableForExcel(table);
            default -> throw new BusinessException("该数据集类型不支持计算字段");
        };
    }
    /** db 类型：优先 Doris 物化表，否则回退 info.table（白名单校验） */
    private CalcTrialTable resolveCalcTrialTableForDb(DwDatasetTable table) {
        if (table.getDorisTable() != null && !table.getDorisTable().isBlank()) {
            return new CalcTrialTable("`" + requireDorisTableName(table.getDorisTable()) + "`", true);
        }
        String t = null;
        try {
            JsonNode infoNode = objectMapper.readTree(table.getInfo());
            t = infoNode.has(FIELD_TABLE) ? infoNode.get(FIELD_TABLE).asText() : null;
        } catch (Exception ignored) {
            // info 非 JSON 或读取失败时按"未配置表名"处理，由下方统一校验拦截（ // by [GLM] CHB S108）
        }
        if (t == null || t.isBlank()) {
            throw new BusinessException("未指定表名");
        }
        if (!t.matches(SIMPLE_IDENTIFIER_REGEX)) {
            throw new BusinessException("表名格式非法");
        }
        return new CalcTrialTable("`" + t + "`", false);
    }
    /** sql 类型：原 SQL 先过校验器再包裹为派生表（SEC-010，杜绝片段破坏外层语句结构） */
    private CalcTrialTable resolveCalcTrialTableForSql(DwDatasetTable table) {
        String sql = null;
        try {
            JsonNode infoNode = objectMapper.readTree(table.getInfo());
            sql = infoNode.has("sql") ? infoNode.get("sql").asText() : null;
        } catch (Exception ignored) {
            // info 非 JSON 或读取失败时按"缺少 SQL 定义"处理，由下方统一校验拦截（ // by [GLM] CHB S108）
        }
        if (sql == null || sql.isBlank()) {
            throw new BusinessException("SQL 数据集缺少 SQL 定义");
        }
        // SEC-010：原 SQL 先过现有校验器（仅允许单条 SELECT、无危险语法/系统库），
        // 再包裹为派生表，杜绝原 SQL 片段破坏外层语句结构
        biSqlValidator.validate(stripSqlPlaceholders(sql));
        return new CalcTrialTable("(" + sql + ") t", false);
    }
    /** excel 类型：必须已关联 Doris 表 */
    private CalcTrialTable resolveCalcTrialTableForExcel(DwDatasetTable table) {
        if (table.getDorisTable() == null || table.getDorisTable().isBlank()) {
            throw new BusinessException("Excel 数据集未关联 Doris 表");
        }
        return new CalcTrialTable("`" + requireDorisTableName(table.getDorisTable()) + "`", true);
    }
    /** 数值类型关键字集合（S1067 拆分条件链） */
    private static final String NUMERIC_TYPE_HINTS = "DECIMAL,NUMERIC,FLOAT,DOUBLE";

    /** SQL 类型 → DE 类型映射（0=文本 1=日期 2=整数 3=浮点） */
    private int mapDeType(String sqlType) {
        if (sqlType == null) {
            return 0;
        }
        String upper = sqlType.toUpperCase();
        if (upper.contains("DATE") || upper.contains("TIME")) {
            return 1;
        }
        if (upper.contains("INT") || upper.contains("LONG")) {
            return 2;
        }
        if (isNumericLikeType(upper)) {
            return 3;
        }
        return 0; // 默认文本
    }

    /** 判断 SQL 类型是否命中数值关键字 */
    private static boolean isNumericLikeType(String upper) {
        for (String keyword : NUMERIC_TYPE_HINTS.split(",")) {
            if (upper.contains(keyword)) {
                return true;
            }
        }
        return false;
    }
    /**
     * 定位 SQL 末尾的顶层 ORDER BY 起始位置。
     * <p>仅当 ORDER BY 之后不含括号（避免误提子查询/函数内的排序）且不含 LIMIT（避免拼出两个 LIMIT）时返回下标。</p>
     */
    // by [GLM] CHB - 预览分页时上提 ORDER BY 使用
    private int lastTopLevelOrderBy(String sql) {
        String lower = sql.toLowerCase(Locale.ROOT);
        int idx = lower.lastIndexOf("order by");
        if (idx <= 0 || sql.indexOf('(', idx) >= 0) {
            return -1;
        }
        if (java.util.regex.Pattern.compile("\\blimit\\b").matcher(lower.substring(idx)).find()) {
            return -1;
        }
        return idx;
    }
    /** db 类型预览上下文（ // by [GLM] CHB S107 参数打包） */
    private record DbPreviewContext(BiProvider provider, String datasourceType, String config, String info,
                                    String dorisTable, List<DwDatasetField> dsFields, String paramWhere,
                                    int pageNum, int pageSize) {}
    /**
     * db 类型预览：SELECT * FROM table LIMIT N
     * // by [GLM] CHB S3776：表名解析与源表/Doris 双路径拆分
     */
    // by [GLM] ZR 显式列/计算字段/表头回填
    private QueryResult previewDb(DbPreviewContext ctx) {
        try {
            String tableName = resolvePreviewTableName(ctx.info(), ctx.dorisTable());
            if (tableName == null || tableName.isBlank()) {
                throw new BusinessException("未指定表名");
            }
            // 安全校验：表名只允许字母、数字、下划线
            if (!tableName.matches(SIMPLE_IDENTIFIER_REGEX)) {
                throw new BusinessException("表名格式非法");
            }
            // 已同步到 Doris 的数据集优先使用 dorisTable 查询。历史数据集中 datasourceId
            // 可能仍指向原始设备库，但 dorisTable 才是实际可预览的物化表；只有没有
            // Doris 表标识时，才通过原始数据源 Provider 查询。
            boolean hasDorisTable = ctx.dorisTable() != null && !ctx.dorisTable().isBlank();
            if (!hasDorisTable && !TYPE_DORIS.equalsIgnoreCase(ctx.datasourceType())) {
                return previewDbViaSource(ctx, tableName);
            }
            return previewDbViaDoris(ctx, tableName);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw dbError("DB预览", e);
        }
    }
    /** 预览表名解析：dorisTable 优先，回退 info.table（ // by [GLM] CHB S3776 提取） */
    private String resolvePreviewTableName(String info, String dorisTable) throws Exception {
        if (dorisTable != null && !dorisTable.isBlank()) {
            return dorisTable;
        }
        if (info != null && !info.isBlank()) {
            JsonNode infoNode = objectMapper.readTree(info);
            return infoNode.has(FIELD_TABLE) ? infoNode.get(FIELD_TABLE).asText() : null;
        }
        return null;
    }
    /** 源表路径：原始数据源 Provider 直查 + 表头显示名/计算字段回填 */
    private QueryResult previewDbViaSource(DbPreviewContext ctx, String tableName) {
        // 【等保2.0 B3-3】offset 统一走 safeOffset：即便上游漏钳制也不会溢出成负值
        int offset = safeOffset(ctx.pageNum(), ctx.pageSize());
        List<DwDatasetField> dsFields = ctx.dsFields();
        String selectList = buildExplicitSelectList(dsFields);
        String sql = SQL_SELECT_PREFIX + selectList + " FROM `" + tableName + "`"
                + (ctx.paramWhere() != null ? SQL_WHERE_PREFIX + ctx.paramWhere() : "")
                + SQL_LIMIT_PREFIX + ctx.pageSize() + SQL_OFFSET_PREFIX + offset;
        QueryResult result = ctx.provider().executeQuery(ctx.config(), sql, ctx.pageSize());
        if (result.getFields() != null && !dsFields.isEmpty()) {
            // 物理列表头回填显示名（origin_name 匹配）
            for (FieldInfo fi : result.getFields()) {
                dsFields.stream()
                        .filter(f -> f.getOriginName() != null && f.getOriginName().equals(fi.getName()))
                        .findFirst()
                        .ifPresent(match -> fi.setComment(match.getName()));
            }
            applyCalcFieldMeta(result, dsFields);
        }
        result.setTotal(result.getRows() == null ? 0 : result.getRows().size());
        return result;
    }
    /** Doris 路径：物化表/数据源表分页查询 + 显式列与计算字段表头构建 */
    private QueryResult previewDbViaDoris(DbPreviewContext ctx, String tableName) throws Exception {
        // 【等保2.0 B3-3】offset 统一走 safeOffset：即便上游漏钳制也不会溢出成负值
        int offset = safeOffset(ctx.pageNum(), ctx.pageSize());
        List<DwDatasetField> dsFields = ctx.dsFields();
        JdbcTemplate jdbc = getDorisJdbcTemplate();
        // 查询总行数（Doris 风格，使用反引号）
        Long totalValue = jdbc.queryForObject(DORIS_COUNT_SQL.formatted(sanitizeIdentifier(tableName))
                + (ctx.paramWhere() != null ? SQL_WHERE_PREFIX + ctx.paramWhere() : ""), Long.class); // NOSONAR: 标识符已过白名单校验
        long total = totalValue == null ? 0 : totalValue;
        // 分页查询数据（显式列：物理列 + 计算字段内联表达式）
        // 仅查询 Doris 物化表时使用 Doris 列名；查询 doris 类型数据源的源表时仍用原始列名
        String selectList = buildExplicitSelectList(dsFields);
        // ADV-152 评审 #5：分页 SELECT 与 COUNT 一致走公共白名单校验，
        // 消除同方法 COUNT 已 sanitize 而 SELECT 裸拼接的动态 SQL 拼接面（Sonar S2077）。
        String sql = SQL_SELECT_PREFIX + selectList + " FROM `" + sanitizeIdentifier(tableName) + "`"
                + (ctx.paramWhere() != null ? SQL_WHERE_PREFIX + ctx.paramWhere() : "")
                + SQL_LIMIT_PREFIX + ctx.pageSize() + SQL_OFFSET_PREFIX + offset;
        List<java.util.Map<String, Object>> rows = jdbc.queryForList(sql); // NOSONAR: 标识符已过白名单校验
        // 构建列 -> SQL 类型/显示名映射（计算字段列名为 c_{id}） // by [GLM] CHB S3776 提取
        Map<String, String> colToSqlType = new HashMap<>();
        Map<String, DwDatasetField> colToField = new HashMap<>();
        buildColTypeMaps(dsFields, colToSqlType, colToField);
        // 从查询结果构建 FieldInfo 列表
        List<FieldInfo> fieldInfos = buildFieldInfos(rows, colToSqlType, colToField);
        QueryResult result = new QueryResult();
        result.setFields(fieldInfos);
        result.setRows(rows);
        result.setTotal(total);
        return result;
    }
    /** 构建列 → SQL 类型 / 字段映射（计算字段列名 c_{id}） // by [GLM] CHB S3776 提取 */
    private void buildColTypeMaps(List<DwDatasetField> dsFields, Map<String, String> colToSqlType,
                                  Map<String, DwDatasetField> colToField) {
        for (DwDatasetField f : dsFields) {
            boolean isDerived = f.getExtField() != null && (f.getExtField() == 1 || f.getExtField() == 2);
            String col = isDerived ? "c_" + f.getId() : f.getOriginName();
            if (col == null || col.isBlank()) {
                continue;
            }
            colToSqlType.put(col, isDerived ? "calc" : f.getType());
            colToField.put(col.toLowerCase(Locale.ROOT), f);
        }
    }
    /** 从查询结果行构建 FieldInfo 列表（表头回填：计算字段/空显示名回退列名） */
    private List<FieldInfo> buildFieldInfos(List<java.util.Map<String, Object>> rows,
                                            Map<String, String> colToSqlType,
                                            Map<String, DwDatasetField> colToField) {
        List<FieldInfo> fieldInfos = new ArrayList<>();
        if (rows.isEmpty()) {
            return fieldInfos;
        }
        for (String col : rows.get(0).keySet()) {
            FieldInfo fi = new FieldInfo();
            fi.setName(col);
            fi.setType(colToSqlType.getOrDefault(col, DEFAULT_FIELD_TYPE));
            DwDatasetField field = colToField.get(col.toLowerCase(Locale.ROOT));
            fi.setComment(field == null || field.getName() == null || field.getName().isBlank()
                    ? col : field.getName());
            fieldInfos.add(fi);
        }
        return fieldInfos;
    }
    /** sql 类型预览上下文（ // by [GLM] CHB S107 参数打包） */
    private record SqlPreviewContext(BiProvider provider, String config, String info, int pageNum, int pageSize,
                                     List<DwDatasetField> dsFields, SqlParamInjector.UserContext userContext,
                                     java.util.Map<String, String> runtimeParams, String quote) {}
    /**
     * sql 类型预览：支持分页，将用户 SQL 作为子查询包装
     * // by [GLM] CHB S3776/S1141：分页构建与 COUNT 回填提取为独立方法
     */
    // by [GLM] ZR 显式列/计算字段/表头回填
    private QueryResult previewSql(SqlPreviewContext ctx) {
        try {
            JsonNode infoNode = objectMapper.readTree(ctx.info());
            String rawSql = infoNode.get("sql").asText().trim();
            if (rawSql.endsWith(";")) {
                rawSql = rawSql.substring(0, rawSql.length() - 1).trim();
            }
            // SQL 参数编译为绑定（${name} → ?，飞书 5.4） // by [GLM] ZR
            // by [GLM] CHB 等保：字面量拼接改参数绑定（P0-07）
            SqlParamInjector.InjectedSql injected = sqlParamInjector.inject(rawSql,
                    infoNode.has(FIELD_PARAMS) ? infoNode.get(FIELD_PARAMS).toString() : null,
                    ctx.runtimeParams(), ctx.userContext());
            // SQL 安全校验：JSqlParser 仅允许 SELECT（? 不是合法 SQL，用哑值版校验）
            biSqlValidator.validate(injected.validationSql());
            rawSql = injected.sql();
            // 显式列：物理列（反引号包裹原始列名）+ 计算字段（内联表达式，别名 c_{id}）
            String selectList = buildSqlDatasetSelectList(ctx.dsFields(), ctx.quote());
            // 列名/别名 -> 显示名，用于表头回填
            Map<String, String> labelToDisplay = new HashMap<>();
            for (DwDatasetField f : ctx.dsFields()) {
                boolean isCalc = f.getExtField() != null && f.getExtField() == 1;
                labelToDisplay.put(isCalc ? "c_" + f.getId() : f.getOriginName(), f.getName());
            }
            String pagedSql = buildPagedSubquerySql(rawSql, selectList,
                    safeOffset(ctx.pageNum(), ctx.pageSize()), ctx.pageSize());
            // 总数查询
            String countSql = "SELECT COUNT(*) AS _total FROM (" + extractCoreSql(rawSql) + ") AS _count_t";
            QueryResult dataResult = ctx.provider().executeQuery(ctx.config(), pagedSql, injected.args(), ctx.pageSize());
            // 表头显示名回填
            applyFieldDisplayNames(dataResult, labelToDisplay);
            // 执行 COUNT 获取真实总数
            applySqlTotalCount(ctx.provider(), ctx.config(), countSql, injected.args(), dataResult);
            return dataResult;
        } catch (BusinessException e) {
            // 校验类异常（BiSqlValidator/参数注入）文案面向用户，原样透出
            throw e;
        } catch (Exception e) {
            throw dbError("SQL预览", e);
        }
    }

    /** S134 拆嵌套：SQL 预览结果表头显示名回填（计算字段/物理列别名 → 显示名） */
    private void applyFieldDisplayNames(QueryResult dataResult, Map<String, String> labelToDisplay) {
        if (dataResult.getFields() == null) {
            return;
        }
        for (FieldInfo fi : dataResult.getFields()) {
            String display = labelToDisplay.get(fi.getName());
            if (display != null) {
                fi.setComment(display);
            }
        }
    }
    /** 顶层 ORDER BY 上提 + 子查询包装分页（ // by [GLM] CHB S3776 整块提取） */
    private String buildPagedSubquerySql(String rawSql, String selectList, int offset, int pageSize) {
        // 分页查询：包装为子查询；原 SQL 的顶层 ORDER BY 必须上提到外层，否则 Doris 外层查询会丢失排序导致结果乱序
        // by [GLM] CHB - 预览分页保留顶层 ORDER BY，避免按日期等维度展示时顺序错乱
        String coreSql = extractCoreSql(rawSql);
        String orderClause = "";
        int orderIdx = lastTopLevelOrderBy(rawSql);
        if (orderIdx > 0) {
            orderClause = " " + rawSql.substring(orderIdx);
            coreSql = rawSql.substring(0, orderIdx).trim();
        }
        return SQL_SELECT_PREFIX + selectList + " FROM (" + coreSql + ") AS _page_t" + orderClause
                + SQL_LIMIT_PREFIX + pageSize + SQL_OFFSET_PREFIX + offset;
    }
    /** 去除 SQL 尾部分号并 trim（分页/COUNT 包裹共用） */
    private static String extractCoreSql(String rawSql) {
        String core = rawSql.trim();
        if (core.endsWith(";")) {
            core = core.substring(0, core.length() - 1).trim();
        }
        return core;
    }
    /** COUNT 真实总数回填；失败降级为 rows.size（ // by [GLM] CHB S1141 嵌套 try 提取） */
    private void applySqlTotalCount(BiProvider provider, String config, String countSql,
                                    List<Object> args, QueryResult dataResult) {
        try {
            QueryResult countResult = provider.executeQuery(config, countSql, args, 1);
            if (countResult.getRows() != null && !countResult.getRows().isEmpty()) {
                Object cnt = countResult.getRows().get(0).get("_total");
                if (cnt != null) {
                    dataResult.setTotal(Long.parseLong(cnt.toString()));
                }
            }
        } catch (Exception e) {
            log.warn("SQL 类型 COUNT 查询失败，降级为 rows.size: {}", e.getMessage());
            dataResult.setTotal(dataResult.getRows() != null ? dataResult.getRows().size() : 0);
        }
    }
    /** 构建 db 类型的显式查询列：物理列（统一使用 originName 物理列名）+ 计算字段内联表达式（ // by [GLM] CHB S1172 移除未使用的 dorisNaming 参数） */
    // by [GLM] ZR
    String buildExplicitSelectList(List<DwDatasetField> dsFields) {
        if (dsFields == null || dsFields.isEmpty()) {
            return "*";
        }
        // 引用字段（extField=2）解引用所需的字段索引 // by [GLM] ZR
        java.util.Map<Long, DwDatasetField> byId = new java.util.HashMap<>();
        for (DwDatasetField f : dsFields) {
            byId.put(f.getId(), f);
        }
        List<String> cols = new ArrayList<>();
        for (DwDatasetField f : dsFields) {
            appendExplicitColumn(cols, f, byId);
        }
        return cols.isEmpty() ? "*" : String.join(", ", cols);
    }
    /** 单列追加：计算/引用字段内联表达式（别名 c_{id}）；物理列用 originName（ // by [GLM] CHB S3776 提取） */
    private void appendExplicitColumn(List<String> cols, DwDatasetField f, java.util.Map<Long, DwDatasetField> byId) {
        if (f.getExtField() != null && (f.getExtField() == 1 || f.getExtField() == 2)) {
            // 计算字段输出内联表达式；引用字段解引用到源列或源表达式，别名统一为 c_ 前缀加字段 ID
            String resolved = resolveFieldExpression(f, byId, 0);
            if (resolved != null && !resolved.isBlank()) {
                cols.add("(" + resolved + ") AS `c_" + f.getId() + "`");
            }
            return;
        }
        // name 是可编辑的展示名；查询必须使用物理列 originName，尤其是 Doris 表。
        String col = f.getOriginName();
        if (col != null && !col.isBlank()) {
            cols.add("`" + col + "`");
        }
    }
    /**
     * 解析字段到可查询表达式：ext=0 物理列名 / ext=1 表达式 / ext=2 解引用源字段（递归，深度≤3，环检测）。
     * // by [GLM] ZR
     */
    private String resolveFieldExpression(DwDatasetField f, java.util.Map<Long, DwDatasetField> byId, int depth) {
        if (depth > 3) {
            throw new BusinessException("字段引用嵌套过深（>3 层）");
        }
        if (f.getExtField() != null && f.getExtField() == 2) {
            DwDatasetField source = resolveFieldRefSource(f, byId);
            return resolveFieldExpression(source, byId, depth + 1);
        }
        if (f.getExtField() != null && f.getExtField() == 1) {
            return f.getOriginName();
        }
        return "`" + f.getOriginName() + "`";
    }

    /**
     * 引用字段（extField=2）解引用到源字段（ // by [GLM] CHB S1541 整块搬移）：
     * 格式解析/存在性/循环引用校验的异常文案与原实现完全一致。
     */
    private DwDatasetField resolveFieldRefSource(DwDatasetField f, java.util.Map<Long, DwDatasetField> byId) {
        String ref = f.getOriginName();
        if (ref == null || !ref.startsWith("[") || !ref.endsWith("]")) {
            throw new BusinessException("引用字段「" + f.getName() + "」的引用格式无效");
        }
        Long sourceId;
        try {
            sourceId = Long.parseLong(ref.substring(1, ref.length() - 1));
        } catch (NumberFormatException e) {
            throw new BusinessException("引用字段「" + f.getName() + "」的引用格式无效");
        }
        DwDatasetField source = byId.get(sourceId);
        if (source == null) {
            throw new BusinessException("引用字段「" + f.getName() + "」的源字段不存在（可能已被删除）");
        }
        if (source.getId().equals(f.getId())) {
            throw new BusinessException("引用字段「" + f.getName() + "」存在循环引用");
        }
        return source;
    }
    /** 构建 sql 类型的显式查询列：物理列（按方言引用）+ 计算字段内联表达式 */
    // by [GLM] ZR
    private String buildSqlDatasetSelectList(List<DwDatasetField> dsFields, String quote) {
        if (dsFields == null || dsFields.isEmpty()) {
            return "*";
        }
        List<String> items = new ArrayList<>();
        for (DwDatasetField f : dsFields) {
            if (f.getOriginName() == null || f.getOriginName().isBlank()) {
                continue;
            }
            if (f.getExtField() != null && f.getExtField() == 1) {
                items.add("(" + f.getOriginName() + ") AS " + quote + "c_" + f.getId() + quote);
            } else {
                // 【修正】原实现固定用反引号，PostgreSQL/openGauss 会报 syntax error at or near "`"
                items.add(quote + f.getOriginName() + quote);
            }
        }
        return items.isEmpty() ? "*" : String.join(", ", items);
    }
    /** 将查询结果中 c_{id} 计算列的表头替换为计算字段显示名，类型标记为 calc */
    // by [GLM] ZR
    private void applyCalcFieldMeta(QueryResult result, List<DwDatasetField> fields) {
        if (fields == null || fields.isEmpty() || result.getFields() == null) {
            return;
        }
        Map<Long, DwDatasetField> calcById = buildCalcFieldIndex(fields);
        if (calcById.isEmpty()) {
            return;
        }
        for (FieldInfo fi : result.getFields()) {
            DwDatasetField cf = resolveCalcFieldByName(fi == null ? null : fi.getName(), calcById);
            if (cf != null) {
                fi.setComment(cf.getName());
                fi.setType("calc");
            }
        }
    }

    /** 计算字段（extField=1）按 ID 建索引（ // by [GLM] CHB S1541 整块搬移） */
    private Map<Long, DwDatasetField> buildCalcFieldIndex(List<DwDatasetField> fields) {
        Map<Long, DwDatasetField> calcById = new HashMap<>();
        for (DwDatasetField f : fields) {
            if (f.getExtField() == null || f.getExtField() != 1) {
                continue;
            }
            calcById.put(f.getId(), f);
        }
        return calcById;
    }
    /** 解析 "c_{id}" 列名对应的计算字段；非该形态或找不到时返回 null（ // by [GLM] CHB S135 合并 continue） */
    private static DwDatasetField resolveCalcFieldByName(String fieldName, Map<Long, DwDatasetField> calcById) {
        if (fieldName == null || !fieldName.startsWith("c_")) {
            return null;
        }
        try {
            return calcById.get(Long.parseLong(fieldName.substring(2)));
        } catch (NumberFormatException ignored) {
            // 【等保2.0 B3-25】字段名非 "c<id>" 形态，不是计算字段，跳过即可
            return null;
        }
    }
    /** 保存计算字段：表达式黑名单校验 + 试算 + 重名校验，extField=1 落库 */
    @Override
    // by [GLM] ZR
    // by [GLM] ZR（问题48：saveCalcField 新增/编辑计算字段后 dw:fields 缓存未失效，列表读旧值，与 copyField 对齐补 CacheEvict）
    @org.springframework.cache.annotation.CacheEvict(value = "dw:fields", allEntries = true)
    public DatasetFieldVO saveCalcField(DatasetCalcFieldRequest request) {
        DwDatasetTable table = tableMapper.selectById(request.getTableId());
        if (table == null) {
            throw new BusinessException("数据集不存在");
        }
        String name = assertCalcFieldUsable(table, request);
        String expression = request.getExpression().trim();
        List<DwDatasetField> all = fieldMapper.selectByTableId(request.getTableId());
        assertCalcFieldNameUnique(request, all, name);
        // 试算：表达式必须能在真实数据上执行
        QueryResult trial = trialCalcField(table, expression);
        if (trial.getRows() == null || trial.getRows().isEmpty()) {
            throw new BusinessException("表达式试算无结果，请检查表达式");
        }
        Integer deType = request.getDeType() != null ? request.getDeType() : 0;
        String groupType = resolveGroupType(
                request.getGroupType() != null && !request.getGroupType().isBlank() ? request.getGroupType() : null,
                deType);
        DwDatasetField f = resolveCalcTargetField(request, all);
        f.setOriginName(expression);
        f.setName(name);
        f.setDeType(deType);
        f.setGroupType(groupType);
        f.setChecked(1);
        if (request.getId() != null) {
            fieldMapper.updateById(f);
        } else {
            fieldMapper.batchInsert(List.of(f));
        }
        log.info("[saveCalcField] 计算字段已保存, tableId={}, id={}, name={}", request.getTableId(), f.getId(), name);
        return DatasetFieldVO.fromEntity(f);
    }
    /**
     * 字段复制（方案A 引用字段）：extField=2，origin_name=[源字段ID]，
     * 查询时解引用到源字段（源改名/改类型副本自动跟随）。
     * // by [GLM] ZR
     */
    @Override
    @org.springframework.cache.annotation.CacheEvict(value = "dw:fields", allEntries = true)
    public DatasetFieldVO copyField(Long tableId, Long fieldId) {
        DwDatasetTable table = tableMapper.selectById(tableId);
        if (table == null) {
            throw new BusinessException("数据集不存在");
        }
        if ("api".equalsIgnoreCase(table.getType())) {
            throw new BusinessException("API 类型数据集不支持字段复制");
        }
        DwDatasetField source = fieldMapper.selectById(fieldId);
        if (source == null || !tableId.equals(source.getTableId())) {
            throw new BusinessException("源字段不存在");
        }
        List<DwDatasetField> all = fieldMapper.selectByTableId(tableId);
        // 副本名：源名_copy / _copy2 ... 去重
        String baseName = source.getName() + "_copy";
        java.util.Set<String> existingNames = new java.util.HashSet<>();
        for (DwDatasetField fi : all) {
            existingNames.add(fi.getName());
        }
        String name = baseName;
        int seq = 1;
        while (existingNames.contains(name)) {
            seq++;
            name = baseName + seq;
        }
        DwDatasetField f = new DwDatasetField();
        f.setId(IdUtil.nextId());
        f.setTableId(tableId);
        f.setName(name);
        f.setOriginName("[" + fieldId + "]");
        f.setGroupType(source.getGroupType());
        f.setType(source.getType());
        f.setDeType(source.getDeType());
        f.setChecked(1);
        int maxIdx = all.stream().mapToInt(fi -> fi.getColumnIndex() == null ? 0 : fi.getColumnIndex()).max().orElse(-1);
        f.setColumnIndex(maxIdx + 1);
        f.setExtField(2);
        fieldMapper.batchInsert(List.of(f));
        log.info("[copyField] 字段复制完成, tableId={}, sourceId={}, copyId={}, name={}", tableId, fieldId, f.getId(), name);
        return DatasetFieldVO.fromEntity(f);
    }
    /** 试算计算字段表达式，返回 {success, sample, message} */
    @Override
    // by [GLM] ZR
    public Map<String, Object> validateCalcField(DatasetCalcFieldRequest request) {
        DwDatasetTable table = tableMapper.selectById(request.getTableId());
        if (table == null) {
            throw new BusinessException("数据集不存在");
        }
        if ("api".equalsIgnoreCase(table.getType())) {
            throw new BusinessException("API 类型数据集不支持计算字段");
        }
        validateCalcExpression(request.getExpression());
        Map<String, Object> resp = new HashMap<>();
        try {
            QueryResult trial = trialCalcField(table, request.getExpression().trim());
            String sample = trial.getRows() != null && !trial.getRows().isEmpty()
                    ? String.valueOf(trial.getRows().get(0).values().iterator().next()) : null;
            resp.put("success", true);
            resp.put("sample", sample);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            resp.put("success", false);
            resp.put("message", "表达式执行失败: " + e.getMessage());
            resp.put("sample", null);
        }
        return resp;
    }
    /** 表达式校验：改调 BiSqlValidator AST 白名单（JSqlParser 解析 + 节点/函数白名单，解析失败一律拒绝） */
    // by [GLM] CHB SEC-010：原 contains 黑名单存在 "( select\n 1)" 换行拆词等绕过样本，替换为 AST 白名单
    private void validateCalcExpression(String expression) {
        biSqlValidator.validateCalcExpression(expression);
    }
    /** 表达式试算：优先 Doris 物化表，失败或无物化表时回退原始数据源 */
    // by [GLM] CHB SEC-010：
    //① 表达式先过 AST 白名单（双保险）；② SQL 数据集原 SQL 先过现有 BiSqlValidator 再作为派生表包裹，
    //外层统一 SELECT (<表达式>) FROM (...) t LIMIT 1，原 SQL 无法被表达式逃逸；
    //③ Doris 表名补标识符白名单（原 dorisTable 未校验直接反引号内联）。
    private QueryResult trialCalcField(DwDatasetTable table, String expression) {
        validateCalcExpression(expression);
        CalcTrialTable trialTable = resolveCalcTrialTable(table);
        String sql = "SELECT (" + expression + ") AS calc_result FROM " + trialTable.tableExpr() + " LIMIT 1";
        if (trialTable.useDoris()) {
            try {
                QueryResult qr = new QueryResult();
                List<Map<String, Object>> rows = getDorisJdbcTemplate().queryForList(sql); // NOSONAR: 标识符已过白名单校验
                qr.setRows(rows);
                qr.setTotal(rows.size());
                return qr;
            } catch (Exception e) {
                log.warn("[trialCalcField] Doris 试算失败，回退原始数据源: {}", e.getMessage());
                if (!"db".equals(table.getType()) || table.getDatasourceId() == null) {
                    // by [GLM] CHB SEC-025：对外固定文案，原始异常落日志
                    log.warn("[trialCalcField] Doris 试算失败且无法回退原始数据源: {}", e.getMessage());
                    throw new BusinessException("试算失败，请检查表达式或稍后重试");
                }
                // 回退原始数据源：表名与 info 节点同源，走同一标识符白名单
                sql = "SELECT (" + expression + ") AS calc_result FROM `"
                        + requireDorisTableName(extractTableName(table.getInfo())) + "` LIMIT 1";
                DwDatasource ds = datasourceMapper.selectById(table.getDatasourceId());
                if (ds == null) {
                    throw new BusinessException("数据源不存在");
                }
                BiProvider provider = providerFactory.getProvider(ds.getType());
                return provider.executeQuery(ds.getConfiguration(), sql, 1);
            }
        }
        DwDatasource ds = datasourceMapper.selectById(table.getDatasourceId());
        if (ds == null) {
            throw new BusinessException("数据源不存在");
        }
        BiProvider provider = providerFactory.getProvider(ds.getType());
        return provider.executeQuery(ds.getConfiguration(), sql, 1);
    }
    /** SEC-010：Doris 物化表名标识符白名单（防止反引号内联被表名中的引号/注释形状破坏） // by [GLM] CHB */
    private static String requireDorisTableName(String name) {
        if (name == null || !name.matches(SIMPLE_IDENTIFIER_REGEX)) {
            throw new BusinessException("Doris 表名格式非法");
        }
        return name;
    }
    /**
     * API 数据集物化预览：调度刷新后数据落 Doris，优先从物化表分页读取。
     * 表不存在或查询失败时返回 null，由调用方回退实时拉取。
     * // by [GLM] ZR
     */
    private QueryResult previewApiMaterialized(String dorisTable, Long tableId, int pageNum, int pageSize) {
        try {
            if (dorisTable == null || !dorisTable.matches(SIMPLE_IDENTIFIER_REGEX)) {
                return null;
            }
            JdbcTemplate jdbc = getDorisJdbcTemplate();
            Long total = jdbc.queryForObject(DORIS_MATERIALIZED_COUNT_SQL.formatted(sanitizeIdentifier(dorisTable)), Long.class); // NOSONAR: 标识符已过白名单校验
            if (total == null) {
                return null;
            }
            // 【等保2.0 B3-3】offset 统一走 safeOffset
            int offset = safeOffset(pageNum, pageSize);
            List<Map<String, Object>> rows = jdbc.queryForList(
                    SQL_SELECT_PREFIX + "* FROM `datahub`.`" + sanitizeIdentifier(dorisTable) + "`"
                            + SQL_LIMIT_PREFIX + pageSize + SQL_OFFSET_PREFIX + offset); // NOSONAR: 标识符已过白名单校验
            Map<String, String> colToOrigin = new HashMap<>();
            Map<String, String> colToType = new HashMap<>();
            if (tableId != null) {
                for (DwDatasetField f : fieldMapper.selectByTableId(tableId)) {
                    colToType.put(f.getOriginName(), f.getType());
                    colToOrigin.put(f.getOriginName(), f.getName());
                }
            }
            List<FieldInfo> fieldInfos = new ArrayList<>();
            if (!rows.isEmpty()) {
                for (String col : rows.get(0).keySet()) {
                    FieldInfo fi = new FieldInfo();
                    fi.setName(col);
                    fi.setType(colToType.getOrDefault(col, DEFAULT_FIELD_TYPE));
                    fi.setComment(colToOrigin.getOrDefault(col, col));
                    fieldInfos.add(fi);
                }
            }
            QueryResult result = new QueryResult();
            result.setFields(fieldInfos);
            result.setRows(rows);
            result.setTotal(total);
            return result;
        } catch (Exception e) {
            log.info("[previewApiMaterialized] 物化表不可用，回退实时拉取: {}", e.getMessage());
            return null;
        }
    }
    /**
     * api 类型预览：拉取 API 数据
     */
    private QueryResult previewApi(BiProvider provider, String config, String info, int limit) {
        try {
            JsonNode infoNode = objectMapper.readTree(info);
            int apiIndex = infoNode.has(FIELD_API_DEFINITION_INDEX) ? infoNode.get(FIELD_API_DEFINITION_INDEX).asInt() : 0;
            // 通过 ApiProvider.fetchApiData 拉取原始 JSON 数据
            if (provider instanceof com.aidemo.api.warehouse.provider.ApiProvider apiProvider) {
                String rawData = apiProvider.fetchApiData(config, apiIndex);
                // 获取字段信息用于构建 QueryResult
                List<FieldInfo> fields = apiProvider.getTableFields(config, String.valueOf(apiIndex));
                // 解析 JSON 数据为行列表
                com.aidemo.api.warehouse.provider.QueryResult result = new com.aidemo.api.warehouse.provider.QueryResult();
                result.setFields(fields);
                result.setTotal(0);
                JsonNode dataNode = extractApiDataNode(rawData, config, apiIndex);
                if (dataNode != null && dataNode.isArray()) {
                    List<java.util.Map<String, Object>> rows =
                            buildApiPreviewRows(dataNode, limit, lengthTruncateMap(result.getFields()));
                    result.setRows(rows);
                    result.setTotal(rows.size());
                }
                return result;
            }
            throw new BusinessException("API Provider 不可用");
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw dbError("API预览", e);
        }
    }
    /** 按配置的 dataPath 从原始 JSON 定位数据数组（ // by [GLM] CHB S3776 整块提取） */
    private JsonNode extractApiDataNode(String rawData, String config, int apiIndex) throws Exception {
        // 用 JsonPath 解析 rawData 获取行数据
        JsonNode dataRoot = objectMapper.readTree(rawData);
        // 从配置中获取 dataPath
        JsonNode configNode = objectMapper.readTree(config);
        JsonNode apiDefs = configNode.get("apiDefinitions");
        String dataPath = "$.data";
        if (apiDefs != null && apiDefs.size() > apiIndex) {
            JsonNode apiDef = apiDefs.get(apiIndex);
            if (apiDef.has("dataPath")) {
                dataPath = apiDef.get("dataPath").asText();
            }
        }
        // 简单实现：取 dataPath 指向的数组
        JsonNode dataNode = dataRoot;
        if (!"$".equals(dataPath)) {
            String[] parts = dataPath.replace("$.", "").split("\\.");
            for (String part : parts) {
                if (dataNode != null && dataNode.has(part)) {
                    dataNode = dataNode.get(part);
                }
            }
        }
        return dataNode;
    }
    /** 字段长度截断表（预览层与提取层同规则生效） // by [GLM] ZR */
    private static Map<String, Integer> lengthTruncateMap(List<FieldInfo> fields) {
        Map<String, Integer> lengthByField = new java.util.HashMap<>();
        for (FieldInfo fi : fields) {
            if (fi.getLength() != null && fi.getLength() > 0) {
                lengthByField.put(fi.getName(), fi.getLength());
            }
        }
        return lengthByField;
    }
    /** 逐行转换 + 超长字符串按字段长度截断 */
    private List<java.util.Map<String, Object>> buildApiPreviewRows(JsonNode dataNode, int limit,
                                                                    Map<String, Integer> lengthByField) {
        java.util.List<java.util.Map<String, Object>> rows = new java.util.ArrayList<>();
        int count = Math.min(dataNode.size(), limit);
        for (int i = 0; i < count; i++) {
            JsonNode row = dataNode.get(i);
            java.util.Map<String, Object> rowMap = objectMapper.convertValue(row,
                    new com.fasterxml.jackson.core.type.TypeReference<java.util.Map<String, Object>>() {});
            for (Map.Entry<String, Integer> e : lengthByField.entrySet()) {
                Object v = rowMap.get(e.getKey());
                if (v instanceof String s && s.length() > e.getValue()) {
                    rowMap.put(e.getKey(), s.substring(0, e.getValue()));
                }
            }
            rows.add(rowMap);
        }
        return rows;
    }
    private DatasetTableVO toVO(DwDatasetTable t) {
        DatasetTableVO vo = DatasetTableVO.fromEntity(t);
        // 关联数据源名称（单实体路径保持逐条查询：getById/保存后返回等低频场景）
        if (t.getDatasourceId() != null) {
            try {
                DwDatasource ds = datasourceMapper.selectById(t.getDatasourceId());
                if (ds != null) {
                    vo.setDatasourceName(ds.getName());
                }
            } catch (Exception e) {
                // 【等保2.0 B3-25】仅影响列表展示的数据源名称，降级留空；仍记录 debug 便于排查脏数据源引用
                log.debug("回填数据源名称失败(仅影响展示): tableId={}, datasourceId={}, error={}",
                        t.getId(), t.getDatasourceId(), e.getMessage());
            }
        }
        // Excel 导入的数据集无数据源，显示友好名称
        if (vo.getDatasourceName() == null && TYPE_EXCEL.equals(t.getType())) {
            vo.setDatasourceName("Excel 导入");
        }
        return vo;
    }
    /** // by [GLM] CHB - 列表页专用：数据源名称由批量查询的 Map 回填（缺失留空走 Excel 友好名兜底） */
    private DatasetTableVO toVO(DwDatasetTable t, Map<Long, String> nameById) {
        DatasetTableVO vo = DatasetTableVO.fromEntity(t);
        if (t.getDatasourceId() != null) {
            vo.setDatasourceName(nameById.get(t.getDatasourceId()));
        }
        // Excel 导入的数据集无数据源，显示友好名称
        if (vo.getDatasourceName() == null && TYPE_EXCEL.equals(t.getType())) {
            vo.setDatasourceName("Excel 导入");
        }
        return vo;
    }
    /**
     * // by [GLM] CHB - 批量收集数据集引用的数据源名称（一次 IN 查询）
     */
    private Map<Long, String> datasourceNamesOf(List<DwDatasetTable> tables) {
        List<Long> ids = tables.stream()
                .map(DwDatasetTable::getDatasourceId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            Map<Long, String> nameById = new HashMap<>();
            for (DwDatasource ds : datasourceMapper.selectByIds(ids)) {
                nameById.put(ds.getId(), ds.getName());
            }
            return nameById;
        } catch (Exception e) {
            log.debug("批量回填数据源名称失败(仅影响展示): {}", e.getMessage());
            return Map.of();
        }
    }
    /** 从 info JSON 提取 params 定义（无则返回 null） // by [GLM] ZR */
    private String extractParamsDef(String info) {
        if (info == null || info.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(info);
            return node.has(FIELD_PARAMS) && node.get(FIELD_PARAMS).isArray() ? node.get(FIELD_PARAMS).toString() : null;
        } catch (Exception e) {
            return null;
        }
    }
    /** 将 SQL 中的 ${param} 占位符替换为哑元 1（仅用于保存前的语法校验，不影响保存原文）
     *  // by [GLM] ZR（ // by [GLM] CHB S8491 悬空 Javadoc 归位） */
    private String stripSqlPlaceholders(String sql) {
        String s = sql;
        while (s.contains("${")) {
            int start = s.indexOf("${");
            int end = s.indexOf("}", start);
            if (end < 0) {
                break;
            }
            s = s.substring(0, start) + "1" + s.substring(end + 1);
        }
        return s;
    }
}
