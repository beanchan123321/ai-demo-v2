//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A6/A7：webhook 测试补连接/读超时（5s/10s）；
// 手工 JSON mapper 收敛到 JsonMapperFactory（含 testWebhook 内联 new ObjectMapper 复用 CONFIG_MAPPER）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar 整改：S8688 .now() 显式 TimeZones.CN；S1192 system/10000 常量化；
// S3776/S1141 testEmail 拆分发送/接收与重连方法；S9358 收件人键改 getOrDefault（取值语义不变）
//@AI-GEN:2026-11-29 [MOD] by [GLM] CHB ADV-152 Sonar 存量修复（CRITICAL S126/S121 收件地址分支重写、S1200 拆 SmtpEmailTester、
// S1142/S1774/S109/S4248/S1166/S1213/S103；行为保持重构）
package com.aidemo.api.monitor.service.impl;

import com.aidemo.api.monitor.config.ChannelConfigCipher;
import com.aidemo.api.monitor.dto.ChannelConfigDTO;
import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.api.monitor.mapper.NotificationChannelMapper;
import com.aidemo.api.monitor.service.NotificationChannelService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.http.RestClients;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.JsonMapperFactory;
import com.aidemo.common.util.TimeZones;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import com.aidemo.common.util.SqlLikeEscape;

/**
 * 通知渠道服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationChannelServiceImpl implements NotificationChannelService {

    /** 审计默认操作人（S1192 常量化） */
    private static final String OPERATOR_SYSTEM = "system";

    /** 分页缺省值 */
    private static final int DEFAULT_PAGE_NUM = 1;
    private static final int DEFAULT_PAGE_SIZE = 10;
    /** 渠道启停/优先级缺省值 */
    private static final Integer DEFAULT_ENABLED = 0;
    private static final Integer DEFAULT_PRIORITY = 0;
    /** Webhook 测试连接/读超时（秒） */
    private static final long WEBHOOK_CONNECT_TIMEOUT_SECONDS = 5;
    private static final long WEBHOOK_READ_TIMEOUT_SECONDS = 10;
    /** 前端脱敏掩码特征（连续星号） */
    private static final Pattern MASK_PATTERN = Pattern.compile("\\*+");

    /** 渠道配置中的敏感字段：前端只会拿到掩码，回存时必须沿用库中真实值 */
    //@AI-GEN:2026-10-22 [MOD] by CHB 字段清单统一由 ChannelConfigCipher 维护，避免两处不一致
    private static final List<String> SECRET_KEYS = ChannelConfigCipher.SECRET_KEYS;
    //@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：收敛到 common JsonMapperFactory 统一基线
    private static final ObjectMapper CONFIG_MAPPER = JsonMapperFactory.create();

    private final NotificationChannelMapper notificationChannelMapper;
    private final ChannelConfigCipher configCipher;
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB（系统消息渠道连接测试用）
    private final com.aidemo.api.monitor.service.SysMessageSender sysMessageSender;

    /** 整型缺省值：null 取 fallback，其余原样（原三元逻辑抽取，行为一致） */
    private static Integer intOr(Integer value, Integer fallback) {
        if (value == null) {
            return fallback;
        }
        return value;
    }

    @Override
    public PageResult<NotificationChannel> page(ChannelConfigDTO request) {
        log.debug("[page] 分页查询通知渠道：pageNum={}, pageSize={}",
                request.getPageNum(), request.getPageSize());

        int pageNum = intOr(request.getPageNum(), DEFAULT_PAGE_NUM);
        int pageSize = intOr(request.getPageSize(), DEFAULT_PAGE_SIZE);
        int offset = (pageNum - 1) * pageSize;

        //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        String escName = SqlLikeEscape.escape(request.getName());
        Integer total = notificationChannelMapper.selectCount(escName, request.getType(), request.getChannelRole());
        List<NotificationChannel> list = notificationChannelMapper.selectPage(
                escName, request.getType(), request.getChannelRole(), offset, pageSize);

        // 凭据字段从不明文出接口：返回副本并打码，避免污染 MyBatis 二级缓存里的实体
        //@AI-GEN:2026-10-22 [MOD] by CHB
        List<NotificationChannel> masked = list.stream().map(this::toMasked).toList();
        return PageResult.of(masked, (long) total, pageNum, pageSize);
    }

    @Override
    public NotificationChannel getById(Long id) {
        log.debug("[getById] 查询通知渠道详情，id={}", id);

        NotificationChannel channel = notificationChannelMapper.selectById(id);
        if (channel == null) {
            throw new BusinessException("通知渠道不存在");
        }

        //@AI-GEN:2026-10-22 [MOD] by CHB 对外只返回掩码
        return toMasked(channel);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(ChannelConfigDTO request) {
        log.info("[create] 创建通知渠道，name={}, type={}",
                request.getName(), request.getType());

        // 检查名称唯一性
        NotificationChannel existing = findByName(request.getName());
        if (existing != null) {
            throw new BusinessException("渠道名称已存在");
        }

        NotificationChannel channel = new NotificationChannel();
        channel.setName(request.getName());
        channel.setType(request.getType());
        //@AI-GEN:2026-10-22 [MOD] by CHB 凭据字段加密后再落库
        channel.setConfig(configCipher.encryptConfig(request.getConfig()));
        channel.setEnabled(intOr(request.getEnabled(), DEFAULT_ENABLED));
        channel.setPriority(intOr(request.getPriority(), DEFAULT_PRIORITY));
        channel.setCreateBy(OPERATOR_SYSTEM);
        channel.setUpdateBy(OPERATOR_SYSTEM);

        notificationChannelMapper.insert(channel);

        log.info("[create] 创建成功，channelId={}", channel.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, ChannelConfigDTO request) {
        log.info("[update] 更新通知渠道，id={}, name={}", id, request.getName());

        NotificationChannel existing = notificationChannelMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException("通知渠道不存在");
        }

        // 如果名称被修改，检查是否与其他渠道冲突
        if (!existing.getName().equals(request.getName())) {
            NotificationChannel duplicated = findByName(request.getName());
            if (duplicated != null && !duplicated.getId().equals(id)) {
                throw new BusinessException("渠道名称已存在");
            }
        }

        NotificationChannel channel = new NotificationChannel();
        channel.setId(id);
        channel.setName(request.getName());
        channel.setType(request.getType());
        // 前端编辑回存时可能带上脱敏掩码（******），必须用库中真实值替换，否则授权码被覆盖，
        // 之后所有告警邮件都会"认证失败"且毫无提示。
        //@AI-GEN:2026-10-22 [NEW] by CHB
        String merged = mergeMaskedSecrets(request.getConfig(), existing.getConfig());
        //@AI-GEN:2026-10-22 [MOD] by CHB 明文凭据统一加密后落库（已是密文的字段自动跳过）
        channel.setConfig(configCipher.encryptConfig(merged));
        channel.setEnabled(intOr(request.getEnabled(), DEFAULT_ENABLED));
        channel.setPriority(intOr(request.getPriority(), DEFAULT_PRIORITY));
        channel.setUpdateBy(OPERATOR_SYSTEM);

        int rows = notificationChannelMapper.update(channel);
        if (rows == 0) {
            throw new BusinessException("更新失败，记录可能已被删除");
        }

        log.info("[update] 更新成功，id={}", id);
    }

    /**
     * 生成对外展示用的副本：凭据字段替换为掩码，其余字段保持原样
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    private NotificationChannel toMasked(NotificationChannel source) {
        if (source == null) {
            return null;
        }
        NotificationChannel copy = new NotificationChannel();
        copy.setId(source.getId());
        copy.setName(source.getName());
        copy.setType(source.getType());
        copy.setConfig(configCipher.maskConfig(source.getConfig()));
        copy.setTestStatus(source.getTestStatus());
        copy.setTestErrorMessage(source.getTestErrorMessage());
        copy.setLastTestTime(source.getLastTestTime());
        copy.setEnabled(source.getEnabled());
        copy.setPriority(source.getPriority());
        copy.setCreateBy(source.getCreateBy());
        copy.setUpdateBy(source.getUpdateBy());
        copy.setCreateTime(source.getCreateTime());
        copy.setUpdateTime(source.getUpdateTime());
        return copy;
    }

    /**
     * 合并脱敏字段：入参中为空或纯掩码（******）的敏感字段，用库中现有值覆盖回去
     */
    //@AI-GEN:2026-10-22 [NEW] by CHB
    @SuppressWarnings("unchecked")
    private String mergeMaskedSecrets(String incomingConfig, String currentConfig) {
        if (incomingConfig == null || incomingConfig.isBlank()) {
            return currentConfig;
        }
        try {
            Map<String, Object> incoming = CONFIG_MAPPER.readValue(incomingConfig, Map.class);
            Map<String, Object> current = new HashMap<>();
            if (currentConfig != null && !currentConfig.isBlank()) {
                current = CONFIG_MAPPER.readValue(currentConfig, Map.class);
            }
            for (String key : SECRET_KEYS) {
                Object value = incoming.get(key);
                boolean masked = value == null || String.valueOf(value).isBlank()
                        || MASK_PATTERN.matcher(String.valueOf(value).trim()).matches();
                if (masked && current.get(key) != null) {
                    incoming.put(key, current.get(key));
                    log.info("[mergeMaskedSecrets] 字段 {} 收到掩码，已沿用库中原值", key);
                }
            }
            return CONFIG_MAPPER.writeValueAsString(incoming);
        } catch (Exception e) {
            log.warn("[mergeMaskedSecrets] 渠道配置解析失败，按原值保存：{}", e.getMessage());
            return incomingConfig;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        log.info("[delete] 删除通知渠道，id={}", id);

        NotificationChannel channel = notificationChannelMapper.selectById(id);
        if (channel == null) {
            throw new BusinessException("通知渠道不存在");
        }

        int rows = notificationChannelMapper.delete(id);
        if (rows == 0) {
            throw new BusinessException("删除失败，记录可能已被删除");
        }

        log.info("[delete] 删除成功，id={}", id);
    }

    @Override
    public String testConnection(Long id) {
        log.info("[testConnection] 测试通道连接，id={}", id);

        NotificationChannel channel = notificationChannelMapper.selectById(id);
        if (channel == null) {
            throw new BusinessException("通知渠道不存在");
        }

        try {
            //@AI-GEN:2026-10-22 [MOD] by CHB 测试连接使用解密后的真实凭据；实体里的 config 保持密文，update 时原样写回
            String result = doTestConnection(channel, configCipher.decryptConfig(channel.getConfig()));
            channel.setTestStatus("success");
            channel.setTestErrorMessage(null);
            channel.setLastTestTime(LocalDateTime.now(TimeZones.CN));
            notificationChannelMapper.update(channel);

            log.info("[testConnection] 测试成功，id={} - {}", id, result);
            return "连接成功：" + result;

        } catch (Exception e) {
            channel.setTestStatus("error");
            channel.setTestErrorMessage(e.getMessage());
            channel.setLastTestTime(LocalDateTime.now(TimeZones.CN));
            notificationChannelMapper.update(channel);

            //@AI-GEN:2026-10-22 [MOD] by CHB 认证/配置类失败属业务结果，按日志规约用 WARN，只有非业务异常才 ERROR 带堆栈
            if (e instanceof BusinessException) {
                log.warn("[testConnection] 测试失败，id={}: {}", id, e.getMessage());
            } else {
                log.error("[testConnection] 测试异常，id={}", id, e);
            }
            return "测试失败：" + e.getMessage();
        }
    }

    /**
     * 启用/禁用渠道
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void toggle(Long id, Integer enabled) {
        log.info("[toggle] 启停通知渠道，id={}, enabled={}", id, enabled);

        NotificationChannel existing = notificationChannelMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException("通知渠道不存在");
        }
        if (enabled == null || (enabled != 0 && enabled != 1)) {
            throw new BusinessException("enabled 参数仅允许 0 或 1");
        }

        int rows = notificationChannelMapper.toggleEnabled(id, enabled);
        if (rows == 0) {
            throw new BusinessException("操作失败，记录可能已被删除");
        }

        log.info("[toggle] 操作成功，id={}, enabled={}", id, enabled);
    }

    /**
     * 执行实际连接测试（真实连通性校验）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（此前的 testXxx 全是直接返回"连接正常"的假实现）
    protected String doTestConnection(NotificationChannel channel, String decryptedConfig) {
        String type = channel.getType();
        String result;
        if ("DINGTALK".equals(type)) {
            result = testWebhook(decryptedConfig, "钉钉");
        } else if ("WECHAT".equals(type)) {
            result = testWebhook(decryptedConfig, "企业微信");
        } else if ("SMS".equals(type)) {
            result = testSMS(decryptedConfig);
        } else if ("EMAIL".equals(type)) {
            result = testEmail(decryptedConfig);
        } else if ("SYSTEM_MESSAGE".equals(type)) {
            //（系统消息渠道：校验接收人配置能否解析出目标用户）
            //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
            result = testSystemMessage(decryptedConfig);
        } else {
            throw new BusinessException("不支持的渠道类型：" + type);
        }
        return result;
    }

    /**
     * 系统消息渠道连接测试：解析接收人配置，能解析出目标用户即视为配置有效
     */
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    private String testSystemMessage(String config) {
        try {
            com.aidemo.api.monitor.service.SysMessageSender.TargetUsers targets =
                    sysMessageSender.resolveTargets(config);
            if (targets.isEmpty()) {
                throw new BusinessException("未配置有效接收人：请选择至少一名接收用户");
            }
            return "配置正常：接收人 " + targets.userIds().size() + " 人（"
                    + String.join("、", targets.usernames()) + "）";
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[testSystemMessage] 系统消息渠道配置解析失败: {}", e.getMessage(), e);
            throw new BusinessException("系统消息渠道配置解析失败：" + e.getMessage());
        }
    }

    /**
     * 钉钉/企微 Webhook 真实测试：发送一条测试消息
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String testWebhook(String config, String channelName) {
        try {
            Map<String, Object> cfg = CONFIG_MAPPER.readValue(config, HashMap.class);
            String webhookUrl = String.valueOf(cfg.get("webhookUrl"));
            if (webhookUrl == null || webhookUrl.isBlank() || !webhookUrl.startsWith("http")) {
                throw new BusinessException("webhookUrl 未配置或格式不正确");
            }
            Map<String, Object> body = Map.of(
                    "msgtype", "text",
                    "text", Map.of("content", "【AI Demo】通知渠道连接测试 " + LocalDateTime.now(TimeZones.CN)));
            //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB 架构债 A6：webhook 测试原 RestClient.create() 零超时，钉钉/企微假死会挂死调用线程，补显式连接/读超时
            Map<String, Object> resp = RestClients
                    .builder(Duration.ofSeconds(WEBHOOK_CONNECT_TIMEOUT_SECONDS),
                            Duration.ofSeconds(WEBHOOK_READ_TIMEOUT_SECONDS)).build().post()
                    .uri(webhookUrl)
                    .headers(h -> h.set("Content-Type", "application/json"))
                    .body(body)
                    .retrieve()
                    .body(Map.class);
            // 钉钉/企微均返回 errcode=0 表示成功
            if (resp != null && Integer.valueOf(0).equals(((Number) resp.getOrDefault("errcode", -1)).intValue())) {
                return channelName + " Webhook 测试消息发送成功";
            }
            throw new BusinessException(channelName + " 返回错误：" + resp);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[testWebhook] {} Webhook 调用失败: {}", channelName, e.getMessage(), e);
            throw new BusinessException(channelName + " Webhook 调用失败：" + e.getMessage());
        }
    }

    /**
     * 阿里云 SMS 配置完整性校验（未接入 SDK，仅校验必填项）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String testSMS(String config) {
        try {
            Map<String, Object> cfg = new ObjectMapper().readValue(config, HashMap.class);
            List<String> missing = new java.util.ArrayList<>();
            for (String key : List.of("phoneNumber", "accessKeyId", "accessKeySecret", "signName", "templateCode")) {
                Object value = cfg.get(key);
                if (value == null || String.valueOf(value).isBlank()) {
                    missing.add(key);
                }
            }
            if (!missing.isEmpty()) {
                throw new BusinessException("短信配置缺少必填项：" + String.join(", ", missing));
            }
            return "短信配置完整性校验通过（未接入短信 SDK，未实际发送）";
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[testSMS] 短信配置解析失败: {}", e.getMessage(), e);
            throw new BusinessException("短信配置解析失败：" + e.getMessage());
        }
    }

    /**
     * 邮箱渠道真实测试：SEND 角色 SMTP 真连接；RECEIVE 角色校验收件地址格式
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776/S1141：SEND/RECEIVE 分支拆分，SMTP 连接重试提取（判定顺序与提示文案不变）
    //@AI-GEN:2026-11-29 [MOD] by [GLM] CHB ADV-152：SMTP 实现下沉 SmtpEmailTester（S1200 拆分）
    private String testEmail(String config) {
        try {
            Map<String, Object> cfg = new ObjectMapper().readValue(config, HashMap.class);
            String result;
            if (SmtpEmailTester.isSendRole(cfg)) {
                result = SmtpEmailTester.testEmailSend(cfg);
            } else {
                result = SmtpEmailTester.testEmailReceive(cfg);
            }
            return result;
        } catch (BusinessException e) {
            throw e;
        } catch (jakarta.mail.MessagingException e) {
            //@AI-GEN:2026-10-22 [MOD] by [GLM] CHB - 连接/协议类异常单独提示，与认证失败区分开
            throw new BusinessException("邮箱渠道测试失败：" + e.getMessage()
                    + "（SMTP 连接异常，请检查 smtpHost/smtpPort 是否可达）");
        } catch (Exception e) {
            log.warn("[testEmail] 邮箱渠道测试失败: {}", e.getMessage(), e);
            throw new BusinessException("邮箱渠道测试失败：" + e.getMessage());
        }
    }

    private NotificationChannel findByName(String name) {
        // COD-SQL-04：按名查重同样走 LIKE，预转义保字面语义
        List<NotificationChannel> list = notificationChannelMapper.selectPage(
                SqlLikeEscape.escape(name), null, null, 0, 1);
        NotificationChannel first;
        if (list.isEmpty()) {
            first = null;
        } else {
            first = list.get(0);
        }
        return first;
    }
}