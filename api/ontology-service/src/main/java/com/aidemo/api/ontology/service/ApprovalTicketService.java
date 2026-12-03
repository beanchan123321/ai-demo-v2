package com.aidemo.api.ontology.service;

import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 高危本体动作服务端一次性审批票据服务（防抓包/AI 自声明 approved=true 绕过与重放）。
 */
@Slf4j
@Service
public class ApprovalTicketService {

    private static final String KEY_PREFIX = "ont:action:approval:";
    private static final Duration TICKET_TTL = Duration.ofMinutes(15);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper canonicalMapper;
    private final Map<String, TicketRecord> localStore = new ConcurrentHashMap<>();

    public record TicketRecord(
            String ticketId,
            long tenantId,
            String actionCode,
            long requesterUserId,
            String paramsHash,
            String status,
            Long approverUserId,
            long expiresAtEpochMs
    ) {}

    @Autowired
    public ApprovalTicketService(@Autowired(required = false) StringRedisTemplate redisTemplate,
                                 ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.canonicalMapper = objectMapper.copy().configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
    }

    /** 创建待审批票据，绑定 tenantId、actionCode、发起人 userId 与请求参数 SHA-256 摘要 */
    public TicketRecord createPendingTicket(long tenantId, String actionCode, long requesterUserId, Map<String, Object> mappedParams) {
        String ticketId = UUID.randomUUID().toString().replace("-", "");
        String paramsHash = hashParams(mappedParams);
        TicketRecord ticket = new TicketRecord(
                ticketId,
                tenantId,
                actionCode,
                requesterUserId,
                paramsHash,
                "PENDING",
                null,
                System.currentTimeMillis() + TICKET_TTL.toMillis());
        saveRecord(ticket);
        return ticket;
    }

    /** 审批通过票据（仅允许对同租户的 PENDING 票据批准） */
    public TicketRecord approveTicket(long tenantId, String ticketId, long approverUserId) {
        TicketRecord ticket = loadRecord(ticketId);
        if (ticket == null || ticket.expiresAtEpochMs() < System.currentTimeMillis()) {
            deleteRecord(ticketId);
            throw new BusinessException(404, "审批票据不存在或已过期");
        }
        if (ticket.tenantId() != tenantId) {
            throw new BusinessException(403, "跨租户审批票据越权拒绝");
        }
        if (!"PENDING".equals(ticket.status())) {
            throw new BusinessException(400, "审批票据状态不可批准: " + ticket.status());
        }
        TicketRecord approved = new TicketRecord(
                ticket.ticketId(),
                ticket.tenantId(),
                ticket.actionCode(),
                ticket.requesterUserId(),
                ticket.paramsHash(),
                "APPROVED",
                approverUserId,
                ticket.expiresAtEpochMs());
        saveRecord(approved);
        return approved;
    }

    /** 校验并一次性核销已批准票据（防重放与参数篡改） */
    public void verifyAndConsume(long tenantId, String ticketId, String actionCode, long requesterUserId, Map<String, Object> mappedParams) {
        if (ticketId == null || ticketId.isBlank()) {
            throw new BusinessException(403, "缺少有效审批票据");
        }
        TicketRecord ticket = loadRecord(ticketId.trim());
        if (ticket == null || ticket.expiresAtEpochMs() < System.currentTimeMillis()) {
            deleteRecord(ticketId.trim());
            throw new BusinessException(403, "审批票据不存在或已过期");
        }
        if (ticket.tenantId() != tenantId
                || !ticket.actionCode().equals(actionCode)
                || ticket.requesterUserId() != requesterUserId) {
            throw new BusinessException(403, "审批票据与当前租户/动作/发起人不匹配");
        }
        if (!"APPROVED".equals(ticket.status())) {
            throw new BusinessException(403, "审批票据尚未批准: " + ticket.status());
        }
        String currentHash = hashParams(mappedParams);
        if (!MessageDigest.isEqual(
                ticket.paramsHash().getBytes(StandardCharsets.UTF_8),
                currentHash.getBytes(StandardCharsets.UTF_8))) {
            throw new BusinessException(403, "请求参数与审批票据摘要不一致，已拦截");
        }
        // 立即核销，防止重放
        deleteRecord(ticket.ticketId());
    }

    String hashParams(Map<String, Object> params) {
        try {
            Map<String, Object> sorted = params == null ? Map.of() : new TreeMap<>(params);
            String json = canonicalMapper.writeValueAsString(sorted);
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (JsonProcessingException | java.security.NoSuchAlgorithmException e) {
            throw new BusinessException(500, "计算审批参数摘要失败");
        }
    }

    private void saveRecord(TicketRecord ticket) {
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set(
                        KEY_PREFIX + ticket.ticketId(),
                        canonicalMapper.writeValueAsString(ticket),
                        TICKET_TTL);
                return;
            } catch (Exception e) {
                log.warn("写入 Redis 审批票据失败，回退本地存储: {}", e.getMessage());
            }
        }
        localStore.put(ticket.ticketId(), ticket);
    }

    private TicketRecord loadRecord(String ticketId) {
        if (redisTemplate != null) {
            try {
                String raw = redisTemplate.opsForValue().get(KEY_PREFIX + ticketId);
                if (raw != null && !raw.isBlank()) {
                    return canonicalMapper.readValue(raw, TicketRecord.class);
                }
            } catch (Exception e) {
                log.warn("读取 Redis 审批票据失败: {}", e.getMessage());
            }
        }
        return localStore.get(ticketId);
    }

    private void deleteRecord(String ticketId) {
        if (redisTemplate != null) {
            try {
                redisTemplate.delete(KEY_PREFIX + ticketId);
            } catch (Exception e) {
                log.warn("核销 Redis 审批票据失败: {}", e.getMessage());
            }
        }
        localStore.remove(ticketId);
    }
}
