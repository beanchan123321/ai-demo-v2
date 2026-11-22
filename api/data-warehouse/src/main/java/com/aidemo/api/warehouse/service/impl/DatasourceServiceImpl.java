//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB SEC-005/SEC-005c 数据源归属与操作人：create/copy 记录真实操作人（原固定 system）；
// update/delete 经 DatasourceAccessGuard 归属校验（创建者本人 或 权限快照含 warehouse:datasource:manage → 放行，否则 403）；
// mergeMaskedConfiguration 增加 apiDefinitions[].auth 掩码还原（配套 DatasourceVO 掩码扩展 N4）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3864/S1192/S8688/S1066/S108/S8491/S3776：peek 换 map、类型/状态提常量、.now() 显式时区、合并嵌套 if、api 掩码还原提取私有方法
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.provider.*;
import com.aidemo.api.warehouse.service.DatasourceService;
import com.aidemo.api.warehouse.support.DatasourceAccessGuard;
import com.aidemo.api.warehouse.vo.DatasourceRequest;
import com.aidemo.api.warehouse.vo.DatasourceVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.TimeZones;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;
import com.aidemo.common.util.SqlLikeEscape;

@Slf4j
@Service
@RequiredArgsConstructor
public class DatasourceServiceImpl implements DatasourceService {

    private final DwDatasourceMapper datasourceMapper;
    private final DwDatasetTableMapper datasetTableMapper;
    private final ProviderFactory providerFactory;
    private final SshTunnelManager sshTunnelManager; //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    private final DatasourceAccessGuard accessGuard; //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005c 归属校验

    /**
     * 分页查询数据源
     *
     * @param type     数据源类型
     * @param keyword  关键词
     * @param pageNum  页码
     * @param pageSize 每页数量
     * @return 分页结果
     */
    @Override
    public PageResult<DatasourceVO> page(String type, String keyword, int pageNum, int pageSize) {
        log.info("分页查询数据源, type={}, keyword={}, page={}/{}", type, keyword, pageNum, pageSize);
        //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        String escKeyword = SqlLikeEscape.escape(keyword);
        int total = datasourceMapper.countList(type, escKeyword);
        int offset = (pageNum - 1) * pageSize;
        List<DwDatasource> list = datasourceMapper.selectList(type, escKeyword, offset, pageSize);
        List<DatasourceVO> voList = list.stream()
                .map(DatasourceVO::fromEntity)
                .map(vo -> {
                    vo.maskSensitiveFields(); //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR 等保整改：列表恢复脱敏（原实现明文回传凭据）；S3864 peek 换 map
                    return vo;
                })
                .collect(Collectors.toList());
        return PageResult.of(voList, (long) total, pageNum, pageSize);
    }

    /**
     * 根据 ID 查询数据源详情
     *
     * @param id 数据源 ID
     * @return 数据源详情
     */
    @Override
    public String getConfigurationById(Long id) {
        DwDatasource ds = datasourceMapper.selectById(id);
        return ds == null ? null : ds.getConfiguration();
    }

    public DatasourceVO getById(Long id) {
        log.info("查询数据源详情, id={}", id);
        DwDatasource entity = datasourceMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException("数据源不存在");
        }
        //@AI-GEN:2026-10-22 [MOD] by [Bolt] 历史注释：编辑弹窗曾要求明文返回（等保整改已回退）
        // 2026-10-27 [MOD] by [GLM] ZR 等保整改：恢复掩码返回；编辑回写由 mergeMaskedConfiguration 用库中真值替换 ****** 闭环支撑
        // （configuration 在库中是密文，由 EncryptedConfigTypeHandler 读取时解密）
        DatasourceVO vo = DatasourceVO.fromEntity(entity);
        vo.maskSensitiveFields();
        return vo;
    }

    /**
     * 新增数据源（含连接测试）
     *
     * @param request 新增请求
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(DatasourceRequest request, String operatorName) {
        log.info("新增数据源: name={}, type={}, operator={}", request.getName(), request.getType(), operatorName);

        // 校验名称唯一
        checkNameUnique(request.getName(), request.getType(), null);

        // 测试连接
        BiProvider provider = providerFactory.getProvider(request.getType());
        CheckResult result = provider.checkStatus(request.getConfiguration());
        // 保存前强制通过测试连接（飞书 5.3） //@AI-GEN:2026-10-16 [MOD] by [GLM] ZR
        if (!result.isSuccess()) {
            throw new BusinessException("测试连接失败，无法保存：" + result.getMessage());
        }
        String status = result.isSuccess() ? STATUS_SUCCESS : STATUS_ERROR;

        DwDatasource entity = new DwDatasource();
        entity.setId(IdUtil.nextId());
        entity.setName(request.getName());
        entity.setDescription(request.getDescription());
        entity.setType(request.getType());
        entity.setConfiguration(request.getConfiguration());
        entity.setStatus(status);
        entity.setVersion(result.getVersion());
        // 【等保2.0 SEC-005】记录真实操作人（网关注入），作为后续写操作归属校验凭据；无身份头时退回 system（视同无主）
        entity.setCreateBy(operatorName == null || operatorName.isBlank() ? "system" : operatorName);
        entity.setCreateTime(LocalDateTime.now(TimeZones.CN));
        entity.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        datasourceMapper.insert(entity);

        // MySQL 类型异步创建连接池
        if (TYPE_MYSQL.equals(request.getType()) && result.isSuccess()) {
            try {
                providerFactory.getMysqlProvider().getOrCreatePool(entity.getId(), request.getConfiguration());
            } catch (Exception e) {
                log.warn("创建连接池失败(非致命): {}", e.getMessage());
            }
        }

        if (!result.isSuccess()) {
            log.warn("数据源创建成功但连接测试失败: {}", result.getMessage());
        }
    }

    private static final String MASK = "******";

    /** 数据源类型与状态常量（S1192） */
    private static final String TYPE_MYSQL = "mysql";
    private static final String TYPE_POSTGRESQL = "postgresql";
    private static final String TYPE_OPENGAUSS = "opengauss";
    private static final String TYPE_DORIS = "doris";
    private static final String STATUS_SUCCESS = "success";
    private static final String STATUS_ERROR = "error";
    private static final String FIELD_API_DEFINITIONS = "apiDefinitions";

    /**
     * 编辑数据源（含脱敏字段还原和连接测试）
     *
     * @param id      数据源 ID
     * @param request 编辑请求
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, DatasourceRequest request, String operatorId, String operatorName) {
        log.info("编辑数据源, id={}, name={}, operator={}", id, request.getName(), operatorName);
        DwDatasource existing = datasourceMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException("数据源不存在");
        }
        // 【等保2.0 SEC-005c】归属校验：创建者本人 或 权限快照含管理权限码方可编辑
        //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB（升级为 Redis 权限快照校验，替代纯姓名比对）
        accessGuard.assureWriteAccess(existing.getCreateBy(), operatorId, operatorName);

        // 校验名称唯一（排除自身）
        checkNameUnique(request.getName(), request.getType(), id);

        // 合并脱敏字段：前端回传的 "******" 用 DB 中的真实值替换
        String mergedConfig = mergeMaskedConfiguration(existing.getConfiguration(), request.getConfiguration(), request.getType());

        // 测试连接（使用合并后的真实配置）
        BiProvider provider = providerFactory.getProvider(request.getType());
        CheckResult result = provider.checkStatus(mergedConfig);
        // 保存前强制通过测试连接（飞书 5.3） //@AI-GEN:2026-10-16 [MOD] by [GLM] ZR
        if (!result.isSuccess()) {
            throw new BusinessException("测试连接失败，无法保存：" + result.getMessage());
        }
        String status = result.isSuccess() ? STATUS_SUCCESS : STATUS_ERROR;

        existing.setName(request.getName());
        existing.setDescription(request.getDescription());
        existing.setType(request.getType());
        existing.setConfiguration(mergedConfig);
        existing.setStatus(status);
        existing.setVersion(result.getVersion());
        existing.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        datasourceMapper.updateById(existing);

        // 回收旧隧道（连接配置可能变更）并重建各类型连接池 //@AI-GEN:2026-10-16 [MOD] by [GLM] ZR
        sshTunnelManager.closeByKey(existing.getConfiguration(), defaultPortOf(request.getType()));
        rebuildPoolQuietly(request.getType(), id, mergedConfig);
    }

    /** 按类型重建连接池（非致命） */
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    private void rebuildPoolQuietly(String type, Long id, String config) {
        try {
            switch (type) {
                case TYPE_MYSQL -> providerFactory.getMysqlProvider().rebuildPool(id, config);
                case TYPE_POSTGRESQL, TYPE_OPENGAUSS -> providerFactory.getPostgreSQLProvider().rebuildPool(id, config);
                case TYPE_DORIS -> providerFactory.getDorisProvider().removePool(id);
                default -> {
                    // 其余类型（api 等）无连接池，无需重建
                }
            }
        } catch (Exception e) {
            log.warn("重建连接池失败(非致命): {}", e.getMessage());
        }
    }

    /** 数据库类型默认端口（隧道回收键计算用） */
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    private int defaultPortOf(String type) {
        return switch (type) {
            case TYPE_POSTGRESQL, TYPE_OPENGAUSS -> 5432;
            case TYPE_DORIS -> 9030;
            default -> 3306;
        };
    }

    /** 请求中该字段为掩码时，用库中真实值回填（不存在该字段则保持原样） */
    private void restoreMaskedSecret(com.fasterxml.jackson.databind.node.ObjectNode requestJson,
                                     com.fasterxml.jackson.databind.node.ObjectNode existingJson,
                                     String field) {
        if (requestJson.has(field) && existingJson.has(field)
                && MASK.equals(requestJson.get(field).asText())) {
            requestJson.set(field, existingJson.get(field));
        }
    }

    /**
     * 合并脱敏配置：前端编辑时收到的 password/headers 是 "******"，
     * 回传时需要用 DB 中的真实值替换，避免连接测试失败和真实密码被覆盖。
     */
    private String mergeMaskedConfiguration(String existingConfig, String requestConfig, String type) {
        if (existingConfig == null || requestConfig == null) {
            return requestConfig;
        }
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            com.fasterxml.jackson.databind.node.ObjectNode existingJson =
                    (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(existingConfig);
            com.fasterxml.jackson.databind.node.ObjectNode requestJson =
                    (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(requestConfig);

            // 【修正】脱敏还原必须覆盖所有数据库类型：原实现只处理 mysql，
            // postgresql/opengauss/doris 等会把 "******" 当作真实口令去连库，
            // 表现为「不改任何内容直接测试连接」报 Invalid username/password。
            restoreMaskedSecret(requestJson, existingJson, "password");
            // SSH 隧道凭据同样脱敏
            com.fasterxml.jackson.databind.JsonNode reqSsh = requestJson.get("ssh");
            com.fasterxml.jackson.databind.JsonNode existSsh = existingJson.get("ssh");
            if (reqSsh instanceof com.fasterxml.jackson.databind.node.ObjectNode reqSshNode
                    && existSsh instanceof com.fasterxml.jackson.databind.node.ObjectNode existSshNode) {
                restoreMaskedSecret(reqSshNode, existSshNode, "password");
                restoreMaskedSecret(reqSshNode, existSshNode, "privateKey");
            }

            // API: 敏感 header 与 auth 凭据脱敏还原（headers 按值=掩码还原任意键；
            // auth 掩码字段 keyValue/clientSecret/password/token/secret 由 DatasourceVO 掩码，同规则还原）
            //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB（N4：auth 掩码还原闭环，原仅 headers）
            if ("api".equals(type) && requestJson.has(FIELD_API_DEFINITIONS) && existingJson.has(FIELD_API_DEFINITIONS)) {
                restoreMaskedApiDefinitions(requestJson, existingJson);
            }

            return mapper.writeValueAsString(requestJson);
        } catch (Exception e) {
            log.warn("合并脱敏配置失败, 使用原始请求配置: {}", e.getMessage());
            return requestConfig;
        }
    }

    /** API 定义逐条掩码还原（headers 值=掩码还原任意键；auth 掩码字段还原） //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S3776 整块提取 */
    private void restoreMaskedApiDefinitions(com.fasterxml.jackson.databind.node.ObjectNode requestJson,
                                             com.fasterxml.jackson.databind.node.ObjectNode existingJson) {
        com.fasterxml.jackson.databind.JsonNode reqDefs = requestJson.get(FIELD_API_DEFINITIONS);
        com.fasterxml.jackson.databind.JsonNode existDefs = existingJson.get(FIELD_API_DEFINITIONS);
        if (!reqDefs.isArray() || !existDefs.isArray()) {
            return;
        }
        for (int i = 0; i < Math.min(reqDefs.size(), existDefs.size()); i++) {
            restoreMaskedHeaders(reqDefs.get(i), existDefs.get(i));
            restoreMaskedAuth(reqDefs.get(i), existDefs.get(i));
        }
    }

    /** headers：值等于掩码的字段用库中真实值还原 */
    private void restoreMaskedHeaders(com.fasterxml.jackson.databind.JsonNode reqDef, com.fasterxml.jackson.databind.JsonNode existDef) {
        com.fasterxml.jackson.databind.JsonNode reqHeaders = reqDef.get("headers");
        com.fasterxml.jackson.databind.JsonNode existHeaders = existDef.get("headers");
        if (reqHeaders == null || !reqHeaders.isObject() || existHeaders == null || !existHeaders.isObject()) {
            return;
        }
        com.fasterxml.jackson.databind.node.ObjectNode reqH = (com.fasterxml.jackson.databind.node.ObjectNode) reqHeaders;
        reqH.fieldNames().forEachRemaining(name -> {
            if (MASK.equals(reqH.get(name).asText()) && existHeaders.has(name)) {
                reqH.set(name, existHeaders.get(name));
            }
        });
    }

    /** auth：掩码字段（keyValue/clientSecret/password/token/secret）用库中真实值还原 */
    private void restoreMaskedAuth(com.fasterxml.jackson.databind.JsonNode reqDef, com.fasterxml.jackson.databind.JsonNode existDef) {
        com.fasterxml.jackson.databind.JsonNode reqAuth = reqDef.get("auth");
        com.fasterxml.jackson.databind.JsonNode existAuth = existDef.get("auth");
        if (!(reqAuth instanceof com.fasterxml.jackson.databind.node.ObjectNode reqAuthNode)
                || !(existAuth instanceof com.fasterxml.jackson.databind.node.ObjectNode existAuthNode)) {
            return;
        }
        reqAuthNode.fieldNames().forEachRemaining(name -> {
            if (MASK.equals(reqAuthNode.get(name).asText()) && existAuthNode.has(name)) {
                reqAuthNode.set(name, existAuthNode.get(name));
            }
        });
    }

    /**
     * 删除数据源（检查数据集引用）
     *
     * @param id 数据源 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, String operatorId, String operatorName) {
        log.info("删除数据源, id={}, operator={}", id, operatorName);
        DwDatasource entity = datasourceMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException("数据源不存在");
        }
        // 【等保2.0 SEC-005c】归属校验：创建者本人 或 权限快照含管理权限码方可删除
        //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB（升级为 Redis 权限快照校验，替代纯姓名比对）
        accessGuard.assureWriteAccess(entity.getCreateBy(), operatorId, operatorName);

        // 检查是否有数据集引用此数据源，被引用时禁止删除并列出关联数据集清单
        //@AI-GEN:2026-10-16 [MOD] by [GLM] ZR（原仅返回数量，现列出名单）
        List<String> refNames = datasetTableMapper.selectNamesByDatasourceId(id);
        if (refNames != null && !refNames.isEmpty()) {
            String shown = String.join("、", refNames.subList(0, Math.min(5, refNames.size())));
            if (refNames.size() > 5) {
                shown += " 等 " + refNames.size() + " 个";
            }
            throw new BusinessException("该数据源被以下数据集引用，无法删除：" + shown + "。请先处理依赖关系。");
        }

        datasourceMapper.deleteById(id);

        // 回收 SSH 隧道（如有） //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
        sshTunnelManager.closeByKey(entity.getConfiguration(), defaultPortOf(entity.getType()));

        // 关闭各类型连接池
        String type = entity.getType();
        if (TYPE_MYSQL.equals(type)) {
            providerFactory.getMysqlProvider().removePool(id);
        } else if (TYPE_POSTGRESQL.equals(type) || TYPE_OPENGAUSS.equals(type)) {
            providerFactory.getPostgreSQLProvider().removePool(id);
        } else if (TYPE_DORIS.equals(type)) {
            providerFactory.getDorisProvider().removePool(id);
        }
    }

    /**
     * 测试数据源连接（支持新建和编辑模式）
     *
     * @param request 测试请求
     * @return 连接测试结果
     */
    @Override
    public CheckResult validate(DatasourceRequest request) {
        log.info("测试数据源连接: type={}, id={}", request.getType(), request.getId());

        // 编辑模式：还原脱敏字段
        String config = request.getConfiguration();
        if (request.getId() != null) {
            DwDatasource existing = datasourceMapper.selectById(request.getId());
            if (existing != null) {
                config = mergeMaskedConfiguration(existing.getConfiguration(), config, request.getType());
            }
        }

        BiProvider provider = providerFactory.getProvider(request.getType());
        return provider.checkStatus(config);
    }

    /**
     * 测试已保存数据源的连接并更新状态
     *
     * @param id 数据源 ID
     * @return 连接测试结果
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CheckResult validateById(Long id) {
        log.info("测试已保存数据源连接, id={}", id);
        DwDatasource entity = datasourceMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException("数据源不存在");
        }
        BiProvider provider = providerFactory.getProvider(entity.getType());
        CheckResult result = provider.checkStatus(entity.getConfiguration());

        // 更新状态
        entity.setStatus(result.isSuccess() ? STATUS_SUCCESS : STATUS_ERROR);
        entity.setVersion(result.getVersion());
        entity.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        datasourceMapper.updateById(entity);

        return result;
    }

    /**
     * 获取数据源下的表列表
     *
     * @param id 数据源 ID
     * @return 表列表
     */
    @Override
    public List<TableInfo> getTables(Long id) {
        log.info("获取数据源表列表, id={}", id);
        DwDatasource entity = datasourceMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException("数据源不存在");
        }
        BiProvider provider = providerFactory.getProvider(entity.getType());
        return provider.getTables(entity.getConfiguration());
    }

    /**
     * 获取表字段列表
     *
     * @param id        数据源 ID
     * @param tableName 表名
     * @return 字段列表
     */
    @Override
    public List<FieldInfo> getTableFields(Long id, String tableName) {
        log.info("获取表字段列表, datasourceId={}, table={}", id, tableName);
        DwDatasource entity = datasourceMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException("数据源不存在");
        }
        BiProvider provider = providerFactory.getProvider(entity.getType());
        return provider.getTableFields(entity.getConfiguration(), tableName);
    }

    /**
     * 复制数据源：复制配置与状态，生成唯一"-副本"名称，返回新数据源 ID。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    public Long copy(Long id, String operatorName) {
        DwDatasource source = datasourceMapper.selectById(id);
        if (source == null) {
            throw new BusinessException("数据源不存在");
        }

        // 生成同类型下唯一的副本名
        String baseName = source.getName() + "-副本";
        String newName = baseName;
        int seq = 2;
        while (datasourceMapper.selectByNameAndType(newName, source.getType()) != null) {
            newName = baseName + seq;
            seq++;
        }

        DwDatasource entity = new DwDatasource();
        entity.setId(IdUtil.nextId());
        entity.setName(newName);
        entity.setDescription(source.getDescription());
        entity.setType(source.getType());
        entity.setConfiguration(source.getConfiguration());
        entity.setStatus(source.getStatus());
        entity.setVersion(source.getVersion());
        // 【等保2.0 SEC-005】副本记录复制人（原固定 system），归属链路与新增一致
        entity.setCreateBy(operatorName == null || operatorName.isBlank() ? "system" : operatorName);
        entity.setCreateTime(LocalDateTime.now(TimeZones.CN));
        entity.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        datasourceMapper.insert(entity);

        // MySQL 成功数据源同步复制连接池
        if (TYPE_MYSQL.equals(source.getType()) && STATUS_SUCCESS.equals(source.getStatus())) {
            try {
                providerFactory.getMysqlProvider().getOrCreatePool(entity.getId(), entity.getConfiguration());
            } catch (Exception e) {
                log.warn("复制数据源创建连接池失败(非致命): {}", e.getMessage());
            }
        }

        log.info("复制数据源完成: {} -> {}, newId={}", source.getName(), newName, entity.getId());
        return entity.getId();
    }

    /**
     * 校验名称唯一性
     */
    private void checkNameUnique(String name, String type, Long excludeId) {
        DwDatasource existing = datasourceMapper.selectByNameAndType(name, type);
        if (existing != null && (excludeId == null || !existing.getId().equals(excludeId))) {
            throw new BusinessException("同类型下数据源名称已存在: " + name);
        }
    }

    /** 数据源详情：元信息 + 引用数据集清单（不回传敏感配置） //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR */
    @Override
    public java.util.Map<String, Object> getDetail(Long id) {
        DwDatasource ds = datasourceMapper.selectById(id);
        if (ds == null) {
            throw new BusinessException("数据源不存在");
        }
        java.util.Map<String, Object> info = new java.util.LinkedHashMap<>();
        info.put("id", String.valueOf(ds.getId()));
        info.put("name", ds.getName());
        info.put("type", ds.getType());
        info.put("description", ds.getDescription());
        info.put("status", ds.getStatus());
        info.put("createTime", ds.getCreateTime() == null ? null
                : ds.getCreateTime().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        info.put("datasets", datasetTableMapper.selectRefDatasetInfos(id));
        return info;
    }
}
