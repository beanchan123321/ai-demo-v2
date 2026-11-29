// Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN；S3776：importDepts/buildPending 拆分多轮插入与校验私有方法；S1172：processPending 删除未用参数 stillBlocked（语义不变）
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysDepartment;
import com.aidemo.api.admin.mapper.SysDepartmentMapper;
import com.aidemo.api.admin.service.SysDepartmentImportService;
import com.aidemo.api.admin.vo.SysDepartmentImportResultVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import com.aidemo.common.util.TimeZones;

/**
 * 部门批量导入（EasyExcel 逐行解析）。
 * 每行独立校验/落库，失败行跳过并记录原因，不中断整体导入。
 * Excel 列：部门名称* / 部门编码 / 上级部门名称 / 部门类型(department|organization) / 负责人 / 联系电话 / 邮箱 / 排序。
 * 「上级部门名称」可引用同文件中的其他行，自动多轮解析父子层级；引用不存在且文件内也无处创建时报行错误。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysDepartmentImportServiceImpl implements SysDepartmentImportService {
    // Sonar S1192：重复字面量提取常量
    private static final String DEPT_TYPE_DEPARTMENT = "department";


    private final SysDepartmentMapper departmentMapper;

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[\\w.%+-]+@[\\w.-]+\\.[a-zA-Z]{2,}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$|^0\\d{2,3}-?\\d{7,8}$");
    private static final Set<String> VALID_DEPT_TYPES = Set.of(DEPT_TYPE_DEPARTMENT, "organization");

    /** Excel 行映射（与模板列顺序一致） */
    @Data
    public static class DeptImportRow {
        @ExcelProperty("部门名称")
        private String name;
        @ExcelProperty("部门编码")
        private String deptCode;
        @ExcelProperty("上级部门名称")
        private String parentName;
        @ExcelProperty("部门类型")
        private String deptType;
        @ExcelProperty("负责人")
        private String leader;
        @ExcelProperty("联系电话")
        private String phone;
        @ExcelProperty("邮箱")
        private String email;
        @ExcelProperty("排序")
        private Integer sortOrder;
    }

    /** 单行导入结果 */
    public record ParsedRow(int rowNum, DeptImportRow data) {}

    /** 已解析待插入的部门（含行号用于报错回溯） */
    private record PendingDept(int rowNum, SysDepartment entity, String parentName) {}

    @Override
    public SysDepartmentImportResultVO importDepts(MultipartFile file, String operator) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("请选择要导入的 Excel 文件");
        }
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase().endsWith(".xlsx")) {
            throw new BusinessException("仅支持 .xlsx 格式的 Excel 文件");
        }

        List<SysDepartmentImportResultVO.RowError> errors = new ArrayList<>();
        List<PendingDept> pending = new ArrayList<>();
        Set<String> batchNames = new HashSet<>();
        int total;

        try {
            List<ParsedRow> rows = new ArrayList<>();
            total = readRows(file, rows, errors);

            // 数据库现有部门：名称 -> 实体（用于父级解析与重名校验）
            Map<String, SysDepartment> existingByName = loadExistingByName();
            // 本次导入已创建：名称 -> 实体
            Map<String, SysDepartment> createdByName = new HashMap<>();

            // 第一阶段：逐行校验，构建待插入实体（父级暂不解析）
            // Sonar S1141/S3776：单行校验 try/catch 提取为 tryBuildPending
            for (ParsedRow parsed : rows) {
                tryBuildPending(parsed, existingByName, batchNames, pending, errors);
            }

            // 第二阶段：多轮插入，逐轮解析「上级部门名称」引用（支持子行先于父行出现）
            insertPendingInRounds(pending, existingByName, createdByName, errors, operator);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("[importDepts] 部门批量导入失败", e);
            throw new BusinessException("导入失败: " + e.getMessage());
        }

        SysDepartmentImportResultVO vo = new SysDepartmentImportResultVO();
        vo.setTotal(total);
        vo.setSuccess(total - errors.size());
        vo.setFail(errors.size());
        vo.setErrors(errors);
        log.info("[importDepts] 部门批量导入完成, operator={}, 总={}, 成功={}, 失败={}",
                operator, total, vo.getSuccess(), vo.getFail());
        return vo;
    }

    /**
     * 读取 Excel 全部行（类型转换单行失败记明细后跳过）。
     * // Sonar S3776：从 importDepts 提取，解析语义不变。
     *
     * @return 总行数 = 成功解析行数 + 转换失败行数
     */
    private int readRows(MultipartFile file, List<ParsedRow> rows,
                         List<SysDepartmentImportResultVO.RowError> errors) throws java.io.IOException {
        int[] convertFailures = new int[1];
        EasyExcel.read(file.getInputStream(), DeptImportRow.class,
                new AnalysisEventListener<DeptImportRow>() {
                    private int rowNum = 1;
                    @Override
                    public void invoke(DeptImportRow data, AnalysisContext context) {
                        rowNum++;
                        rows.add(new ParsedRow(rowNum, data));
                    }
                    @Override
                    public void onException(Exception exception, AnalysisContext context) {
                        if (exception instanceof com.alibaba.excel.exception.ExcelDataConvertException convertEx) {
                            int excelRow = convertEx.getRowIndex() + 1; // 0 基含表头 → Excel 实际行号
                            errors.add(new SysDepartmentImportResultVO.RowError(excelRow, "",
                                    "第" + (convertEx.getColumnIndex() + 1) + "列数据格式错误，无法解析"));
                            convertFailures[0]++;
                            return;
                        }
                        throw new RuntimeException("Excel 解析失败", exception);
                    }
                    @Override
                    public void doAfterAllAnalysed(AnalysisContext context) { /* 行数据已在 invoke 中实时收集，无需收尾 */ }
                }).sheet().doRead();
        return rows.size() + convertFailures[0];
    }

    /** 单行校验并构建待插入实体；校验失败记行级错误（原内联 try/catch，语义不变） */
    private void tryBuildPending(ParsedRow parsed, Map<String, SysDepartment> existingByName,
                                 Set<String> batchNames, List<PendingDept> pending,
                                 List<SysDepartmentImportResultVO.RowError> errors) {
        DeptImportRow row = parsed.data();
        String name = row.getName() == null ? "" : row.getName().trim();
        try {
            pending.add(buildPending(parsed.rowNum(), row, name, existingByName, batchNames));
        } catch (Exception e) {
            errors.add(new SysDepartmentImportResultVO.RowError(parsed.rowNum(), name, e.getMessage()));
        }
    }

    /** 库内现有部门：名称 -> 实体（一次全量读取，供父级解析与重名校验） */
    private Map<String, SysDepartment> loadExistingByName() {
        Map<String, SysDepartment> existingByName = new HashMap<>();
        for (SysDepartment d : departmentMapper.selectAll()) {
            existingByName.putIfAbsent(d.getName(), d);
        }
        return existingByName;
    }

    /**
     * 第二阶段：多轮插入，逐轮解析「上级部门名称」引用（支持子行先于父行出现）。
     * 本轮无进展即判定剩余行成环/父级始终未创建，全部报错退出。
     */
    private void insertPendingInRounds(List<PendingDept> pending, Map<String, SysDepartment> existingByName,
                                       Map<String, SysDepartment> createdByName,
                                       List<SysDepartmentImportResultVO.RowError> errors, String operator) {
        List<PendingDept> remaining = new ArrayList<>(pending);
        int pass = 0;
        while (!remaining.isEmpty() && pass <= remaining.size()) {
            pass++;
            List<PendingDept> stillBlocked = new ArrayList<>();
            // Sonar S135/S3776：单行处理提取为 processPending（消除循环内多 continue）
            for (PendingDept p : remaining) {
                if (!processPending(p, existingByName, createdByName, pending, errors, operator)) {
                    stillBlocked.add(p);
                }
            }
            if (stillBlocked.size() == remaining.size()) {
                reportBlockedRows(stillBlocked, errors);
                break;
            }
            remaining = stillBlocked;
        }
    }

    /** 本轮无进展：剩余行互相引用成环或父级始终未创建，全部报错 */
    private static void reportBlockedRows(List<PendingDept> stillBlocked,
                                   List<SysDepartmentImportResultVO.RowError> errors) {
        for (PendingDept p : stillBlocked) {
            errors.add(new SysDepartmentImportResultVO.RowError(p.rowNum(),
                    p.entity().getName(), "上级部门不存在或层级成环: " + p.parentName().trim()));
        }
    }

    /**
     * 单个待建部门的本轮处理：可插入则插入并返回 true；父级不在库也不在本文件中则记错误并返回 true（不再重试）；
     * 父级在本文件中但尚未创建返回 false（调用方加入 stillBlocked 下轮重试）。
     */
    private boolean processPending(PendingDept p, Map<String, SysDepartment> existingByName,
                                   Map<String, SysDepartment> createdByName, List<PendingDept> pending,
                                   List<SysDepartmentImportResultVO.RowError> errors, String operator) {
        Long parentId = resolveParent(p.parentName(), existingByName, createdByName);
        if (parentId == null && p.parentName() != null && !p.parentName().isBlank()) {
            // 父级既不在库、也不在已创建、也不是本轮文件中待创建的 —— 记入错误，不再重试
            boolean parentInFile = pending.stream()
                    .anyMatch(x -> x.entity().getName().equals(p.parentName().trim()));
            if (!parentInFile) {
                errors.add(new SysDepartmentImportResultVO.RowError(p.rowNum(),
                        p.entity().getName(), "上级部门不存在: " + p.parentName().trim()));
                return true;
            }
            // 父级在文件中但尚未创建（或其自身校验失败），下轮重试
            return false;
        }
        insertDept(p.entity(), parentId, operator);
        createdByName.put(p.entity().getName(), p.entity());
        return true;
    }

    /** 单行校验并构建实体（父级延后解析） */
    private PendingDept buildPending(int rowNum, DeptImportRow row, String name,
                                     Map<String, SysDepartment> existingByName,
                                     Set<String> batchNames) {
        String deptType = resolveDeptType(row);
        validateRowBasics(row, name, deptType, existingByName, batchNames);
        SysDepartment entity = buildDeptEntity(row, name, deptType);
        String parentName = row.getParentName() == null ? "" : row.getParentName().trim();
        batchNames.add(name);
        return new PendingDept(rowNum, entity, parentName);
    }

    /** 部门类型：缺省 department，其余取 trim 后原值（非法值由 validateRowBasics 拦截） */
    private static String resolveDeptType(DeptImportRow row) {
        return row.getDeptType() == null || row.getDeptType().isBlank()
                ? DEPT_TYPE_DEPARTMENT : row.getDeptType().trim();
    }

    /** 必填/长度/重名/批内重复/类型/联系方式格式校验（任一不通过抛 BusinessException） */
    private static void validateRowBasics(DeptImportRow row, String name, String deptType,
                                   Map<String, SysDepartment> existingByName, Set<String> batchNames) {
        validateNameAndType(row, name, deptType, existingByName, batchNames);
        validateContacts(row);
    }

    /** 名称非空/长度/重名/批内重复/类型合法性校验（S1541 收口：从 validateRowBasics 拆出） */
    private static void validateNameAndType(DeptImportRow row, String name, String deptType,
                                     Map<String, SysDepartment> existingByName, Set<String> batchNames) {
        if (name.isEmpty()) {
            throw new BusinessException("部门名称不能为空");
        }
        if (name.length() > 100) {
            throw new BusinessException("部门名称长度不能超过100字符");
        }
        if (existingByName.containsKey(name)) {
            throw new BusinessException("部门已存在: " + name);
        }
        if (batchNames.contains(name)) {
            throw new BusinessException("部门名称在批内重复");
        }
        if (!VALID_DEPT_TYPES.contains(deptType)) {
            throw new BusinessException("部门类型无效（department/organization）: " + deptType);
        }
    }

    /** 联系方式格式校验（phone/email 可空，填写时按格式拦截） */
    private static void validateContacts(DeptImportRow row) {
        if (row.getPhone() != null && !row.getPhone().isBlank()
                && !PHONE_PATTERN.matcher(row.getPhone().trim()).matches()) {
            throw new BusinessException("联系电话格式不正确: " + row.getPhone().trim());
        }
        if (row.getEmail() != null && !row.getEmail().isBlank()
                && !EMAIL_PATTERN.matcher(row.getEmail().trim()).matches()) {
            throw new BusinessException("邮箱格式不正确: " + row.getEmail().trim());
        }
    }

    /** 组装待插入部门实体（parentId 暂置 0，父级在第二阶段解析） */
    private static SysDepartment buildDeptEntity(DeptImportRow row, String name, String deptType) {
        SysDepartment entity = new SysDepartment();
        entity.setId(IdUtil.nextId());
        entity.setName(name);
        if (row.getDeptCode() != null && !row.getDeptCode().isBlank()) {
            entity.setDeptCode(row.getDeptCode().trim());
        }
        entity.setParentId(0L);
        entity.setDeptType(deptType);
        if (row.getLeader() != null && !row.getLeader().isBlank()) {
            entity.setLeader(row.getLeader().trim());
        }
        if (row.getPhone() != null && !row.getPhone().isBlank()) {
            entity.setPhone(row.getPhone().trim());
        }
        if (row.getEmail() != null && !row.getEmail().isBlank()) {
            entity.setEmail(row.getEmail().trim());
        }
        entity.setSortOrder(row.getSortOrder() != null ? row.getSortOrder() : 0);
        entity.setStatus(1);
        entity.setDeleted(0);
        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        entity.setCreateTime(now);
        entity.setUpdateTime(now);
        return entity;
    }

    /** 解析父级：优先本次导入已创建的（同文件层级），其次数据库现有部门 */
    private static Long resolveParent(String parentName,
                               Map<String, SysDepartment> existingByName,
                               Map<String, SysDepartment> createdByName) {
        if (parentName == null || parentName.isBlank()) {
            return 0L;
        }
        SysDepartment created = createdByName.get(parentName);
        if (created != null) {
            return created.getId();
        }
        SysDepartment existing = existingByName.get(parentName);
        if (existing != null) {
            return existing.getId();
        }
        return null;
    }

    private void insertDept(SysDepartment entity, Long parentId, String operator) {
        entity.setParentId(parentId);
        departmentMapper.insert(entity);
        log.info("[importDepts] 部门已导入, id={}, name={}, parentId={}, operator={}",
                entity.getId(), entity.getName(), parentId, operator);
    }

    @Override
    public byte[] generateTemplate() {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            List<DeptImportRow> samples = new ArrayList<>();
            DeptImportRow top = new DeptImportRow();
            top.setName("云视通集团总部");
            top.setDeptCode("ORG-HQ");
            top.setParentName("");
            top.setDeptType("organization");
            top.setLeader("王总");
            top.setPhone("010-66660000");
            top.setEmail("hq@example.com");
            top.setSortOrder(1);
            samples.add(top);
            DeptImportRow child = new DeptImportRow();
            child.setName("研发中心");
            child.setDeptCode("ORG-RD");
            child.setParentName("云视通集团总部");
            child.setDeptType(DEPT_TYPE_DEPARTMENT);
            child.setLeader("李工");
            child.setPhone("13800000000");
            child.setEmail("rd@example.com");
            child.setSortOrder(2);
            samples.add(child);
            EasyExcel.write(out, DeptImportRow.class).sheet("部门导入模板").doWrite(samples);
            return out.toByteArray();
        } catch (IOException e) {
            throw new BusinessException("模板生成失败: " + e.getMessage());
        }
    }
}
