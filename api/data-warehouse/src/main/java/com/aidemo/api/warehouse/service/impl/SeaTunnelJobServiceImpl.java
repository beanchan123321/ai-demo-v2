// by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
package com.aidemo.api.warehouse.service.impl;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.api.warehouse.entity.DwSeaTunnelJob;
import com.aidemo.api.warehouse.entity.DwSyncTask;
import com.aidemo.api.warehouse.mapper.DwSeaTunnelJobMapper;
import com.aidemo.api.warehouse.mapper.DwSyncTaskMapper;
import com.aidemo.api.warehouse.seatunnel.SeaTunnelJobManager;
import com.aidemo.api.warehouse.service.SeaTunnelJobService;
import com.aidemo.api.warehouse.service.SyncTaskService;
import com.aidemo.api.warehouse.vo.SeaTunnelJobRestartVO;
import com.aidemo.api.warehouse.vo.SeaTunnelJobVO;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import com.aidemo.common.util.SqlLikeEscape;
@Slf4j
@Service
@RequiredArgsConstructor
public class SeaTunnelJobServiceImpl implements SeaTunnelJobService {
    /** 提交落库 config 的 sink.label-prefix 形如 mysql_cdc_<taskId> / cdc_<taskId> / batch_<taskId>（见 SeaTunnelJobManager 各 builder） */
    private static final Pattern LABEL_PREFIX_TASK_ID = Pattern.compile("(?:mysql_cdc|cdc|batch)_(\\d+)$");
    /** S1192：引擎侧状态查询失败的统一降级值。 // by [GLM] CHB */
    private static final String STATUS_UNKNOWN = "UNKNOWN";
    private final DwSeaTunnelJobMapper jobMapper;
    private final SeaTunnelJobManager jobManager;
    private final DwSyncTaskMapper syncTaskMapper;
    private final SyncTaskService syncTaskService;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();
    /**
     * 分页查询 SeaTunnel 作业列表
     *
     * @param pageNum  页码
     * @param pageSize 每页数量
     * @return 分页结果
     */
    @Override
    public PageResult<SeaTunnelJobVO> page(int pageNum, int pageSize, String keyword, String status) {
        log.info("[page] 分页查询SeaTunnel作业, page={}/{}, keyword={}, status={}",
                pageNum, pageSize, keyword, status);
        int offset = (pageNum - 1) * pageSize;
        // 空串按「不筛选」处理，避免前端清空输入后仍带上空条件
        String kw = (keyword == null || keyword.isBlank()) ? null : keyword.trim();
        String st = (status == null || status.isBlank()) ? null : status.trim();
        // by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        String escKw = SqlLikeEscape.escape(kw);
        List<DwSeaTunnelJob> list = jobMapper.selectList(offset, pageSize, escKw, st);
        int total = jobMapper.countList(escKw, st);
        List<SeaTunnelJobVO> voList = list.stream().map(this::toVO).collect(Collectors.toList());
        log.info("[page] 查询完成, 返回数量={}, 总数={}", voList.size(), total);
        return PageResult.of(voList, (long) total, pageNum, pageSize);
    }
    /**
     * 根据作业 ID 查询详情
     *
     * @param jobId SeaTunnel 作业 ID
     * @return 作业详情
     */
    @Override
    public SeaTunnelJobVO getByJobId(String jobId) {
        log.info("[getByJobId] 查询SeaTunnel作业详情, jobId={}", jobId);
        DwSeaTunnelJob job = jobMapper.selectByJobId(jobId);
        if (job == null) {
            throw new BusinessException("作业不存在");
        }
        return toVO(job);
    }
    /**
     * 停止 SeaTunnel 作业
     *
     * @param jobId SeaTunnel 作业 ID
     */
    @Override
    public void stopJob(String jobId) {
        log.info("[stopJob] 开始停止SeaTunnel作业, jobId={}", jobId);
        try {
            jobManager.stopJob(jobId);
            jobMapper.updateStatus(jobId, "CANCELED");
            log.info("SeaTunnel 作业停止：jobId={}", jobId);
        } catch (Exception e) {
            log.error("SeaTunnel 作业停止失败：jobId={}", jobId, e);
            throw new BusinessException("停止作业失败：" + e.getMessage());
        }
    }
    /**
     * 重启 SeaTunnel 作业：反查归属同步任务后委托 SyncTaskService.restart(taskId)，
     * 复用既有重启链路（集群锁 → 停止当前作业并等待终态 → TRUNCATE 目标表 → 重新提交）。
     * 注意：CDC 任务重启会重新执行全量快照，与同步任务页的「重启」语义一致。
     *
     * @return 新作业去向（UXP-11 完成反馈真实性）：旧作业 ID（终态 CANCELED）、
     *         新作业 ID、新作业引擎侧即时状态（查询失败为 UNKNOWN，不推翻已成功的重启）
     */
    // 作业页重启：委托 SyncTaskService.restart 复用集群锁/停等/幂等护栏
    @Override
    public SeaTunnelJobRestartVO restartJob(String jobId) {
        log.info("[restartJob] 重启 SeaTunnel 作业, jobId={}", jobId);
        Long taskId = resolveTaskId(jobId);
        if (taskId == null) {
            throw new BusinessException("该作业无法关联到同步任务（可能任务已删除或为无归属的历史作业），无法重启");
        }
        log.info("[restartJob] 作业归属同步任务, jobId={}, taskId={}", jobId, taskId);
        syncTaskService.restart(taskId);
        // 被点击的旧作业已在 restart 链路内停止并等待终态：同步修正作业页该行的状态，
        // 否则 dw_seatunnel_job 会残留 RUNNING/CREATED 的僵尸行（任务表已指向新作业，此表只按旧 jobId 留档）
        jobMapper.updateStatus(jobId, "CANCELED");
        // UXP-11 完成反馈真实性：重启成功 ≠ 用户看得懂成功——必须回传新作业去向
        // （新作业号 + 引擎侧即时状态），前端据此提示"旧行已取消、新作业在哪、当前什么状态"，
        // 而不是笼统一句"重启成功"让用户把旧行的 CANCELED 误读为失败。
        SeaTunnelJobRestartVO vo = new SeaTunnelJobRestartVO();
        vo.setOldJobId(jobId);
        DwSyncTask latestTask = syncTaskMapper.selectById(taskId);
        String newJobId = latestTask == null ? null : latestTask.getSeatunnelJobId();
        vo.setNewJobId(newJobId);
        vo.setNewJobStatus(queryJobStatusSafely(newJobId));
        log.info("[restartJob] 同步任务重启完成, jobId={}, taskId={}, newJobId={}, newJobStatus={}",
                jobId, taskId, newJobId, vo.getNewJobStatus());
        return vo;
    }
    /**
     * 重启完成后即时查询新作业引擎侧状态。失败/未知一律降级为 UNKNOWN 并仅 WARN——
     * 重启本身已成功，状态查询只是反馈增强，不得让增强步骤推翻主操作结果（也不得谎报状态）。
     */
    private String queryJobStatusSafely(String jobId) {
        if (jobId == null || jobId.isBlank()) {
            return null;
        }
        try {
            JsonNode status = jobManager.getJobStatus(jobId);
            if (status == null) {
                return STATUS_UNKNOWN;
            }
            String value = status.path("jobStatus").asText(status.path("status").asText(""));
            return value.isBlank() ? STATUS_UNKNOWN : value.toUpperCase();
        } catch (Exception e) {
            log.warn("重启后即时查询新作业状态失败（不影响重启结果）: jobId={}, {}", jobId, e.getMessage());
            return STATUS_UNKNOWN;
        }
    }
    /**
     * jobId → 归属同步任务 ID。双通道：
     * <ol>
     *   <li>任务表 seatunnel_job_id 直配——任务每次启动会覆盖该列，只命中「当前」作业；</li>
     *   <li>历史作业：读 dw_seatunnel_job.config 的 sink.label-prefix 反解 taskId
     *       （mysql_cdc_&lt;id&gt; / cdc_&lt;id&gt; / batch_&lt;id&gt;，与 SeaTunnelJobManager 各 builder 对应）。</li>
     * </ol>
     * 两路都未命中返回 null，由调用方报「无法关联到同步任务」。
     */
    private Long resolveTaskId(String jobId) {
        DwSyncTask task = syncTaskMapper.selectBySeatunnelJobId(jobId);
        if (task != null) {
            return task.getId();
        }
        DwSeaTunnelJob job = jobMapper.selectByJobId(jobId);
        if (job == null) {
            throw new BusinessException("作业不存在");
        }
        Long taskId = extractTaskIdFromConfig(job.getConfig());
        if (taskId == null) {
            return null;
        }
        // 历史作业护栏：config 反解只表明"曾属于该任务"，若任务当前作业已不是它，
        // 直接重启会停掉健康的当前作业并对目标表做 TRUNCATE+全量快照（用户以为是重启历史行）——
        // 明确拒绝并指向当前作业，避免误操作（OCR medium）。
        DwSyncTask owner = syncTaskMapper.selectById(taskId);
        if (owner != null && owner.getSeatunnelJobId() != null
                && !owner.getSeatunnelJobId().equals(jobId)) {
            throw new BusinessException("该作业为历史作业（任务当前作业为 " + owner.getSeatunnelJobId()
                    + "），不能从此行重启；请对当前作业操作或到同步任务页重启该任务");
        }
        return taskId;
    }
    /** 从落库提交配置的 sink.label-prefix 反解 taskId；config 缺失/解析失败/无归属前缀返回 null */
    private Long extractTaskIdFromConfig(String config) {
        if (config == null || config.isBlank()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(config);
            for (JsonNode sink : root.path("sink")) {
                String labelPrefix = sink.path("sink.label-prefix").asText("");
                Matcher matcher = LABEL_PREFIX_TASK_ID.matcher(labelPrefix);
                if (matcher.find()) {
                    return Long.valueOf(matcher.group(1));
                }
            }
        } catch (Exception e) {
            log.warn("解析 dw_seatunnel_job.config 反解 taskId 失败: {}", e.getMessage());
        }
        return null;
    }
    private SeaTunnelJobVO toVO(DwSeaTunnelJob job) {
        SeaTunnelJobVO vo = new SeaTunnelJobVO();
        vo.setJobId(job.getJobId());
        vo.setJobName(job.getJobName());
        vo.setJobType(job.getJobType());
        vo.setStatus(job.getStatus());
        vo.setStartTime(job.getStartTime());
        vo.setEndTime(job.getEndTime());
        vo.setReadRowCount(job.getReadRowCount());
        vo.setWriteRowCount(job.getWriteRowCount());
        vo.setCreateTime(job.getCreateTime());
        return vo;
    }
}
