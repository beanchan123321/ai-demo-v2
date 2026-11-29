// by [GLM] CHB - Sonar S3776：batchSaveCharts 拆分 upsertCharts/upsertOneChart/deleteChartsInTx（语义不变）
package com.aidemo.api.bi.service.impl;
import com.aidemo.api.bi.entity.BiChartView;
import com.aidemo.api.bi.mapper.BiChartViewMapper;
import com.aidemo.api.bi.service.ChartService;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.vo.ChartSaveRequest;
import com.aidemo.api.bi.vo.ChartVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
// by [GLM] CHB P0-4 IDOR（COD-GEN-11，渗透用例 406）：图表写路径全链路
// （/save、/batch-save、/delete）补大屏归属校验；批量插入合并为单条 foreach 语句（SEC-024）。
/**
 * ChartServiceImpl：业务服务实现。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChartServiceImpl implements ChartService {
    /** 图表默认返回条数（与前端默认展示口径一致） */
    private static final int DEFAULT_RESULT_COUNT = 1000;
    /** 图表默认自动刷新间隔（秒） */
    private static final int DEFAULT_REFRESH_SECONDS = 60;
    /** HTTP 400：请求参数非法。 */
    private static final int HTTP_BAD_REQUEST = 400;

    private final BiChartViewMapper chartViewMapper;
    /** 复用 PanelServiceImpl#assureWriteAccess 的统一所有权判定（创建者本人/admin/历史无主大屏） // by [GLM] CHB */
    private final PanelService panelService;
    // ═══════════════════════════════════════════════════
    // 图表 CRUD
    // ═══════════════════════════════════════════════════
    /**
     * 保存图表（新增或更新）。
     * 根据 request 中是否携带 id 判断走 insert 还是 update 分支，
     * 对缺失的可选字段赋予默认值后持久化。
     * // by [GLM] CHB P0-4 IDOR：目标大屏与被更新图表实际所属大屏
     * 都必须可写（创建者本人或 admin），防止把图表挂到任意大屏或改写他人大屏图表。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long saveChart(Long panelId, ChartSaveRequest request, String operatorName) {
        log.info("[saveChart] 开始保存图表, panelId={}, type={}, name={}", panelId, request.getType(), request.getName());
        assurePanelWritable(panelId, operatorName, "[saveChart]");
        BiChartView entity;
        boolean isNewChart = false;
        if (request.getId() != null) {
            entity = chartViewMapper.selectById(request.getId());
            if (entity == null) {
                // 图表ID不存在，创建新图表使用该ID（前端可能发送了未持久化的ID）
                log.warn("[saveChart] 图表ID不存在，创建新图表, chartId={}", request.getId());
                entity = new BiChartView();
                entity.setId(request.getId());
                entity.setPanelId(panelId);
                isNewChart = true;
            } else {
                // 更新分支：图表实际归属大屏也必须可写（request.panelId 可能是他人大屏，实际落库仍是原大屏）
                assurePanelWritable(entity.getPanelId(), operatorName, "[saveChart]");
            }
        } else {
            entity = new BiChartView();
            entity.setId(IdUtil.nextId());
            entity.setPanelId(panelId);
            isNewChart = true;
        }
        applyChartRequest(entity, request);
        if (isNewChart) {
            chartViewMapper.insert(entity);
        } else {
            chartViewMapper.updateById(entity);
        }
        // 已发布看板：同步刷新发布冻结内容，新增/改动图表立即进入冻结版，
        // 查看端 getPublishedChartVO 不再因冻结内容缺失 403（未发布时 no-op）
        // by [GLM] ZR（问题31）
        panelService.refreshPublishedContent(entity.getPanelId());
        log.info("[saveChart] 图表保存完成, chartId={}", entity.getId());
        return entity.getId();
    }
    /**
     * 将请求字段填充到图表实体（可选字段缺失赋默认值），单保存与批量保存共用。
     * // by [GLM] CHB（自原 saveChart 内联字段填充抽取）
     */
    private static void applyChartRequest(BiChartView entity, ChartSaveRequest request) {
        if (request.getName() != null) {
            entity.setName(request.getName());
        } else {
            entity.setName("未命名图表");
        }
        entity.setTitle(request.getTitle());
        entity.setTableId(request.getTableId());
        if (request.getType() != null) {
            entity.setType(request.getType());
        } else {
            entity.setType("bar");
        }
        if (request.getRender() != null) {
            entity.setRender(request.getRender());
        } else {
            entity.setRender("echarts");
        }
        entity.setXAxis(request.getXAxis());
        entity.setXAxisExt(request.getXAxisExt());
        entity.setYAxis(request.getYAxis());
        entity.setYAxisExt(request.getYAxisExt());
        entity.setCustomAttr(request.getCustomAttr());
        entity.setCustomStyle(request.getCustomStyle());
        entity.setCustomFilter(request.getCustomFilter());
        if (request.getResultCount() != null) {
            entity.setResultCount(request.getResultCount());
        } else {
            entity.setResultCount(DEFAULT_RESULT_COUNT);
        }
        if (request.getRefreshEnable() != null) {
            entity.setRefreshEnable(request.getRefreshEnable());
        } else {
            entity.setRefreshEnable(0);
        }
        if (request.getRefreshTime() != null) {
            entity.setRefreshTime(request.getRefreshTime());
        } else {
            entity.setRefreshTime(DEFAULT_REFRESH_SECONDS);
        }
        entity.setLinkageConfig(request.getLinkageConfig());
        entity.setJumpConfig(request.getJumpConfig());
        entity.setDrillConfig(request.getDrillConfig());
        entity.setAdvancedConfig(request.getAdvancedConfig());
    }
    /**
     * 大屏可写校验：panelId 缺失直接 400；归属判定复用 assureWriteAccess（创建者本人/admin/历史无主大屏）。
     * // by [GLM] CHB
     */
    private void assurePanelWritable(Long panelId, String operatorName, String scene) {
        if (panelId == null) {
            throw new BusinessException(HTTP_BAD_REQUEST, "图表所属驾驶舱ID不能为空");
        }
        panelService.assureWriteAccess(panelId, operatorName);
        log.debug("{} 大屏归属校验通过, panelId={}, operator={}", scene, panelId, operatorName);
    }
    /**
     * 【 // by [GLM] ZR】批量保存图表（编辑器保存批量化）：
     * 单请求+单事务+一条操作日志替代编辑器原来 N 次串行 chart/save；
     * 返回与入参顺序一致的 ID 列表（新建图表回填真实 ID）。
     * // by [GLM] CHB P0-4 IDOR：每张图表的挂载目标大屏逐一做写权限校验
     * （去重后校验），更新分支另校验图表实际所属大屏，防越权挂载/改写；新建图表合并为单条
     * foreach 批量插入（SEC-024），更新保持逐行 updateById。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<String> batchSaveCharts(Long panelId, List<ChartSaveRequest> charts,
            List<String> deletedIds, String operatorName) {
        if ((charts == null || charts.isEmpty()) && (deletedIds == null || deletedIds.isEmpty())) {
            return List.of();
        }
        int saveCount = 0;
        if (charts != null) {
            saveCount = charts.size();
        }
        int deleteCount = 0;
        if (deletedIds != null) {
            deleteCount = deletedIds.size();
        }
        log.info("[batchSaveCharts] 批量保存图表, panelId={}, saveCount={}, deleteCount={}, operator={}",
                panelId, saveCount, deleteCount, operatorName);
        // by [GLM] CHB Sonar S3776：批量 upsert 与事务内删除提取为私有方法（校验/批量口径不变）
        int initialCapacity = 0;
        if (charts != null) {
            initialCapacity = charts.size();
        }
        List<String> ids = new ArrayList<>(initialCapacity);
        // 受影响看板（含删除分支反查到的归属看板）去重收集，保存完成后各刷新一次发布冻结内容
        Set<Long> touchedPanelIds = new HashSet<>();
        if (charts != null) {
            upsertCharts(panelId, charts, operatorName, ids, touchedPanelIds);
        }
        // 同事务删除（与 upsert 原子提交，保存失败则删除也回滚） // by [GLM] ZR
        deleteChartsInTx(deletedIds, operatorName, touchedPanelIds);
        // 已发布看板：批量保存（含删除）后各刷新一次发布冻结内容（未发布时 no-op）
        // by [GLM] ZR（问题31）
        for (Long pid : touchedPanelIds) {
            panelService.refreshPublishedContent(pid);
        }
        return ids;
    }
    /**
     * 批量 upsert：每张图表的 panelId（缺省回退批次 panelId）都须可写，同一大屏只校验一次；
     * 新建图表合并为单条 foreach 批量插入（SEC-024），更新保持逐行 updateById。
     * // by [GLM] CHB Sonar S3776：自 batchSaveCharts 提取，语义不变。
     */
    private void upsertCharts(Long panelId, List<ChartSaveRequest> charts, String operatorName,
                              List<String> ids, Set<Long> touchedPanelIds) {
        // 每张图表的 panelId（缺省回退批次 panelId）都须可写，同一大屏只校验一次
        Set<Long> assuredPids = new HashSet<>();
        List<BiChartView> toInsert = new ArrayList<>();
        for (ChartSaveRequest item : charts) {
            upsertOneChart(item, panelId, operatorName, assuredPids, toInsert, touchedPanelIds, ids);
        }
        if (!toInsert.isEmpty()) {
            chartViewMapper.insertBatch(toInsert);
        }
    }
    /**
     * 单图 upsert：更新分支另校验图表实际所属大屏（防越权挂载/改写）；
     * 图表ID不存在时按新建处理并沿用该 ID（前端可能发送了未持久化的 ID）。
     */
    private void upsertOneChart(ChartSaveRequest item, Long panelId, String operatorName,
                                Set<Long> assuredPids, List<BiChartView> toInsert,
                                Set<Long> touchedPanelIds, List<String> ids) {
        Long pid;
        if (item.getPanelId() != null) {
            pid = item.getPanelId();
        } else {
            pid = panelId;
        }
        if (pid == null) {
            throw new BusinessException(HTTP_BAD_REQUEST, "图表所属驾驶舱ID不能为空");
        }
        if (assuredPids.add(pid)) {
            panelService.assureWriteAccess(pid, operatorName);
        }
        BiChartView entity;
        boolean isNewChart;
        if (item.getId() != null) {
            entity = chartViewMapper.selectById(item.getId());
            if (entity == null) {
                // 图表ID不存在，按新建处理并沿用该ID（前端可能发送了未持久化的ID）
                entity = new BiChartView();
                entity.setId(item.getId());
                entity.setPanelId(pid);
                isNewChart = true;
            } else {
                // 更新分支：图表实际归属大屏也必须可写
                assurePanelWritable(entity.getPanelId(), operatorName, "[batchSaveCharts]");
                isNewChart = false;
            }
        } else {
            entity = new BiChartView();
            entity.setId(IdUtil.nextId());
            entity.setPanelId(pid);
            isNewChart = true;
        }
        applyChartRequest(entity, item);
        if (isNewChart) {
            toInsert.add(entity);
        } else {
            chartViewMapper.updateById(entity);
        }
        touchedPanelIds.add(entity.getPanelId());
        ids.add(String.valueOf(entity.getId()));
    }
    /** 同事务删除：反查归属看板计入受影响集合；非法 ID 跳过（告警日志） */
    private void deleteChartsInTx(List<String> deletedIds, String operatorName, Set<Long> touchedPanelIds) {
        if (deletedIds == null) {
            return;
        }
        for (String idStr : deletedIds) {
            try {
                Long id = Long.parseLong(idStr.trim());
                BiChartView removed = chartViewMapper.selectById(id);
                deleteOwnedChart(id, operatorName, "[batchSaveCharts]");
                if (removed != null) {
                    touchedPanelIds.add(removed.getPanelId());
                }
                log.info("[batchSaveCharts] 事务内删除图表, id={}", id);
            } catch (NumberFormatException e) {
                log.warn("[batchSaveCharts] 无效的待删除图表ID: {}", idStr);
            }
        }
    }
    /**
     * 【等保/P0-4】事务内按归属删除图表：先反查图表所属大屏，再复用 assureWriteAccess
     * 校验调用者所有权（创建者本人或 admin）；图表不存在时静默跳过（与原裸删 no-op 语义一致，
     * 避免编辑器重复提交已删除图表报错）。 // by [GLM] CHB
     */
    private void deleteOwnedChart(Long id, String operatorName, String scene) {
        BiChartView chart = chartViewMapper.selectById(id);
        if (chart == null) {
            log.warn("{} 待删除图表不存在, 跳过, id={}, operator={}", scene, id, operatorName);
            return;
        }
        panelService.assureWriteAccess(chart.getPanelId(), operatorName);
        chartViewMapper.deleteById(id);
    }
    /**
     * 根据 ID 查询图表详情，不存在时抛出业务异常。
     */
    @Override
    public ChartVO getById(Long id) {
        log.info("[getById] 查询图表详情, id={}", id);
        BiChartView entity = chartViewMapper.selectById(id);
        if (entity == null) {
            log.error("[getById] 图表不存在, id={}", id);
            throw new BusinessException("图表不存在");
        }
        ChartVO vo = ChartVO.fromEntity(entity);
        log.debug("[getById] 查询图表完成, id={}, name={}", id, vo.getName());
        return vo;
    }
    /**
     * 根据大屏 ID 查询其下所有图表列表。
     */
    @Override
    public List<ChartVO> listByPanelId(Long panelId) {
        log.info("[listByPanelId] 查询大屏下图表列表, panelId={}", panelId);
        List<ChartVO> list = chartViewMapper.selectByPanelId(panelId).stream()
                .map(ChartVO::fromEntity)
                .collect(Collectors.toList());
        log.debug("[listByPanelId] 查询完成, panelId={}, 图表数={}", panelId, list.size());
        return list;
    }
    /**
     * 根据 ID 删除图表。
     * // by [GLM] CHB P0-4 IDOR：原实现裸 deleteById 可删任意他人大屏图表，
     * 现先反查所属大屏并做所有权校验（创建者本人/admin）；图表不存在时抛业务异常。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, String operatorName) {
        log.info("[delete] 删除图表, id={}, operator={}", id, operatorName);
        BiChartView chart = chartViewMapper.selectById(id);
        if (chart == null) {
            throw new BusinessException("图表不存在");
        }
        panelService.assureWriteAccess(chart.getPanelId(), operatorName);
        chartViewMapper.deleteById(id);
        log.info("[delete] 图表删除完成, id={}", id);
    }
}
