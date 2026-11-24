//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar 整改：S8688 .now() 显式 TimeZones.CN；S1192 SYSTEM/DATASET/system 常量化；S3776 create/update 共用字段映射提取；S1068 删未用 monitorLogMapper；S5411 toggleEnabled 判空解包
package com.aidemo.api.monitor.service.impl;

import com.aidemo.api.monitor.dto.MonitorRuleRequest;
import com.aidemo.api.monitor.dto.MonitorRuleVO;
import com.aidemo.api.monitor.entity.MonitorRule;
import com.aidemo.api.monitor.mapper.MonitorRuleMapper;
import com.aidemo.api.monitor.service.MonitorRuleService;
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

/**
 * 监控规则服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MonitorRuleServiceImpl implements MonitorRuleService {

    /** 告警类型标识（S1192 常量化） */
    private static final String ALERT_TYPE_SYSTEM = "SYSTEM";
    private static final String ALERT_TYPE_DATASET = "DATASET";

    /** 审计默认操作人（S1192 常量化） */
    private static final String OPERATOR_SYSTEM = "system";
    
    private final MonitorRuleMapper monitorRuleMapper;
    
    @Override
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（keyword/alertType 查询条件透传）
    public PageResult<MonitorRule> page(MonitorRuleRequest request) {
        log.debug("[page] 分页查询监控规则：keyword={}, alertType={}, pageNum={}, pageSize={}",
                request.getKeyword(), request.getAlertType(), request.getPageNum(), request.getPageSize());

        // 获取总数
        //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        String escName = SqlLikeEscape.escape(request.getName());
        String escKeyword = SqlLikeEscape.escape(request.getKeyword());
        Integer total = monitorRuleMapper.selectCount(escName, escKeyword,
                request.getAlertType(), request.getEnabled());

        // 计算 offset 和 limit
        int pageNum = request.getPageNum() != null ? request.getPageNum() : 1;
        int pageSize = request.getPageSize() != null ? request.getPageSize() : 10;
        int offset = (pageNum - 1) * pageSize;
        int limit = pageSize;

        // 分页查询
        List<MonitorRule> list = monitorRuleMapper.selectPage(escName, escKeyword,
                request.getAlertType(), request.getEnabled(), offset, limit);

        return PageResult.of(list, (long) total, pageNum, pageSize);
    }
    
    @Override
    public MonitorRule getById(Long id) {
        log.debug("[getById] 查询监控规则详情，id={}", id);
        
        return monitorRuleMapper.selectById(id);
    }
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(MonitorRuleRequest request) {
        log.info("[create] 创建监控规则，name={}, cron={}, datasourceId={}", 
                request.getName(), request.getCronExpression(), request.getDatasourceId());
        
        // 检查名称唯一性
        MonitorRule existing = findByName(request.getName());
        if (existing != null && existing.getId() != null) {
            throw new BusinessException("规则名称已存在");
        }

        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（数据集类规则需要数据源与表名，系统类规则不需要）
        validateByAlertType(request);
        
        MonitorRule rule = new MonitorRule();
        rule.setId(IdUtil.nextId());
        rule.setName(request.getName());
        //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB（用户自建规则恒为非预置：编码/标志不允许由请求注入，
        // 否则可伪造系统预置规则抢占 rule_code 唯一键，破坏系统告警路由）
        rule.setRuleCode(null);
        rule.setSystemPreset(0);
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新字段映射）
        rule.setDescription(request.getDescription());
        applyRuleFields(rule, request);
        rule.setStatus(0); // 空闲状态
        rule.setErrorCount(0);
        rule.setCreateBy(OPERATOR_SYSTEM);
        rule.setUpdateBy(OPERATOR_SYSTEM);
        
        monitorRuleMapper.insert(rule);
        
        log.info("[create] 创建成功，ruleId={}", rule.getId());
    }
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, MonitorRuleRequest request) {
        log.info("[update] 更新监控规则，id={}, name={}", id, request.getName());
        
        MonitorRule existing = monitorRuleMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException("监控规则不存在");
        }

        //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB（系统预置规则守卫：类型不允许改动，
        // 数据集字段强制置空；等级/方式/位置/启用/渠道等配置字段正常开放修改）
        boolean preset = Integer.valueOf(1).equals(existing.getSystemPreset());
        if (preset) {
            if (request.getAlertType() != null && !ALERT_TYPE_SYSTEM.equalsIgnoreCase(request.getAlertType())) {
                throw new BusinessException("系统预置规则不允许修改告警类型");
            }
            request.setAlertType(ALERT_TYPE_SYSTEM);
            request.setDatasourceId(null);
            request.setDatasetId(null);
            request.setDatasetTableName(null);
        }

        // 如果名称被修改，检查是否与其他规则冲突
        if (!existing.getName().equals(request.getName())) {
            MonitorRule duplicated = findByName(request.getName());
            if (duplicated != null && !duplicated.getId().equals(id)) {
                throw new BusinessException("规则名称已存在");
            }
        }

        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（数据集类规则需要数据源与表名，系统类规则不需要）
        validateByAlertType(request);

        //@AI-GEN:2026-10-22 [NEW] by [Bolt]（绑定变更留痕：引用关系异常时可直接从日志回溯）
        if (!java.util.Objects.equals(existing.getDatasetId(), request.getDatasetId())) {
            log.info("[update] 数据集绑定变更, ruleId={}, {} -> {}, 名称: {} -> {}", id,
                    existing.getDatasetId(), request.getDatasetId(),
                    existing.getDatasetTableName(), request.getDatasetTableName());
        }

        MonitorRule rule = new MonitorRule();
        rule.setId(id);
        rule.setName(request.getName());
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新字段映射）
        rule.setDescription(request.getDescription());
        applyRuleFields(rule, request);
        rule.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        rule.setUpdateBy(OPERATOR_SYSTEM);
        
        int rows = monitorRuleMapper.update(rule);
        if (rows == 0) {
            throw new BusinessException("更新失败，记录可能已被删除");
        }
        
        log.info("[update] 更新成功，id={}", id);
    }
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        log.info("[delete] 删除监控规则，id={}", id);
        
        MonitorRule rule = monitorRuleMapper.selectById(id);
        if (rule == null) {
            throw new BusinessException("监控规则不存在");
        }

        //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB（系统预置规则不允许删除，只能停用）
        if (Integer.valueOf(1).equals(rule.getSystemPreset())) {
            throw new BusinessException("系统预置规则不允许删除，可通过停用关闭其告警");
        }

        int rows = monitorRuleMapper.delete(id);
        if (rows == 0) {
            throw new BusinessException("删除失败，记录可能已被删除");
        }
        
        log.info("[delete] 删除成功，id={}", id);
    }
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void toggleEnabled(Long id, Boolean enabled) {
        log.info("[toggleEnabled] 切换规则状态，id={}, enabled={}", id, enabled);
        
        MonitorRule rule = monitorRuleMapper.selectById(id);
        if (rule == null) {
            throw new BusinessException("监控规则不存在");
        }
        
        monitorRuleMapper.toggleEnabled(id, Boolean.TRUE.equals(enabled) ? 1 : 0);
        
        log.info("[toggleEnabled] 切换成功，id={}, enabled={}", id, enabled);
    }
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetNotificationCount(Long id) {
        if (monitorRuleMapper.selectById(id) == null) {
            throw new BusinessException("监控规则不存在");
        }
        monitorRuleMapper.resetNotificationCount(id);
    }

    /**
     * create/update 共用的规则字段映射（S3776 提取）：
     * 系统预置类规则强制不绑数据集（避免前端切类型残留值写回），
     * 其余字段缺省口径两处一致（等级默认 MEDIUM、通知次数默认 0、启用默认 0）。
     */
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776
    private void applyRuleFields(MonitorRule rule, MonitorRuleRequest request) {
        boolean systemRule = ALERT_TYPE_SYSTEM.equalsIgnoreCase(request.getAlertType());
        rule.setDatasourceId(systemRule ? null : request.getDatasourceId());
        rule.setDatasetId(systemRule ? null : request.getDatasetId());
        rule.setExecUserId(request.getExecUserId());
        rule.setDatasetTableName(systemRule ? null : request.getDatasetTableName());
        rule.setMetricFields(request.getMetricFields());
        rule.setAlertType(request.getAlertType() != null ? request.getAlertType() : ALERT_TYPE_DATASET);
        rule.setAlertMethods(request.getAlertMethods());
        rule.setAlertPosition(request.getAlertPosition());
        rule.setAlertLevel(request.getAlertLevel() != null ? request.getAlertLevel() : "MEDIUM");
        rule.setChannelIds(request.getChannelIds());
        rule.setNotificationLimit(request.getNotificationLimit() != null ? request.getNotificationLimit() : 0);
        rule.setNotificationCount(request.getNotificationCount() != null ? request.getNotificationCount() : 0);
        rule.setCronExpression(request.getCronExpression());
        rule.setEnabled(request.getEnabled() != null ? request.getEnabled() : 0);
    }

    /**
     * 按告警类型执行差异化校验：DATASET 需要数据源与表名，SYSTEM 不需要
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private void validateByAlertType(MonitorRuleRequest request) {
        String alertType = request.getAlertType() != null ? request.getAlertType() : ALERT_TYPE_DATASET;
        if (ALERT_TYPE_SYSTEM.equalsIgnoreCase(alertType)) {
            return;
        }
        //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB（Cron 必填从 DTO @NotBlank 移到此处：仅数据集类定时规则需要）
        if (request.getCronExpression() == null || request.getCronExpression().isBlank()) {
            throw new BusinessException("数据集类规则必须配置执行频率（Cron 表达式）");
        }
        //@AI-GEN:2026-10-22 [CHG] by [GLM] CHB（数据集类规则必须绑定数据集 ID，名称不能作为取数依据）
        if (request.getDatasetId() == null) {
            throw new BusinessException("数据集类规则必须选择数据集");
        }
        if (request.getDatasourceId() == null) {
            throw new BusinessException("数据集类规则必须选择数据源");
        }
        if (request.getDatasetTableName() == null || request.getDatasetTableName().isBlank()) {
            throw new BusinessException("数据集类规则必须填写数据集名称");
        }
    }

    /**
     * 根据名称查找规则（排除当前 ID）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（适配 selectPage 新签名）
    //@AI-GEN:2026-11-11 [FIX] by [GLM] ZR（问题56）改调 selectByName 精确匹配：
    //     原实现复用 selectPage 的 LIKE '%name%' 模糊匹配，"测试"会被"测试123"误挡成重名
    private MonitorRule findByName(String name) {
        return monitorRuleMapper.selectByName(name);
    }
}
