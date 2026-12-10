package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbAsyncTask;
import com.aidemo.api.kb.base.mapper.KbAsyncTaskMapper;
import com.aidemo.common.id.SnowflakeIdGenerator;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

import java.net.InetAddress;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 一次审批 + 快慢双通道异步编排分发器：
 * 事务内落库 kb_async_task（docId + docVersion 幂等键），afterCommit 后投递 RocketMQ；
 * 兼顾定时补偿扫描，保证进程重启或 MQ 短暂抖动不丢任务、指数退避重试。
 */
@Slf4j
@Service
public class KbDualLaneDispatcher {

    private static final int MAX_RETRIES = 5;
    private static final long FAST_LEASE_MINUTES = 3L;
    private static final long SLOW_LEASE_MINUTES = 10L;

    private final KbAsyncTaskMapper taskMapper;
    private final KbIngestionOrchestrator orchestrator;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;
    private final String workerInstanceId = resolveWorkerInstanceId();

    @Autowired(required = false)
    private RocketMQTemplate rocketMQTemplate;

    @Autowired(required = false)
    private WikiSynthesizerService wikiSynthesizerService;

    @Value("${kb.dual-lane.slow-max-concurrency:1}")
    private int slowMaxConcurrency;

    @Autowired(required = false)
    public void setMeterRegistry(MeterRegistry meterRegistry) {
        if (meterRegistry != null && taskMapper != null) {
            Gauge.builder("kb.async_task.dead.count", taskMapper, KbAsyncTaskMapper::countDeadTasks)
                    .register(meterRegistry);
        }
    }

    public KbDualLaneDispatcher(KbAsyncTaskMapper taskMapper,
                                KbIngestionOrchestrator orchestrator,
                                SnowflakeIdGenerator idGenerator,
                                ObjectMapper objectMapper) {
        this.taskMapper = taskMapper;
        this.orchestrator = orchestrator;
        this.idGenerator = idGenerator;
        this.objectMapper = objectMapper;
    }

    /** 在审批同一数据库事务内落盘快/慢通道 PENDING 任务（本地消息表，防事务提交后 MQ 丢失）。 */
    public void persistApprovedDocTasks(long tenantId, long docId, int docVersion) {
        upsertTask(tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_INGEST);
        upsertTask(tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_SLOW, KbDualLaneMessage.TYPE_DOC_INGEST);
    }

    /** 事务提交后仅投递 RocketMQ（优先复用事务内已落盘的任务 ID，缺失时兜底补录）。 */
    public void dispatchApprovedDocMqOnly(long tenantId, long docId, int docVersion, long operatorId) {
        KbAsyncTask fastTask = taskMapper.selectByIdemKey(
                tenantId, KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_INGEST, docId, docVersion, 0L);
        long fastId = fastTask != null ? fastTask.getId()
                : upsertTask(tenantId, docId, docVersion, 0L, KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_INGEST);
        KbAsyncTask slowTask = taskMapper.selectByIdemKey(
                tenantId, KbDualLaneMessage.LANE_SLOW, KbDualLaneMessage.TYPE_DOC_INGEST, docId, docVersion, 0L);
        long slowId = slowTask != null ? slowTask.getId()
                : upsertTask(tenantId, docId, docVersion, 0L, KbDualLaneMessage.LANE_SLOW, KbDualLaneMessage.TYPE_DOC_INGEST);

        KbDualLaneMessage fastMsg = new KbDualLaneMessage(fastId, tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_INGEST, operatorId);
        KbDualLaneMessage slowMsg = new KbDualLaneMessage(slowId, tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_SLOW, KbDualLaneMessage.TYPE_DOC_INGEST, operatorId);
        sendToMqOrLocal(KbDualLaneMessage.TOPIC_FAST, fastMsg);
        sendToMqOrLocal(KbDualLaneMessage.TOPIC_SLOW, slowMsg);
    }

    public void dispatchApprovedDoc(long tenantId, long docId, int docVersion, long operatorId) {
        long fastId = upsertTask(tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_INGEST);
        long slowId = upsertTask(tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_SLOW, KbDualLaneMessage.TYPE_DOC_INGEST);

        KbDualLaneMessage fastMsg = new KbDualLaneMessage(fastId, tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_INGEST, operatorId);
        KbDualLaneMessage slowMsg = new KbDualLaneMessage(slowId, tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_SLOW, KbDualLaneMessage.TYPE_DOC_INGEST, operatorId);

        runAfterCommit(() -> {
            sendToMqOrLocal(KbDualLaneMessage.TOPIC_FAST, fastMsg);
            sendToMqOrLocal(KbDualLaneMessage.TOPIC_SLOW, slowMsg);
        });
    }

    /** Step 5 安全重刷：仅投递快通道切片重建任务，严禁触发慢通道图谱与 Wiki LLM 合成。 */
    public void dispatchFastLaneOnly(long tenantId, long docId, int docVersion, long operatorId) {
        long fastId = upsertTask(tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_INGEST);
        KbDualLaneMessage fastMsg = new KbDualLaneMessage(fastId, tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_INGEST, operatorId);
        runAfterCommit(() -> sendToMqOrLocal(KbDualLaneMessage.TOPIC_FAST, fastMsg));
    }

    public void dispatchWikiRebuild(long tenantId, long wikiPageId, long operatorId) {
        long taskId = upsertTask(tenantId, 0L, 0, wikiPageId,
                KbDualLaneMessage.LANE_SLOW, KbDualLaneMessage.TYPE_WIKI_REBUILD);
        KbDualLaneMessage msg = new KbDualLaneMessage(taskId, tenantId, 0L, 0, wikiPageId,
                KbDualLaneMessage.LANE_SLOW, KbDualLaneMessage.TYPE_WIKI_REBUILD, operatorId);
        runAfterCommit(() -> sendToMqOrLocal(KbDualLaneMessage.TOPIC_SLOW, msg));
    }

    /** 软删/归档/过期/新版替换后立即投递高优外部索引清理任务（Milvus + ES + Neo4j）。 */
    public void dispatchDocCleanup(long tenantId, long docId, int docVersion, long operatorId) {
        long taskId = upsertTask(tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_CLEANUP);
        KbDualLaneMessage msg = new KbDualLaneMessage(taskId, tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_CLEANUP, operatorId);
        runAfterCommit(() -> sendToMqOrLocal(KbDualLaneMessage.TOPIC_FAST, msg));
    }

    /** 文档 ACL 范围变更后投递高优外部索引权限同步任务（仅更新 ACL 标量，不重算向量）。 */
    public void dispatchDocAclSync(long tenantId, long docId, int docVersion, long operatorId) {
        long taskId = upsertTask(tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_ACL_SYNC);
        KbDualLaneMessage msg = new KbDualLaneMessage(taskId, tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_ACL_SYNC, operatorId);
        runAfterCommit(() -> sendToMqOrLocal(KbDualLaneMessage.TOPIC_FAST, msg));
    }

    /** 统一快通道补偿入口：检测缺失或卡死的 kb_async_task 并补发/重置，避免并发重跑图谱与 Wiki。 */
    public void compensateFastDoc(long tenantId, long docId, int docVersion, long operatorId) {
        KbAsyncTask task = taskMapper.selectByIdemKey(
                tenantId, KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_INGEST, docId, docVersion, 0L);
        if (task == null) {
            log.info("补偿补发缺失的快慢双通道任务: tenantId={}, docId={}, v={}", tenantId, docId, docVersion);
            dispatchApprovedDoc(tenantId, docId, docVersion, operatorId);
            return;
        }
        int retryCount = task.getRetryCount() != null ? task.getRetryCount() : 0;
        if (retryCount >= MAX_RETRIES || "DEAD".equalsIgnoreCase(task.getStatus())) {
            log.error("[ALERT] 快通道任务重试已达上限({}次)，需人工介入: tenantId={}, docId={}, taskId={}",
                    MAX_RETRIES, tenantId, docId, task.getId());
            return;
        }
        if ("SUCCEEDED".equalsIgnoreCase(task.getStatus()) || "PENDING".equalsIgnoreCase(task.getStatus())) {
            return;
        }
        taskMapper.resetStaleToPending(task.getId());
        KbDualLaneMessage msg = new KbDualLaneMessage(task.getId(), tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_FAST, KbDualLaneMessage.TYPE_DOC_INGEST, operatorId);
        log.info("补偿重置卡死/失败快通道任务并投递: tenantId={}, docId={}, taskId={}, prevStatus={}",
                tenantId, docId, task.getId(), task.getStatus());
        sendToMqOrLocal(KbDualLaneMessage.TOPIC_FAST, msg);
    }

    public void retrySlowSemanticDoc(long tenantId, long docId, int docVersion, long operatorId) {
        long taskId = upsertTask(tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_SLOW, KbDualLaneMessage.TYPE_DOC_INGEST);
        KbDualLaneMessage msg = new KbDualLaneMessage(taskId, tenantId, docId, docVersion, 0L,
                KbDualLaneMessage.LANE_SLOW, KbDualLaneMessage.TYPE_DOC_INGEST, operatorId);
        sendToMqOrLocal(KbDualLaneMessage.TOPIC_SLOW, msg);
    }

    public void executeTask(KbDualLaneMessage msg) {
        if (msg == null) {
            return;
        }
        long leaseMinutes = KbDualLaneMessage.LANE_SLOW.equals(msg.lane()) ? SLOW_LEASE_MINUTES : FAST_LEASE_MINUTES;
        int claimed = taskMapper.casClaimRunning(
                msg.taskId(), workerInstanceId, LocalDateTime.now().plusMinutes(leaseMinutes));
        if (claimed == 0) {
            log.debug("幂等跳过已认领/已完成的异步任务: taskId={}, lane={}, type={}, docId={}, v={}",
                    msg.taskId(), msg.lane(), msg.taskType(), msg.docId(), msg.docVersion());
            return;
        }
        Integer expectedVersion = msg.docVersion() > 0 ? msg.docVersion() : null;
        try {
            if (KbDualLaneMessage.LANE_FAST.equals(msg.lane())
                    && KbDualLaneMessage.TYPE_DOC_INGEST.equals(msg.taskType())) {
                orchestrator.ingestFastIndex(msg.tenantId(), msg.docId(), msg.operatorId(), expectedVersion);
            } else if (KbDualLaneMessage.LANE_FAST.equals(msg.lane())
                    && KbDualLaneMessage.TYPE_DOC_CLEANUP.equals(msg.taskType())) {
                orchestrator.cleanupDocExternalIndexes(msg.tenantId(), msg.docId());
            } else if (KbDualLaneMessage.LANE_FAST.equals(msg.lane())
                    && KbDualLaneMessage.TYPE_DOC_ACL_SYNC.equals(msg.taskType())) {
                orchestrator.syncDocAcl(msg.tenantId(), msg.docId());
            } else if (KbDualLaneMessage.LANE_SLOW.equals(msg.lane())
                    && KbDualLaneMessage.TYPE_DOC_INGEST.equals(msg.taskType())) {
                orchestrator.ingestSlowSemantic(msg.tenantId(), msg.docId(), msg.operatorId(), expectedVersion);
            } else if (KbDualLaneMessage.LANE_SLOW.equals(msg.lane())
                    && KbDualLaneMessage.TYPE_WIKI_REBUILD.equals(msg.taskType())) {
                if (wikiSynthesizerService != null) {
                    wikiSynthesizerService.rebuildWikiFromActiveDocs(
                            msg.tenantId(), msg.wikiPageId(), msg.operatorId());
                }
            }
            taskMapper.markSucceeded(msg.taskId());
        } catch (RuntimeException ex) {
            KbAsyncTask cur = taskMapper.selectByIdemKey(msg.tenantId(), msg.lane(), msg.taskType(),
                    msg.docId(), msg.docVersion(), msg.wikiPageId());
            int retry = (cur != null && cur.getRetryCount() != null ? cur.getRetryCount() : 0) + 1;
            long delaySec = Math.min(900L, 30L * (1L << Math.min(retry - 1, 5)));
            String nextStatus = retry >= MAX_RETRIES ? "DEAD" : "FAILED";
            String err = ex.getMessage() != null && ex.getMessage().length() > 900
                    ? ex.getMessage().substring(0, 900) : ex.getMessage();
            taskMapper.markFailed(msg.taskId(), nextStatus, retry,
                    "DEAD".equals(nextStatus) ? null : LocalDateTime.now().plusSeconds(delaySec), err);
            if ("DEAD".equals(nextStatus)) {
                log.error("[DEAD_TASK] 异步任务重试耗尽进入死信: taskId={}, tenantId={}, docId={}, docVersion={}, lane={}, taskType={}, retry={}, err={}",
                        msg.taskId(), msg.tenantId(), msg.docId(), msg.docVersion(), msg.lane(), msg.taskType(), retry, err);
            } else {
                log.warn("异步任务执行失败（不回滚审批）: taskId={}, lane={}, retry={}, nextStatus={}, err={}",
                        msg.taskId(), msg.lane(), retry, nextStatus, err);
            }
        }
    }

    @Scheduled(fixedDelay = 30_000L)
    public void compensateDueTasks() {
        recoverExpiredLeases();
        List<KbAsyncTask> fastDue = taskMapper.selectDueTasks(KbDualLaneMessage.LANE_FAST, 20);
        dispatchFairly(fastDue, KbDualLaneMessage.LANE_FAST, 4, 5);
        int slowLimit = Math.max(1, Math.min(slowMaxConcurrency, 2));
        List<KbAsyncTask> slowDue = taskMapper.selectDueTasks(KbDualLaneMessage.LANE_SLOW, 10);
        dispatchFairly(slowDue, KbDualLaneMessage.LANE_SLOW, 2, slowLimit);
    }

    /** 回收租约已过期的僵尸 RUNNING 任务：未超重试上限标记 FAILED 立即重试，达上限标 DEAD 并告警。 */
    public int recoverExpiredLeases() {
        List<KbAsyncTask> expired = taskMapper.selectExpiredLeases(20);
        if (expired == null || expired.isEmpty()) {
            return 0;
        }
        int recovered = 0;
        for (KbAsyncTask task : expired) {
            int nextRetry = (task.getRetryCount() != null ? task.getRetryCount() : 0) + 1;
            if (nextRetry >= MAX_RETRIES) {
                String msg = "lease expired after " + nextRetry + " attempts (last lockedBy=" + task.getLockedBy() + ")";
                taskMapper.markFailed(task.getId(), "DEAD", nextRetry, null, msg);
                log.error("[DEAD_TASK] 租约超期重试耗尽进入死信: taskId={}, tenantId={}, docId={}, docVersion={}, lane={}, taskType={}, lockedBy={}",
                        task.getId(), task.getTenantId(), task.getDocId(), task.getDocVersion(),
                        task.getLane(), task.getTaskType(), task.getLockedBy());
            } else {
                String msg = "lease expired, scheduled for retry (lockedBy=" + task.getLockedBy() + ")";
                taskMapper.markFailed(task.getId(), "FAILED", nextRetry, LocalDateTime.now(), msg);
                log.warn("回收租约超时僵尸任务并安排重试: taskId={}, tenantId={}, docId={}, lane={}, retry={}/{}, lockedBy={}",
                        task.getId(), task.getTenantId(), task.getDocId(), task.getLane(),
                        nextRetry, MAX_RETRIES, task.getLockedBy());
            }
            recovered++;
        }
        return recovered;
    }

    public List<KbAsyncTask> listDeadTasks(long tenantId, int page, int size) {
        int safeSize = Math.max(1, Math.min(size, 100));
        int offset = Math.max(0, (Math.max(1, page) - 1) * safeSize);
        return taskMapper.selectDeadTasks(tenantId, offset, safeSize);
    }

    public long countDeadTasks(long tenantId) {
        return taskMapper.countDeadTasksByTenant(tenantId);
    }

    public boolean replayDeadTask(long tenantId, long taskId, long operatorId) {
        KbAsyncTask task = taskMapper.selectById(taskId);
        if (task == null || !Long.valueOf(tenantId).equals(task.getTenantId())
                || !"DEAD".equalsIgnoreCase(task.getStatus())) {
            return false;
        }
        int updated = taskMapper.replayDeadTask(tenantId, taskId);
        if (updated == 0) {
            return false;
        }
        String topic = KbDualLaneMessage.LANE_SLOW.equals(task.getLane())
                ? KbDualLaneMessage.TOPIC_SLOW : KbDualLaneMessage.TOPIC_FAST;
        KbDualLaneMessage msg = new KbDualLaneMessage(
                task.getId(), task.getTenantId(),
                task.getDocId() != null ? task.getDocId() : 0L,
                task.getDocVersion() != null ? task.getDocVersion() : 0,
                task.getWikiPageId() != null ? task.getWikiPageId() : 0L,
                task.getLane(), task.getTaskType(), operatorId);
        sendToMqOrLocal(topic, msg);
        log.info("人工重放死信任务成功: tenantId={}, taskId={}, lane={}, taskType={}, docId={}",
                tenantId, taskId, task.getLane(), task.getTaskType(), task.getDocId());
        return true;
    }

    public int replayDeadTasksBatch(long tenantId, List<Long> taskIds, long operatorId) {
        if (taskIds == null || taskIds.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (Long taskId : taskIds) {
            if (taskId != null && replayDeadTask(tenantId, taskId, operatorId)) {
                count++;
            }
        }
        return count;
    }

    private static String resolveWorkerInstanceId() {
        try {
            String host = InetAddress.getLocalHost().getHostName();
            return host + "-" + ProcessHandle.current().pid();
        } catch (Exception ex) {
            return "worker-" + ProcessHandle.current().pid();
        }
    }

    /** 多租户公平调度：当存在多租户待处理任务时，限制单租户并发占用不超过消费槽位的 50%。 */
    private void dispatchFairly(List<KbAsyncTask> dueTasks, String lane, int totalConsumerSlots, int maxDispatch) {
        if (dueTasks == null || dueTasks.isEmpty()) {
            return;
        }
        long distinctTenants = dueTasks.stream().map(KbAsyncTask::getTenantId).distinct().count();
        Map<Long, Integer> runningByTenant = new HashMap<>();
        List<Map<String, Object>> runningRows = taskMapper.selectRunningTenantCounts(lane);
        if (runningRows != null) {
            for (Map<String, Object> row : runningRows) {
                Object tid = row.get("tenantId");
                Object cnt = row.get("cnt");
                if (tid instanceof Number tNum && cnt instanceof Number cNum) {
                    runningByTenant.put(tNum.longValue(), cNum.intValue());
                }
            }
        }
        int tenantCap = distinctTenants > 1 ? Math.max(1, totalConsumerSlots / 2) : Integer.MAX_VALUE;
        int dispatched = 0;
        for (KbAsyncTask t : dueTasks) {
            if (dispatched >= maxDispatch) {
                break;
            }
            int currentRunning = runningByTenant.getOrDefault(t.getTenantId(), 0);
            if (currentRunning >= tenantCap) {
                continue;
            }
            runningByTenant.put(t.getTenantId(), currentRunning + 1);
            dispatched++;
            executeTask(new KbDualLaneMessage(t.getId(), t.getTenantId(), t.getDocId(),
                    t.getDocVersion(), t.getWikiPageId(), t.getLane(), t.getTaskType(), 0L));
        }
    }

    private long upsertTask(long tenantId, long docId, int docVersion, long wikiPageId,
                            String lane, String taskType) {
        long newId = idGenerator.nextId();
        taskMapper.upsertPending(newId, tenantId, docId, docVersion, wikiPageId, lane, taskType);
        KbAsyncTask stored = taskMapper.selectByIdemKey(tenantId, lane, taskType, docId, docVersion, wikiPageId);
        return stored != null ? stored.getId() : newId;
    }

    private void sendToMqOrLocal(String topic, KbDualLaneMessage msg) {
        if (rocketMQTemplate != null) {
            try {
                rocketMQTemplate.convertAndSend(topic, objectMapper.writeValueAsString(msg));
                return;
            } catch (Exception ex) {
                log.warn("RocketMQ 投递失败，交由本地异步兜底: topic={}, taskId={}, err={}",
                        topic, msg.taskId(), ex.getMessage());
            }
        }
        Thread.ofVirtual().name("kb-lane-fallback-" + msg.taskId()).start(() -> executeTask(msg));
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
