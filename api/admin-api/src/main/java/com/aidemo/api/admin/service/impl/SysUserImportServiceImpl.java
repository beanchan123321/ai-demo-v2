// Sonar S1186：空方法补注释说明（EasyExcel 监听器回调，有意留空）；S3776：importOne 手机号/邮箱校验提取 applyPhone/applyEmail（校验顺序与文案不变）
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.service.SysUserImportService;
import com.aidemo.api.admin.service.SysUserService;
import com.aidemo.api.admin.vo.SysUserImportResultVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.PasswordValidator;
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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import com.aidemo.common.util.SqlLikeEscape;

/**
 * 用户批量导入（EasyExcel 逐行解析，参照主流后台的用户导入）。
 * 每行独立校验/落库，失败行跳过并记录原因，不中断整体导入。
 * Excel 列：用户名* / 姓名 / 密码（空=逐用户随机生成强口令并强制首登改密） / 部门ID / 岗位 / 手机号 / 邮箱 / 性别 / 角色ID / 角色组ID。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysUserImportServiceImpl implements SysUserImportService {

    private final SysUserService sysUserService;
    private final com.aidemo.api.admin.mapper.SysDepartmentMapper sysDepartmentMapper;
    /** 导出按 ID 集合批量查询用户（selectByIds），避免循环走 Service */
    private final com.aidemo.api.admin.mapper.SysUserMapper sysUserMapper;

    /** 导出组装「角色 / 角色组」列：关联表与字典表均批量查询，避免逐用户 N+1 */
    private final com.aidemo.api.admin.mapper.SysUserRoleMapper sysUserRoleMapper;
    private final com.aidemo.api.admin.mapper.SysRoleMapper sysRoleMapper;
    private final com.aidemo.api.admin.mapper.SysUserRoleGroupMapper sysUserRoleGroupMapper;
    private final com.aidemo.api.admin.mapper.SysRoleGroupMapper sysRoleGroupMapper;

    /* 【等保2.0】已彻底移除固定默认口令常量：未填密码一律随机生成并强制首登改密 */
    // 生成逻辑已提取至 com.aidemo.api.admin.util.PasswordGenerator（重置密码系统生成共用） //

    /** 单次导入行数上限：防止误传大文件拖垮导入流水线 */
    private static final int MAX_IMPORT_ROWS = 1000;

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[\\w.%+-]+@[\\w.-]+\\.[a-zA-Z]{2,}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");

    /** Excel 行映射（与模板列顺序一致） */
    @Data
    public static class UserImportRow {
        @ExcelProperty("用户名")
        private String username;
        @ExcelProperty("姓名")
        private String realName;
        /** 列头即提示：模板不再写示例默认密码明文，留空则由系统统一设置（DEFAULT_PASSWORD） */
        @ExcelProperty("密码(留空由系统统一设置)")
        private String password;
        @ExcelProperty("部门ID")
        private Long departmentId;
        @ExcelProperty("岗位")
        private String post;
        @ExcelProperty("手机号")
        private String phone;
        @ExcelProperty("邮箱")
        private String email;
        @ExcelProperty("性别")
        private String gender;
        @ExcelProperty("角色ID(逗号分隔)")
        private String roleIds;
        @ExcelProperty("角色组ID(逗号分隔)")
        private String groupIds;
    }

    /** 单行导入结果（用于生成模板与统计） */
    public record ParsedRow(int rowNum, UserImportRow data) {}

    @Override
    public SysUserImportResultVO importUsers(MultipartFile file, String operator) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("请选择要导入的 Excel 文件");
        }
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase().endsWith(".xlsx")) {
            throw new BusinessException("仅支持 .xlsx 格式的 Excel 文件");
        }
        List<SysUserImportResultVO.RowError> errors = new ArrayList<>();
        int total;
        int success = 0;
        Set<String> batchUsernames = new HashSet<>();
        try {
            List<ParsedRow> rows = new ArrayList<>();
            total = readRows(file, rows, errors);

            // 行数上限校验：防止误传超大文件批量打库
            if (total > MAX_IMPORT_ROWS) {
                throw new BusinessException("单次导入不能超过 " + MAX_IMPORT_ROWS + " 行，请分批导入");
            }

            // Sonar S1141/S3776：单行导入 try/catch 提取为 tryImportOne
            for (ParsedRow parsed : rows) {
                if (tryImportOne(parsed, batchUsernames, errors)) {
                    success++;
                }
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("[importUsers] 用户批量导入失败", e);
            throw new BusinessException("导入失败: " + e.getMessage());
        }
        SysUserImportResultVO vo = new SysUserImportResultVO();
        vo.setTotal(total);
        vo.setSuccess(success);
        vo.setFail(total - success);
        vo.setErrors(errors);
        log.info("[importUsers] 用户批量导入完成, operator={}, 总={}, 成功={}, 失败={}", operator, total, success, total - success);
        return vo;
    }

    /**
     * 读取 Excel 全部行（类型转换单行失败记明细后跳过）。
     * // Sonar S3776：从 importUsers 提取，解析语义不变。
     *
     * @return 总行数 = 成功解析行数 + 转换失败行数
     */
    private int readRows(MultipartFile file, List<ParsedRow> rows,
                         List<SysUserImportResultVO.RowError> errors) throws java.io.IOException {
        // TC-0023：单行类型转换失败（如部门ID列填文本）此前直接抛出
        // "Convert data com.alibaba..." 裸异常且明细为空。覆写 onException 记行级明细后跳过该行继续解析。
        int[] convertFailures = new int[1];
        EasyExcel.read(file.getInputStream(), UserImportRow.class,
                new AnalysisEventListener<UserImportRow>() {
                    private int rowNum = 1;
                    @Override
                    public void invoke(UserImportRow data, AnalysisContext context) {
                        rowNum++;
                        rows.add(new ParsedRow(rowNum, data));
                    }
                    @Override
                    public void onException(Exception exception, AnalysisContext context) {
                        if (exception instanceof com.alibaba.excel.exception.ExcelDataConvertException convertEx) {
                            int excelRow = convertEx.getRowIndex() + 1; // 0 基含表头 → Excel 实际行号
                            errors.add(new SysUserImportResultVO.RowError(excelRow, "",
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

    /**
     * 单行导入（校验/落库失败记行级错误）；返回是否导入成功。
     * // Sonar S1141：内联 try/catch 提取，语义不变。
     */
    private boolean tryImportOne(ParsedRow parsed, Set<String> batchUsernames,
                                 List<SysUserImportResultVO.RowError> errors) {
        UserImportRow row = parsed.data();
        String username = row.getUsername() == null ? "" : row.getUsername().trim();
        try {
            importOne(row, username, batchUsernames);
            batchUsernames.add(username);
            return true;
        } catch (Exception e) {
            errors.add(new SysUserImportResultVO.RowError(parsed.rowNum(), username, e.getMessage()));
            return false;
        }
    }

    /** 单行导入：必填/批内唯一/格式校验 + 默认密码 + 落库（register 内含 BCrypt 加密） */
    private void importOne(UserImportRow row, String username, Set<String> batchUsernames) {
        if (username.isEmpty()) {
            throw new BusinessException("用户名不能为空");
        }
        if (batchUsernames.contains(username)) {
            throw new BusinessException("用户名在批内重复");
        }
        SysUser user = new SysUser();
        user.setId(IdUtil.nextId());
        user.setUsername(username);
        user.setRealName(resolveRealName(row, username));
        user.setPassword(resolvePassword(row));
        applyOptionalFields(user, row);
        user.setGender(parseGender(row.getGender()));
        // roleIds 作为参数传给 register 写 sys_user_role 关联表（不再落 sys_user.role_ids 列）
        user.setStatus(1);
        sysUserService.register(user, resolveRoleIds(row));
    }

    /** 姓名缺省回退用户名（保持原三元语义） */
    private static String resolveRealName(UserImportRow row, String username) {
        return row.getRealName() == null || row.getRealName().isBlank() ? username : row.getRealName().trim();
    }

    /**
     * 密码解析：等保整改——未填密码逐用户随机生成（固定默认口令已彻底移除）；
     * register 处 PasswordValidator 对 Excel 显式填写的口令做复杂度校验。
     */
    private static String resolvePassword(UserImportRow row) {
        return row.getPassword() == null || row.getPassword().isBlank()
                ? com.aidemo.api.admin.util.PasswordGenerator.generate() : row.getPassword().trim();
    }

    /** 部门/岗位/用户组/手机号/邮箱可选项装配（S1541 收口：从 importOne 拆出） */
    private static void applyOptionalFields(SysUser user, UserImportRow row) {
        if (row.getDepartmentId() != null) {
            user.setDepartmentId(row.getDepartmentId());
        }
        if (row.getPost() != null && !row.getPost().isBlank()) {
            user.setPost(row.getPost().trim());
        }
        if (row.getGroupIds() != null && !row.getGroupIds().isBlank()) {
            user.setGroupIds(row.getGroupIds().trim());
        }
        // 手机号/邮箱：非空才校验格式并写入（校验顺序与行级错误文案保持原实现）
        applyPhone(user, row);
        applyEmail(user, row);
    }

    /** 角色串解析：空白视为未分配角色 */
    private static String resolveRoleIds(UserImportRow row) {
        return row.getRoleIds() == null || row.getRoleIds().isBlank() ? null : row.getRoleIds().trim();
    }

    /** 手机号：非空才校验格式并写入；格式非法抛行级错误 */
    private static void applyPhone(SysUser user, UserImportRow row) {
        if (row.getPhone() == null || row.getPhone().isBlank()) {
            return;
        }
        if (!PHONE_PATTERN.matcher(row.getPhone().trim()).matches()) {
            throw new BusinessException("手机号格式不正确: " + row.getPhone().trim());
        }
        user.setPhone(row.getPhone().trim());
    }

    /** 邮箱：非空才校验格式并写入；格式非法抛行级错误 */
    private static void applyEmail(SysUser user, UserImportRow row) {
        if (row.getEmail() == null || row.getEmail().isBlank()) {
            return;
        }
        if (!EMAIL_PATTERN.matcher(row.getEmail().trim()).matches()) {
            throw new BusinessException("邮箱格式不正确: " + row.getEmail().trim());
        }
        user.setEmail(row.getEmail().trim());
    }

    /** 性别解析：男=1，女=2，其他/空=0（未知） */
    private static Integer parseGender(String gender) {
        if (gender == null || gender.isBlank()) {
            return 0;
        }
        return switch (gender.trim()) {
            case "男" -> 1;
            case "女" -> 2;
            default -> 0;
        };
    }

    @Override
    public byte[] generateTemplate() {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            UserImportRow sample = new UserImportRow();
            sample.setUsername("zhangsan");
            sample.setRealName("张三");
            // 不写示例默认密码明文：密码单元格留空，由列头提示"留空由系统统一设置"，避免默认口令随模板扩散
            sample.setDepartmentId(1L);
            sample.setPost("开发工程师");
            sample.setPhone("13800000000");
            sample.setEmail("zhangsan@example.com");
            sample.setGender("男");
            sample.setRoleIds("2");
            EasyExcel.write(out, UserImportRow.class).sheet("用户导入模板").doWrite(java.util.List.of(sample));
            return out.toByteArray();
        } catch (IOException e) {
            throw new BusinessException("模板生成失败: " + e.getMessage());
        }
    }

    /**
     * 导出用户 xlsx：列与列顺序对齐用户列表页表格（不含操作列）。
     *
     * <p>ids 非空只导出勾选用户；ids 为空按列表页同一组筛选条件导出全部匹配用户（不分页）。
     * 排序与列表一致（创建时间倒序），角色/角色组/单位名称均批量解析，避免逐用户 N+1。</p>
     */
    @Override
    public byte[] exportUsers(List<Long> ids, String username, Integer status, Long departmentId) {
        List<Long> distinctIds = ids == null ? List.of()
                : ids.stream().filter(id -> id != null && id > 0).distinct().toList();
        // 勾选导出按 ID 集合批量查；未勾选时按列表页筛选条件查全量（selectList 与 selectPage 条件/排序同源）
        // COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        List<SysUser> users = distinctIds.isEmpty()
                ? sysUserMapper.selectList(SqlLikeEscape.escape(username), status, departmentId)
                : sysUserMapper.selectByIds(distinctIds);
        if (users == null || users.isEmpty()) {
            throw new BusinessException("没有可导出的用户");
        }
        users.sort(java.util.Comparator.comparing(SysUser::getCreateTime,
                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));

        List<Long> userIds = users.stream().map(SysUser::getId).toList();

        // Sonar S3776：名称解析与行构建提取为私有方法（批量查询语义不变）
        java.util.Map<Long, List<Long>> roleIdsByUser = loadRoleIdsByUser(userIds);
        java.util.Map<Long, String> roleNameById = loadRoleNames(roleIdsByUser);
        java.util.Map<Long, List<Long>> groupIdsByUser = loadGroupIdsByUser(userIds);
        java.util.Map<Long, String> groupNameById = loadGroupNames();
        java.util.Map<Long, String> deptNameById = loadDeptNames(users);

        java.util.List<java.util.List<String>> rows = new java.util.ArrayList<>();
        for (SysUser u : users) {
            rows.add(toExportRow(u, roleIdsByUser, roleNameById, groupIdsByUser, groupNameById, deptNameById));
        }

        // 表头顺序严格对齐列表页列顺序（操作列不导出）
        java.util.List<java.util.List<String>> head = java.util.List.of(
                java.util.List.of("用户名"), java.util.List.of("真实姓名"), java.util.List.of("手机号"),
                java.util.List.of("邮箱"), java.util.List.of("性别"), java.util.List.of("角色"),
                java.util.List.of("角色组"), java.util.List.of("单位"), java.util.List.of("岗位"),
                java.util.List.of("状态"), java.util.List.of("最后登录时间"), java.util.List.of("创建时间"));

        try (java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            // 列宽按表头与单元格内容自适应（最长匹配策略），避免默认窄列导致中文/时间内容折行
            com.alibaba.excel.EasyExcel.write(out)
                    .head(head)
                    .registerWriteHandler(new com.alibaba.excel.write.style.column.LongestMatchColumnWidthStyleStrategy())
                    .sheet("用户数据")
                    .doWrite(rows);
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new BusinessException("导出失败: " + e.getMessage());
        }
    }

    /** 角色 ID 按用户分组（sys_user_role 一次 IN） // Sonar S3776 提取 */
    private java.util.Map<Long, List<Long>> loadRoleIdsByUser(List<Long> userIds) {
        java.util.Map<Long, List<Long>> roleIdsByUser = new java.util.HashMap<>();
        for (com.aidemo.api.admin.entity.SysUserRole userRole : sysUserRoleMapper.selectByUserIds(userIds)) {
            if (userRole.getUserId() != null && userRole.getRoleId() != null) {
                roleIdsByUser.computeIfAbsent(userRole.getUserId(), k -> new java.util.ArrayList<>())
                        .add(userRole.getRoleId());
            }
        }
        return roleIdsByUser;
    }

    /** 角色 ID → 名称（一次 IN） // Sonar S3776 提取 */
    private java.util.Map<Long, String> loadRoleNames(java.util.Map<Long, List<Long>> roleIdsByUser) {
        java.util.Set<Long> allRoleIds = new java.util.LinkedHashSet<>();
        roleIdsByUser.values().forEach(allRoleIds::addAll);
        java.util.Map<Long, String> roleNameById = new java.util.HashMap<>();
        if (!allRoleIds.isEmpty()) {
            for (com.aidemo.api.admin.entity.SysRole role : sysRoleMapper.selectByIds(List.copyOf(allRoleIds))) {
                roleNameById.put(role.getId(), role.getRoleName());
            }
        }
        return roleNameById;
    }

    /** 角色组 ID 按用户分组（sys_user_role_group 一次 IN） // Sonar S3776 提取 */
    private java.util.Map<Long, List<Long>> loadGroupIdsByUser(List<Long> userIds) {
        java.util.Map<Long, List<Long>> groupIdsByUser = new java.util.HashMap<>();
        for (com.aidemo.api.admin.entity.SysUserRoleGroup relation : sysUserRoleGroupMapper.selectByUserIds(userIds)) {
            if (relation.getUserId() != null && relation.getGroupId() != null) {
                groupIdsByUser.computeIfAbsent(relation.getUserId(), k -> new java.util.ArrayList<>())
                        .add(relation.getGroupId());
            }
        }
        return groupIdsByUser;
    }

    /** 角色组 ID → 名称（全量下拉列表，数量级很小） // Sonar S3776 提取 */
    private java.util.Map<Long, String> loadGroupNames() {
        java.util.Map<Long, String> groupNameById = new java.util.HashMap<>();
        for (com.aidemo.api.admin.entity.SysRoleGroup group : sysRoleGroupMapper.selectList()) {
            groupNameById.put(group.getId(), group.getGroupName());
        }
        return groupNameById;
    }

    /** 单位名称：涉及部门一次 IN 查询，消除逐行查部门的 N+1 // Sonar S3776 提取 */
    private java.util.Map<Long, String> loadDeptNames(List<SysUser> users) {
        java.util.Set<Long> deptIds = new java.util.LinkedHashSet<>();
        for (SysUser u : users) {
            if (u.getDepartmentId() != null) {
                deptIds.add(u.getDepartmentId());
            }
        }
        java.util.Map<Long, String> deptNameById = new java.util.HashMap<>();
        if (!deptIds.isEmpty()) {
            for (com.aidemo.api.admin.entity.SysDepartment dept : sysDepartmentMapper.selectByIds(List.copyOf(deptIds))) {
                deptNameById.put(dept.getId(), dept.getName());
            }
        }
        return deptNameById;
    }

    /**
     * 单个用户导出行（列顺序 = 表头顺序；手机号/邮箱脱敏口径与列表页一致）。
     * // Sonar S3776：从 exportUsers 提取，语义不变。
     */
    private java.util.List<String> toExportRow(SysUser u,
                                               java.util.Map<Long, List<Long>> roleIdsByUser,
                                               java.util.Map<Long, String> roleNameById,
                                               java.util.Map<Long, List<Long>> groupIdsByUser,
                                               java.util.Map<Long, String> groupNameById,
                                               java.util.Map<Long, String> deptNameById) {
        java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        String deptName = u.getDepartmentId() == null ? "" : deptNameById.getOrDefault(u.getDepartmentId(), "");
        String gender = switch (u.getGender() == null ? 0 : u.getGender()) {
            case 1 -> "男";
            case 2 -> "女";
            default -> "未知";
        };
        // 状态文案与列表页标签一致（正常 / 禁用）
        String statusText = (u.getStatus() != null && u.getStatus() == 1) ? "正常" : "禁用";
        String roleNames = joinNames(roleIdsByUser.get(u.getId()), roleNameById);
        String groupNames = joinNames(groupIdsByUser.get(u.getId()), groupNameById);
        return java.util.List.of(
                orEmpty(u.getUsername()),
                orEmpty(u.getRealName()),
                // 【等保2.0】个人信息保护：导出与列表同口径，手机号/邮箱按最小必要原则脱敏
                maskedPhone(u.getPhone()),
                maskedEmail(u.getEmail()),
                gender,
                roleNames,
                groupNames,
                deptName,
                orEmpty(u.getPost()),
                statusText,
                formatTime(u.getLastLoginTime(), fmt),
                formatTime(u.getCreateTime(), fmt)
        );
    }

    /** 空值回退空串 */
    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }

    /** 手机号导出脱敏（空值回退空串；S1067 收口） */
    private static String maskedPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return "";
        }
        return com.aidemo.api.admin.util.PrivacyMask.maskPhone(phone);
    }

    /** 邮箱导出脱敏（空值回退空串） */
    private static String maskedEmail(String email) {
        if (email == null || email.isBlank()) {
            return "";
        }
        return com.aidemo.api.admin.util.PrivacyMask.maskEmail(email);
    }

    /** 时间列格式化，空值回退空串 */
    private static String formatTime(java.time.LocalDateTime time, java.time.format.DateTimeFormatter fmt) {
        return time == null ? "" : time.format(fmt);
    }

    /**
     * 按 ID 顺序拼接名称，分隔符与前端列表展示保持一致（", "）；无名称时返回空串（表格里显示 -）。
     */
    private static String joinNames(List<Long> ids, java.util.Map<Long, String> nameById) {
        if (ids == null || ids.isEmpty()) {
            return "";
        }
        java.util.List<String> names = new java.util.ArrayList<>(ids.size());
        for (Long id : ids) {
            String name = nameById.get(id);
            if (name != null && !name.isBlank()) {
                names.add(name);
            }
        }
        return String.join(", ", names);
    }

}
