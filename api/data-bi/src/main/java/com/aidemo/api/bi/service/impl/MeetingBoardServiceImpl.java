//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776/S135/S1192/S1172：dayBoard 三阶段拆分、queryMeetings 行合并提取、字面量常量化、addUnassignedCellDetail 删除未用参数 ignored（语义不变）
package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.client.DataWarehouseClient;
import com.aidemo.api.bi.service.MeetingBoardService;
import com.aidemo.api.bi.mapper.BiMeetingBoardSettingMapper;
import com.aidemo.api.bi.entity.BiMeetingBoardSetting;
import com.aidemo.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 会议看板服务实现（BI 模块）
 * <p>通过数据仓库（会议明细数据集）获取会议明细，在 BI 侧完成日历/矩阵聚合。
 * 数据仓库只提供数据（数据集/物化表），本类负责看板展示所需的聚合逻辑。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MeetingBoardServiceImpl implements MeetingBoardService {

    private final DataWarehouseClient dataWarehouseClient;
    private final BiMeetingBoardSettingMapper settingMapper;

    /** 工作小时：9-18 点（朝九晚六，含端点） */
    private static final int WORK_START_HOUR = 9;
    private static final int WORK_END_HOUR = 18;

    /** 非工作时段标签 */
    private static final String BEFORE_WORK_SLOT = "9点前";
    private static final String AFTER_WORK_SLOT = "18点后";
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S1192：重复字面量提取常量
    private static final String KEY_DEFAULT_SETTING = "default";
    private static final String KEY_MEETINGS = "meetings";
    private static final String KEY_LABEL = "label";
    private static final String KEY_ORG_NAME = "orgName";
    private static final String KEY_ROOM_NAME = "roomName";
    private static final String LABEL_UNASSIGNED_ROOM = "未分配会议室";
    private static final String LABEL_UNNAMED_ORG = "未命名组织";

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static List<String> buildWorkSlots() {
        List<String> slots = new ArrayList<>();
        for (int h = WORK_START_HOUR; h <= WORK_END_HOUR; h++) {
            slots.add(h + "点");
        }
        return slots;
    }

    private static final List<String> WORK_SLOTS = buildWorkSlots();

    @Override
    public Map<String, Object> monthBoard(int year, int month, Long orgId, String supportStaffs) {
        if (month < 1 || month > 12) {
            throw new BusinessException("月份不合法：" + month);
        }
        LocalDate first = LocalDate.of(year, month, 1);
        LocalDate nextMonth = first.plusMonths(1);

        BiMeetingBoardSetting setting = settingMapper.selectDefault(KEY_DEFAULT_SETTING);
        List<MeetingDetail> meetings = filterByStaff(
                queryMeetings(first, nextMonth, setting == null ? null : setting.getMonthDatasetId()),
                supportStaffs);

        // 单位列表（过滤前全量提取，供前端筛选下拉）
        List<Map<String, Object>> orgs = extractOrgs(meetings);

        // 按单位过滤
        if (orgId != null) {
            meetings = filterMeetingsByOrg(meetings, orgId);
        }

        Map<String, List<MeetingDetail>> byDay = meetings.stream()
                .collect(Collectors.groupingBy(MeetingDetail::getStartDate,
                        TreeMap::new, Collectors.toList()));

        List<Map<String, Object>> days = new ArrayList<>();
        for (Map.Entry<String, List<MeetingDetail>> e : byDay.entrySet()) {
            List<MeetingDetail> list = e.getValue();
            int importantCount = (int) list.stream().filter(MeetingDetail::isImportant).count();
            Map<String, Object> day = new LinkedHashMap<>();
            day.put("date", e.getKey());
            day.put("meetingCount", list.size());
            day.put("importantCount", importantCount);
            // 瘦身响应：会场明细（占响应 98% 体积，SM4 全量加密下是网关/浏览器的主要开销）不随月看板下发，
            // 参会单位以预计算的 orgNames 串携带，详情弹窗经 /day-detail 按天取全量
            day.put(KEY_MEETINGS, list.stream().map(this::toSlimMeeting).collect(Collectors.toList()));
            days.add(day);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("year", year);
        result.put("month", month);
        result.put("orgs", orgs);
        result.put("days", days);
        return result;
    }

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776/S135/S1192：dayBoard 拆分为列构建/矩阵填充/单元格详情三个阶段（口径与输出不变）
    @Override
    public Map<String, Object> dayBoard(String date, Long orgId, String supportStaffs) {
        LocalDate d = LocalDate.parse(date, DATE_FMT);
        LocalDate next = d.plusDays(1);

        BiMeetingBoardSetting setting = settingMapper.selectDefault(KEY_DEFAULT_SETTING);
        List<MeetingDetail> meetings = filterByStaff(
                queryMeetings(d, next, setting == null ? null : setting.getDayDatasetId()),
                supportStaffs);

        List<String> timeSlots = new ArrayList<>();
        timeSlots.add(BEFORE_WORK_SLOT);
        timeSlots.addAll(WORK_SLOTS);
        timeSlots.add(AFTER_WORK_SLOT);

        // 单位列表（过滤前全量提取，供前端筛选下拉）
        List<Map<String, Object>> orgs = extractOrgs(meetings);

        // 横坐标：组织 × 会议室（去重，保持出现顺序；可按 orgId 过滤）
        List<Map<String, Object>> columns = new ArrayList<>();
        Map<String, Map<String, Object>> colMap = new LinkedHashMap<>();
        buildOrgRoomColumns(meetings, orgId, columns, colMap);
        columns.sort(Comparator.comparing((Map<String, Object> c) -> String.valueOf(c.getOrDefault(KEY_ORG_NAME, "")), Comparator.nullsLast(String::compareTo))
                .thenComparing(c -> String.valueOf(c.getOrDefault(KEY_ROOM_NAME, "")), Comparator.nullsLast(String::compareTo)));

        // 未分配会议室列：仅在未按单位筛选时显示（其不属于任何单位）
        addUnassignedColumn(meetings, orgId, columns, colMap);

        int colCount = columns.size();
        int[][] matrix = new int[timeSlots.size()][colCount];
        Map<String, Integer> colIndex = new LinkedHashMap<>();
        for (int i = 0; i < columns.size(); i++) {
            colIndex.put(String.valueOf(columns.get(i).get(KEY_LABEL)), i);
        }
        fillMatrix(meetings, orgId, timeSlots, colIndex, matrix);

        List<List<Integer>> matrixList = new ArrayList<>();
        for (int[] rowArr : matrix) {
            List<Integer> rowList = new ArrayList<>();
            for (int v : rowArr) {
                rowList.add(v);
            }
            matrixList.add(rowList);
        }

        List<List<List<Map<String, Object>>>> cells = buildCellGrid(meetings, orgId, timeSlots, colIndex, colCount);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("date", date);
        result.put("timeSlots", timeSlots);
        result.put("orgs", orgs);
        result.put("columns", columns);
        result.put("matrix", matrixList);
        result.put("cells", cells);
        result.put(KEY_MEETINGS, meetings);
        return result;
    }

    /** 组织 × 会议室列提取（去重保序，可按 orgId 过滤） */
    private void buildOrgRoomColumns(List<MeetingDetail> meetings, Long orgId,
                                     List<Map<String, Object>> columns, Map<String, Map<String, Object>> colMap) {
        for (MeetingDetail m : meetings) {
            for (MeetingRoom room : m.getRooms()) {
                if (!roomMatchesOrg(orgId, room)) {
                    continue;
                }
                String label = room.getOrgName() + "·" + room.getRoomName();
                if (!colMap.containsKey(label)) {
                    Map<String, Object> col = new LinkedHashMap<>();
                    col.put(KEY_LABEL, label);
                    col.put(KEY_ORG_NAME, room.getOrgName());
                    col.put(KEY_ROOM_NAME, room.getRoomName());
                    col.put("orgId", room.getOrgId());
                    col.put("roomId", room.getRoomId());
                    colMap.put(label, col);
                    columns.add(col);
                }
            }
        }
    }

    /** 未分配会议室列（无房间的会议且未按单位筛选时追加占位列） */
    private void addUnassignedColumn(List<MeetingDetail> meetings, Long orgId,
                                     List<Map<String, Object>> columns, Map<String, Map<String, Object>> colMap) {
        if (orgId != null) {
            return;
        }
        boolean hasUnassigned = meetings.stream().anyMatch(m -> m.getRooms().isEmpty());
        if (hasUnassigned) {
            Map<String, Object> col = new LinkedHashMap<>();
            col.put(KEY_LABEL, LABEL_UNASSIGNED_ROOM);
            col.put(KEY_ORG_NAME, "未分配");
            col.put(KEY_ROOM_NAME, LABEL_UNASSIGNED_ROOM);
            colMap.put(LABEL_UNASSIGNED_ROOM, col);
            columns.add(col);
        }
    }

    /** 组织过滤判定：orgId 为空全匹配，否则要求 roomId 所属单位一致 */
    private boolean roomMatchesOrg(Long orgId, MeetingRoom room) {
        return orgId == null || orgId.equals(room.getOrgId());
    }

    /** 会议的时间槽下标（未知槽位归入班后槽） */
    private int slotIndexOf(List<String> timeSlots, MeetingDetail m) {
        int row = timeSlots.indexOf(m.getTimeSlot());
        return row < 0 ? timeSlots.indexOf(AFTER_WORK_SLOT) : row;
    }

    /** 填充 时间槽 × 会议室 计数矩阵 */
    private void fillMatrix(List<MeetingDetail> meetings, Long orgId,
                            List<String> timeSlots, Map<String, Integer> colIndex, int[][] matrix) {
        for (MeetingDetail m : meetings) {
            int row = slotIndexOf(timeSlots, m);
            if (m.getRooms().isEmpty()) {
                bumpUnassignedCell(orgId, colIndex, row, matrix);
                continue;
            }
            for (MeetingRoom room : m.getRooms()) {
                if (!roomMatchesOrg(orgId, room)) {
                    continue;
                }
                String label = room.getOrgName() + "·" + room.getRoomName();
                Integer c = colIndex.get(label);
                if (c != null) {
                    matrix[row][c]++;
                }
            }
        }
    }

    /** 无房间会议计数（仅未按单位筛选且存在占位列时） */
    private void bumpUnassignedCell(Long orgId, Map<String, Integer> colIndex, int row, int[][] matrix) {
        if (orgId == null) {
            Integer c = colIndex.get(LABEL_UNASSIGNED_ROOM);
            if (c != null) {
                matrix[row][c]++;
            }
        }
    }

    /** 单元格详情：cells[si][ci] = 该时间槽 × 会议室下的会议摘要列表 */
    private List<List<List<Map<String, Object>>>> buildCellGrid(List<MeetingDetail> meetings, Long orgId,
                                                                List<String> timeSlots, Map<String, Integer> colIndex,
                                                                int colCount) {
        List<List<List<Map<String, Object>>>> cells = new ArrayList<>();
        for (int i = 0; i < timeSlots.size(); i++) {
            List<List<Map<String, Object>>> rowCells = new ArrayList<>();
            for (int j = 0; j < colCount; j++) {
                rowCells.add(new ArrayList<>());
            }
            cells.add(rowCells);
        }
        for (MeetingDetail m : meetings) {
            int row = slotIndexOf(timeSlots, m);
            if (m.getRooms().isEmpty()) {
                addUnassignedCellDetail(orgId, colIndex, row, cells, m);
                continue;
            }
            for (MeetingRoom room : m.getRooms()) {
                if (!roomMatchesOrg(orgId, room)) {
                    continue;
                }
                String label = room.getOrgName() + "·" + room.getRoomName();
                Integer c = colIndex.get(label);
                if (c != null) {
                    cells.get(row).get(c).add(buildCellMeeting(m, room));
                }
            }
        }
        return cells;
    }

    /** 无房间会议的单元格详情追加（仅未按单位筛选且存在占位列时） */
    private void addUnassignedCellDetail(Long orgId, Map<String, Integer> colIndex, int row,
                                         List<List<List<Map<String, Object>>>> cells, MeetingDetail m) {
        if (orgId == null) {
            Integer c = colIndex.get(LABEL_UNASSIGNED_ROOM);
            if (c != null) {
                cells.get(row).get(c).add(buildCellMeeting(m, null));
            }
        }
    }

    /**
     * 月看板详情弹窗：某天的会议全量明细（含会场/保障员/终端）。
     * 与月看板共用月度数据集与相同的过滤口径（保障员 → 单位）。
     */
    @Override
    public Map<String, Object> dayBoardDetail(String date, Long orgId, String supportStaffs) {
        LocalDate d = LocalDate.parse(date, DATE_FMT);
        LocalDate next = d.plusDays(1);

        BiMeetingBoardSetting setting = settingMapper.selectDefault(KEY_DEFAULT_SETTING);
        List<MeetingDetail> meetings = filterByStaff(
                queryMeetings(d, next, setting == null ? null : setting.getMonthDatasetId()),
                supportStaffs);
        if (orgId != null) {
            meetings = filterMeetingsByOrg(meetings, orgId);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("date", date);
        result.put(KEY_MEETINGS, meetings);
        return result;
    }

    /**
     * 构造单元格会议摘要（供日看板单元格展示）
     * <p>room 非空时，保障员取该分会场绑定的保障员；room 为空（未分配会议室）时取会议级保障员。</p>
     */
    private Map<String, Object> buildCellMeeting(MeetingDetail m, MeetingRoom room) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("id", m.getId());
        summary.put("meetingNo", m.getMeetingNo());
        summary.put("subject", m.getSubject());
        summary.put("important", m.isImportant());
        summary.put("startTime", m.getStartTime());
        summary.put("endTime", m.getEndTime());
        summary.put("supportStaffs", room != null && room.getSupportStaffs() != null
                ? room.getSupportStaffs() : m.getSupportStaffs());
        return summary;
    }

    // ── 内部方法 ──────────────────────────────────

    /**
     * 从会议明细中提取单位去重列表（供前端筛选下拉）
     */
    private List<Map<String, Object>> extractOrgs(List<MeetingDetail> meetings) {
        List<Map<String, Object>> orgs = new ArrayList<>();
        Map<String, Map<String, Object>> orgMap = new LinkedHashMap<>();
        for (MeetingDetail m : meetings) {
            for (MeetingRoom room : m.getRooms()) {
                Long oid = room.getOrgId();
                String oname = room.getOrgName() == null || room.getOrgName().isBlank()
                        ? LABEL_UNNAMED_ORG : room.getOrgName();
                String key = oid != null ? "id:" + oid : "name:" + oname;
                if (!orgMap.containsKey(key)) {
                    Map<String, Object> org = new LinkedHashMap<>();
                    org.put("orgId", oid);
                    org.put(KEY_ORG_NAME, oname);
                    orgMap.put(key, org);
                    orgs.add(org);
                }
            }
        }
        return orgs;
    }

    /**
     * 按单位过滤会议：保留「至少有一个会议室属于该单位」的会议
     */
    private List<MeetingDetail> filterByStaff(List<MeetingDetail> meetings, String supportStaffs) {
        if (supportStaffs == null || supportStaffs.isBlank()) return meetings;
        Set<String> names = Arrays.stream(supportStaffs.split(",")).map(String::trim).filter(s -> !s.isBlank()).collect(Collectors.toSet());
        return meetings.stream().filter(m -> m.getSupportStaffs().stream().anyMatch(s -> names.contains(s.getName())) || m.getRooms().stream().anyMatch(r -> r.getSupportStaffs().stream().anyMatch(s -> names.contains(s.getName())))).collect(Collectors.toList());
    }

    private List<MeetingDetail> filterMeetingsByOrg(List<MeetingDetail> meetings, Long orgId) {
        if (orgId == null) {
            return meetings;
        }
        return meetings.stream()
                .filter(m -> m.getRooms().stream().anyMatch(r -> orgId.equals(r.getOrgId())))
                .map(m -> copyForOrg(m, orgId))
                .collect(Collectors.toList());
    }

    /**
     * 按单位构造筛选后的会议副本：rooms/supportStaffs 仅保留该单位，
     * detail 快照保留完整数据（缓存中的原对象不可变，所有修改都发生在副本上）。
     */
    private MeetingDetail copyForOrg(MeetingDetail src, Long orgId) {
        MeetingDetail m = copyScalars(src);
        List<MeetingRoom> allRooms = new ArrayList<>(src.getRooms());
        List<SupportStaff> allStaffs = new ArrayList<>(src.getSupportStaffs());
        m.setDetailRooms(allRooms);
        m.setDetailSupportStaffs(allStaffs);
        List<MeetingRoom> rooms = allRooms.stream()
                .filter(r -> orgId.equals(r.getOrgId()))
                .collect(Collectors.toList());
        m.setRooms(rooms);
        List<SupportStaff> staffs = rooms.stream()
                .flatMap(r -> r.getSupportStaffs().stream())
                .collect(Collectors.toMap(SupportStaff::getName, s -> s, (a, b) -> a, LinkedHashMap::new))
                .values().stream().collect(Collectors.toList());
        m.setSupportStaffs(staffs);
        return m;
    }

    /** 月看板瘦身副本：预计算参会单位串并剥离会场明细（会场明细占响应约 98% 体积），缓存原对象不变 */
    private MeetingDetail toSlimMeeting(MeetingDetail src) {
        MeetingDetail m = copyScalars(src);
        m.setOrgNames(buildOrgNames(src));
        m.setSupportStaffs(src.getSupportStaffs());
        return m;
    }

    /** 复制会议标量字段，rooms/supportStaffs 初始化为空列表，detail 快照为 null */
    private MeetingDetail copyScalars(MeetingDetail src) {
        MeetingDetail m = new MeetingDetail();
        m.setId(src.getId());
        m.setMeetingNo(src.getMeetingNo());
        m.setSubject(src.getSubject());
        m.setStartTime(src.getStartTime());
        m.setEndTime(src.getEndTime());
        m.setStartDate(src.getStartDate());
        m.setStartHour(src.getStartHour());
        m.setImportant(src.isImportant());
        m.setImportantReason(src.getImportantReason());
        m.setStatus(src.getStatus());
        m.setMeetingType(src.getMeetingType());
        m.setAttendeeCount(src.getAttendeeCount());
        m.setMainRoomId(src.getMainRoomId());
        m.setTimeSlot(src.getTimeSlot());
        return m;
    }

    /** 参会单位串：主会场排第一并标注（主会场），按单位去重；与前端 meetingOrgs 口径一致 */
    private String buildOrgNames(MeetingDetail m) {
        List<MeetingRoom> rooms = m.getRooms();
        if (rooms == null || rooms.isEmpty()) {
            return "-";
        }
        List<MeetingRoom> ordered = new ArrayList<>(rooms.size());
        rooms.stream().filter(MeetingRoom::isMain).forEach(ordered::add);
        rooms.stream().filter(r -> !r.isMain()).forEach(ordered::add);
        Set<String> seen = new java.util.HashSet<>();
        List<String> names = new ArrayList<>();
        for (MeetingRoom r : ordered) {
            String name = r.getOrgName() == null || r.getOrgName().isBlank() ? LABEL_UNNAMED_ORG : r.getOrgName();
            String key = r.getOrgId() != null ? "id:" + r.getOrgId() : "name:" + name;
            if (!seen.add(key)) {
                continue;
            }
            names.add(r.isMain() ? name + "（主会场）" : name);
        }
        return names.isEmpty() ? "-" : String.join("、", names);
    }

    /**
     * 从数据仓库会议物化数据集查询指定时间范围，并合并会议室明细。
     * 日期过滤已下推至 Doris；本地日期判断仅作为结果边界校验。
     * <p>结果不做服务端缓存（2026-10-26 用户决策：瘦身响应下单次 ~2s 可接受，数据保持物化刷新口径的新鲜度）；
     * 返回列表视为只读：单位筛选经 {@link #copyForOrg} 拷贝后修改，不得原地变更。</p>
     */
    private List<MeetingDetail> queryMeetings(LocalDate startInclusive, LocalDate endExclusive, Long datasetId) {
        long begin = System.currentTimeMillis();
        List<Map<String, Object>> rows = dataWarehouseClient.getMeetingDetail(datasetId, startInclusive, endExclusive);
        if (rows == null || rows.isEmpty()) {
            return new ArrayList<>();
        }

        //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776：单行合并提取为 mergeRow/mergeRoomAndStaff（去重口径不变）
        Map<Long, MeetingDetail> detailMap = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            mergeRow(detailMap, row, startInclusive, endExclusive);
        }
        // detail 快照仅在按单位筛选时由 copyForOrg 重建；无筛选时保持 null，
        // 前端 m.detailRooms || m.rooms 回退到同一份 rooms，避免响应携带重复数据
        List<MeetingDetail> meetings = new ArrayList<>(detailMap.values());
        log.info("[MeetingBoard] 物化数据查询完成 rows={}, meetings={}, costMs={}",
                rows.size(), meetings.size(), System.currentTimeMillis() - begin);
        return meetings;
    }

    /** 单行物化记录合并：构建明细 + 日期边界过滤 + 会议室/保障员去重合并 */
    private void mergeRow(Map<Long, MeetingDetail> detailMap, Map<String, Object> row,
                          LocalDate startInclusive, LocalDate endExclusive) {
        MeetingDetail detail = buildDetail(row);
        if (detail == null || detail.getStartDate() == null) {
            return;
        }
        LocalDate sd = LocalDate.parse(detail.getStartDate(), DATE_FMT);
        if (sd.isBefore(startInclusive) || !sd.isBefore(endExclusive)) {
            return;
        }
        MeetingDetail merged = detailMap.computeIfAbsent(detail.getId(), id -> detail);
        mergeRoomAndStaff(merged, row);
    }

    /** 会议室去重合并（因 JOIN 保障员/终端会产生笛卡尔积，同一会议室重复出现）；保障员归属分会场并汇总到会议级 */
    private void mergeRoomAndStaff(MeetingDetail merged, Map<String, Object> row) {
        // 会议室去重（因 JOIN 保障员/终端会产生笛卡尔积，同一会议室重复出现）
        MeetingRoom room = buildRoom(row);
        SupportStaff staff = buildSupportStaff(row);

        if (room != null) {
            MeetingRoom existing = merged.getRooms().stream()
                    .filter(r -> sameRoom(r, room))
                    .findFirst()
                    .orElse(null);
            if (existing == null) {
                merged.getRooms().add(room);
                existing = room;
            }
            // 保障员归属到对应分会场
            if (staff != null && existing.getSupportStaffs().stream().noneMatch(s -> sameStaff(s, staff))) {
                existing.getSupportStaffs().add(staff);
            }
        }

        // 会议级保障员汇总（供日看板单元格展示，去重）
        if (staff != null && merged.getSupportStaffs().stream().noneMatch(s -> sameStaff(s, staff))) {
            merged.getSupportStaffs().add(staff);
        }
    }

    private boolean sameRoom(MeetingRoom a, MeetingRoom b) {
        if (a.getRoomId() != null && b.getRoomId() != null) {
            return a.getRoomId().equals(b.getRoomId());
        }
        return a.getRoomId() == null && b.getRoomId() == null
                && java.util.Objects.equals(a.getRoomName(), b.getRoomName());
    }

    private boolean sameStaff(SupportStaff a, SupportStaff b) {
        if (a.getStaffId() != null && b.getStaffId() != null) {
            return a.getStaffId().equals(b.getStaffId());
        }
        return a.getStaffId() == null && b.getStaffId() == null
                && java.util.Objects.equals(a.getName(), b.getName());
    }

    private MeetingDetail buildDetail(Map<String, Object> row) {
        LocalDateTime start = toLocalDateTime(row.get("start_time"));
        LocalDateTime end = toLocalDateTime(row.get("end_time"));
        if (start == null) {
            return null;
        }

        MeetingDetail d = new MeetingDetail();
        d.setId(toLong(row.get("id")));
        d.setMeetingNo(str(row.get("meeting_no")));
        d.setSubject(str(row.get("subject")));
        d.setStartTime(start.format(DATETIME_FMT));
        d.setEndTime(end == null ? null : end.format(DATETIME_FMT));
        d.setStartDate(start.toLocalDate().format(DATE_FMT));
        d.setStartHour(start.getHour());
        d.setImportant(toInt(row.get("important")) == 1);
        d.setImportantReason(str(row.get("important_reason")));
        d.setStatus(str(row.get("status")));
        d.setMeetingType(str(row.get("meeting_type")));
        d.setAttendeeCount(toInt(row.get("attendee_count")));
        d.setMainRoomId(toLong(row.get("main_room_id")));
        d.setTimeSlot(timeSlotOf(start.getHour()));
        d.setRooms(new ArrayList<>());
        d.setSupportStaffs(new ArrayList<>());
        return d;
    }

    private SupportStaff buildSupportStaff(Map<String, Object> row) {
        Long staffId = toLong(row.get("support_staff_id"));
        String name = str(row.get("support_staff_name"));
        if (staffId == null && (name == null || name.isBlank())) {
            return null;
        }
        SupportStaff s = new SupportStaff();
        s.setStaffId(staffId);
        s.setName(name == null || name.isBlank() ? "未命名保障员" : name);
        s.setMobile(str(row.get("support_staff_mobile")));
        s.setExtensionPhone(str(row.get("support_staff_extension")));
        s.setEmail(str(row.get("support_staff_email")));
        s.setStaffType(str(row.get("support_staff_type")));
        return s;
    }

    private MeetingRoom buildRoom(Map<String, Object> row) {
        Long roomId = toLong(row.get("room_id"));
        String roomName = str(row.get("room_name_snapshot"));
        if (roomId == null && (roomName == null || roomName.isBlank())) {
            return null;
        }
        String orgName = str(row.get("room_org_name_snapshot"));
        MeetingRoom room = new MeetingRoom();
        room.setRoomId(roomId);
        room.setRoomName(roomName == null || roomName.isBlank() ? "未命名会议室" : roomName);
        room.setOrgId(toLong(row.get("room_org_id")));
        room.setOrgName(orgName == null || orgName.isBlank() ? LABEL_UNNAMED_ORG : orgName);
        room.setMain(toInt(row.get("is_main_venue")) == 1);
        room.setTerminalId(toLong(row.get("terminal_id")));
        room.setTerminalName(str(row.get("terminal_name")));
        room.setTerminalUri(str(row.get("terminal_uri")));
        room.setTerminalBrand(str(row.get("terminal_brand")));
        room.setTerminalMode(str(row.get("terminal_mode")));
        room.setCallProtocol(str(row.get("call_protocol")));
        room.setCallAddress(str(row.get("call_address")));
        return room;
    }

    private String timeSlotOf(int hour) {
        if (hour < WORK_START_HOUR) {
            return BEFORE_WORK_SLOT;
        }
        if (hour > WORK_END_HOUR) {
            return AFTER_WORK_SLOT;
        }
        return hour + "点";
    }

    // ── 类型转换工具 ──────────────────────────────

    private String str(Object v) {
        return v == null ? null : v.toString();
    }

    private Long toLong(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(v.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private int toInt(Object v) {
        if (v == null) {
            return 0;
        }
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(v.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private LocalDateTime toLocalDateTime(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof LocalDateTime ldt) {
            return ldt;
        }
        try {
            String s = v.toString();
            if (s.length() >= 19) {
                return LocalDateTime.parse(s.substring(0, 19).replace(' ', 'T'),
                        DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            }
            return null;
        } catch (Exception e) {
            log.warn("解析时间失败: {}", v);
            return null;
        }
    }

    // ── 内部 DTO ──────────────────────────────────

    /** 会议明细（含会议室列表与保障员列表） */
    public static class MeetingDetail {
        private Long id;
        private String meetingNo;
        private String subject;
        private String startTime;
        private String endTime;
        private String startDate;
        private Integer startHour;
        private boolean important;
        private String importantReason;
        private String status;
        private String meetingType;
        private Integer attendeeCount;
        private Long mainRoomId;
        private String timeSlot;
        /** 参会单位串（主会场排第一并标注，按单位去重）：月看板瘦身响应中替代会场明细供日历渲染 */
        private String orgNames;
        private List<MeetingRoom> rooms = new ArrayList<>();
        private List<SupportStaff> supportStaffs = new ArrayList<>();
        /** 完整明细快照：仅在按单位筛选（copyForOrg）时填充，无筛选保持 null 由前端回退 rooms，避免响应重复 */
        private List<MeetingRoom> detailRooms;
        private List<SupportStaff> detailSupportStaffs;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getMeetingNo() { return meetingNo; }
        public void setMeetingNo(String v) { this.meetingNo = v; }
        public String getSubject() { return subject; }
        public void setSubject(String v) { this.subject = v; }
        public String getStartTime() { return startTime; }
        public void setStartTime(String v) { this.startTime = v; }
        public String getEndTime() { return endTime; }
        public void setEndTime(String v) { this.endTime = v; }
        public String getStartDate() { return startDate; }
        public void setStartDate(String v) { this.startDate = v; }
        public Integer getStartHour() { return startHour; }
        public void setStartHour(Integer v) { this.startHour = v; }
        public boolean isImportant() { return important; }
        public void setImportant(boolean v) { this.important = v; }
        public String getImportantReason() { return importantReason; }
        public void setImportantReason(String v) { this.importantReason = v; }
        public String getStatus() { return status; }
        public void setStatus(String v) { this.status = v; }
        public String getMeetingType() { return meetingType; }
        public void setMeetingType(String v) { this.meetingType = v; }
        public Integer getAttendeeCount() { return attendeeCount; }
        public void setAttendeeCount(Integer v) { this.attendeeCount = v; }
        public Long getMainRoomId() { return mainRoomId; }
        public void setMainRoomId(Long v) { this.mainRoomId = v; }
        public String getTimeSlot() { return timeSlot; }
        public void setTimeSlot(String v) { this.timeSlot = v; }
        public String getOrgNames() { return orgNames; }
        public void setOrgNames(String v) { this.orgNames = v; }
        public List<MeetingRoom> getRooms() { return rooms; }
        public void setRooms(List<MeetingRoom> v) { this.rooms = v; }
        public List<MeetingRoom> getDetailRooms() { return detailRooms; }
        public void setDetailRooms(List<MeetingRoom> v) { this.detailRooms = v; }
        public List<SupportStaff> getDetailSupportStaffs() { return detailSupportStaffs; }
        public void setDetailSupportStaffs(List<SupportStaff> v) { this.detailSupportStaffs = v; }
        public List<SupportStaff> getSupportStaffs() { return supportStaffs; }
        public void setSupportStaffs(List<SupportStaff> v) { this.supportStaffs = v; }
    }

    /** 保障员信息 */
    public static class SupportStaff {
        private Long staffId;
        private String name;
        private String mobile;
        private String extensionPhone;
        private String email;
        private String staffType;

        public Long getStaffId() { return staffId; }
        public void setStaffId(Long v) { this.staffId = v; }
        public String getName() { return name; }
        public void setName(String v) { this.name = v; }
        public String getMobile() { return mobile; }
        public void setMobile(String v) { this.mobile = v; }
        public String getExtensionPhone() { return extensionPhone; }
        public void setExtensionPhone(String v) { this.extensionPhone = v; }
        public String getEmail() { return email; }
        public void setEmail(String v) { this.email = v; }
        public String getStaffType() { return staffType; }
        public void setStaffType(String v) { this.staffType = v; }
    }

    /** 会议室绑定信息（含终端与分会场保障员） */
    public static class MeetingRoom {
        private Long roomId;
        private String roomName;
        private Long orgId;
        private String orgName;
        private boolean main;
        /** 该分会场的保障员列表 */
        private List<SupportStaff> supportStaffs = new ArrayList<>();
        /** 会议室绑定终端信息 */
        private Long terminalId;
        private String terminalName;
        private String terminalUri;
        private String terminalBrand;
        private String terminalMode;
        private String callProtocol;
        private String callAddress;

        public Long getRoomId() { return roomId; }
        public void setRoomId(Long v) { this.roomId = v; }
        public String getRoomName() { return roomName; }
        public void setRoomName(String v) { this.roomName = v; }
        public Long getOrgId() { return orgId; }
        public void setOrgId(Long v) { this.orgId = v; }
        public String getOrgName() { return orgName; }
        public void setOrgName(String v) { this.orgName = v; }
        public boolean isMain() { return main; }
        public void setMain(boolean v) { this.main = v; }
        public List<SupportStaff> getSupportStaffs() { return supportStaffs; }
        public void setSupportStaffs(List<SupportStaff> v) { this.supportStaffs = v; }
        public Long getTerminalId() { return terminalId; }
        public void setTerminalId(Long v) { this.terminalId = v; }
        public String getTerminalName() { return terminalName; }
        public void setTerminalName(String v) { this.terminalName = v; }
        public String getTerminalUri() { return terminalUri; }
        public void setTerminalUri(String v) { this.terminalUri = v; }
        public String getTerminalBrand() { return terminalBrand; }
        public void setTerminalBrand(String v) { this.terminalBrand = v; }
        public String getTerminalMode() { return terminalMode; }
        public void setTerminalMode(String v) { this.terminalMode = v; }
        public String getCallProtocol() { return callProtocol; }
        public void setCallProtocol(String v) { this.callProtocol = v; }
        public String getCallAddress() { return callAddress; }
        public void setCallAddress(String v) { this.callAddress = v; }
    }
}
