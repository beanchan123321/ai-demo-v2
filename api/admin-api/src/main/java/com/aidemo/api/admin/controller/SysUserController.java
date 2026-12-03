// Sonar S1192：重复字面量提取常量
// 安全整改四项：SEC-011 用户改绑角色入口校验互斥矩阵；SEC-016 重置他人密码/删除用户/角色改绑三类高危操作 step-up TOTP 鉴别（开关 aidemo.security.stepup-required，未绑定 TOTP 的操作人放行并告警）；SEC-005 按钮级校验收敛到共享 ButtonPermissionChecker；SEC-027 登录失败 IP 维度限速（传客户端 IP）
// URL去ID：page（查询对象含 departmentId）、detail/vo（id）翻转为 POST + JSON body
// （api_path /api/admin/user 裸路径，零种子改动；captcha/guide/status 等无 URL ID 参数端点保持 GET 豁免）
// 评审缺陷修复：①按钮级校验改传 HttpServletRequest（网关签名口径，COD-AUTH-01）②新增用户涉及角色/角色组绑定时 step-up 双因素（COD-AUTH-06）③roleIds 空串=清空全部角色同样走越权检查、groupIds 纳入同口径越权检查（COD-AUTH-03）④/update 改 status 需 user:status 权限且变更后失效权限快照（COD-AUTH-04）
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.service.SysRoleGroupService;
import com.aidemo.api.admin.service.SysRoleService;
import com.aidemo.api.admin.service.SysUserImportService;
import com.aidemo.api.admin.service.SysUserService;
import com.aidemo.api.admin.service.TokenService;
import com.aidemo.api.admin.support.ButtonPermissionChecker;
import com.aidemo.api.admin.support.RoleMutexPolicy;
import com.aidemo.api.admin.vo.IdSo;
import com.aidemo.api.admin.vo.LoginVO;
import com.aidemo.api.admin.vo.SysUserCreateRequest;
import com.aidemo.api.admin.vo.SysUserLoginRequest;
import com.aidemo.api.admin.vo.SysUserPageQuery;
import com.aidemo.api.admin.vo.SysUserPasswordRequest;
import com.aidemo.api.admin.vo.SysUserProfileUpdateRequest;
import com.aidemo.api.admin.vo.SysUserProfileVerifyRequest;
import com.aidemo.api.admin.vo.SysUserResetPasswordRequest;
import com.aidemo.api.admin.vo.SysUserStatusRequest;
import com.aidemo.api.admin.vo.SysUserUpdateRequest;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.api.admin.vo.SysUserVO;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.PasswordValidator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 后台管理员控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/user")
@RequiredArgsConstructor
@Tag(name = "用户管理", description = "后台管理员账号管理接口")
public class SysUserController {
    // Sonar S1192：重复字面量提取常量
    private static final String MSG_USER_NOT_FOUND_WITH_ID = "用户不存在, id: {}";
    private static final String MSG_USER_NOT_FOUND = "用户不存在";
    private static final String IP_UNKNOWN = "unknown";


    private final SysUserService sysUserService;
    private final TokenService tokenService;
    private final SysRoleGroupService sysRoleGroupService;
    /** 【SEC-011】改绑角色时批量解析目标角色 role_code */
    private final SysRoleService sysRoleService;
    private final com.aidemo.api.admin.service.SysUserImportService sysUserImportService;
    private final com.aidemo.api.admin.service.CaptchaService captchaService;
    private final com.aidemo.api.admin.service.TotpService totpService;
    // 登录回填所属单位名称（报告导出展示用）
    private final com.aidemo.api.admin.service.SysDepartmentService sysDepartmentService;
    /** 【SEC-005】包内共享按钮级校验支撑（原私有实现收敛） */
    private final ButtonPermissionChecker buttonPermissionChecker;
    /** 【SEC-011】角色互斥策略（默认 SYS_ADMIN↔DATA_AUDITOR，配置 aidemo.security.role-mutex-groups） */
    private final RoleMutexPolicy roleMutexPolicy;
    /** 【SEC-016】高危操作 step-up 双因素鉴别（开关 aidemo.security.stepup-required） */
    private final com.aidemo.api.admin.support.StepUpTotpGuard stepUpTotpGuard;

    /**
     * ID列表转逗号分隔字符串
     */
    private String joinCsv(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        return ids.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    @OperationLog(module = "用户管理", operation = "登录", description = "用户登录", isAudit = true, riskLevel = "MEDIUM", resourceType = "SYS_USER")
    @Operation(summary = "用户登录")
    @PostMapping("/login")
    public Result<LoginVO> login(@Valid @RequestBody SysUserLoginRequest loginRequest,
                                  HttpServletRequest request) {
        log.info("用户登录, username: {}", loginRequest.getUsername());
        // 【等保2.0】图形验证码校验（一次性销毁，账号锁定之上的防自动化爆破第二道防线）
        captchaService.verify(loginRequest.getCaptchaKey(), loginRequest.getCaptchaCode());

        // 【SEC-027】登录失败 IP 维度限速：用户不存在分支不再写账号计数（防随机用户名灌满 Redis 失败计数），
        // 改为按客户端 IP 限速，IP 由 common ServletRequestUtil 可信代理解析
        String clientIp = com.aidemo.common.util.ServletRequestUtil.getClientIp(request);
        SysUser user = sysUserService.login(loginRequest.getUsername(), loginRequest.getPassword(), clientIp);

        // 【等保2.0 三级】双因素：口令通过但启用了 TOTP 时不签发 token，
        // 返回一次性 preAuthToken，第二步动态码校验通过才算登录成功
        if (totpService.isEnabled(user)) {
            LoginVO vo = new LoginVO();
            vo.setNeedTotp(true);
            vo.setPreAuthToken(totpService.issuePreAuthToken(user.getId()));
            request.setAttribute("X-Operator-Name", user.getUsername());
            request.setAttribute("X-Operator-Id", String.valueOf(user.getId()));
            log.info("用户 {} 口令校验通过，等待双因素动态码", user.getUsername());
            return Result.success(vo);
        }

        return completeLogin(user, request);
    }

    /**
     * 【等保2.0 三级】双因素登录第二步：preAuthToken + 验证器动态码。
     * 白名单路径（复用 /api/admin/user/login 前缀匹配）。
     */
    @OperationLog(module = "用户管理", operation = "动态码登录", description = "双因素动态码登录")
    @Operation(summary = "双因素登录第二步（动态码）")
    @PostMapping("/login/totp")
    public Result<LoginVO> loginTotp(@Valid @RequestBody com.aidemo.api.admin.vo.SysUserTotpLoginRequest totpRequest,
                                     HttpServletRequest request) {
        Long userId = totpService.consumePreAuthToken(totpRequest.getPreAuthToken());
        if (userId == null) {
            throw new com.aidemo.common.exception.BusinessException("登录会话已过期，请重新登录");
        }
        SysUser user = sysUserService.getById(userId);
        if (user == null || Integer.valueOf(0).equals(user.getStatus())) {
            throw new com.aidemo.common.exception.BusinessException("账号不可用");
        }
        if (!totpService.verifyCode(user, totpRequest.getCode())) {
            log.warn("双因素动态码错误, userId: {}", userId);
            throw new com.aidemo.common.exception.BusinessException("动态码错误");
        }
        return completeLogin(user, request);
    }

    /**
     * 口令（及可选双因素）全部通过后的完整登录流程：更新登录信息、签发双 Token、组装权限。
     */
    private Result<LoginVO> completeLogin(SysUser user, HttpServletRequest request) {
        // 更新最后登录时间和IP
        String ip = getClientIp(request);
        sysUserService.updateLoginTime(user, ip);

        // 生成token、存储菜单权限+按钮权限到Redis，并获取完整的权限数据
        TokenService.PermissionResult permResult = tokenService.createTokenWithPermissions(user);
        // 构建登录响应，包含完整权限列表
        LoginVO loginVO = LoginVO.of(permResult.getToken(), permResult.getRefreshToken(), user);
        // roleIds 为 API 契约字段：sys_user.role_ids 列已删除，从 sys_user_role 关联表组装
        loginVO.getUser().setRoleIds(sysUserService.getRoleIdsCsv(user.getId()));
        // 回填所属单位名称：仅暴露本人部门名称，查询异常不阻断登录
        try {
            if (user.getDepartmentId() != null) {
                com.aidemo.api.admin.entity.SysDepartment department =
                        sysDepartmentService.getById(user.getDepartmentId());
                if (department != null) {
                    loginVO.getUser().setDeptName(department.getName());
                }
            }
        } catch (Exception e) {
            log.warn("回填用户所属单位失败, userId: {}", user.getId(), e);
        }
        // 【等保2.0】强制改密判定以后端策略为准：从未改过密码或已超过密码有效期（默认90天）
        loginVO.setMustChangePwd(permResult.isMustChangePwd());
        loginVO.getUser().setPermCodes(permResult.getPermCodes());
        loginVO.getUser().setApiPaths(permResult.getApiPaths());
        loginVO.getUser().setMenuPaths(permResult.getMenuPaths());
        log.info("用户登录成功, username: {}, token已生成, 权限编码数: {}, API路径数: {}",
                user.getUsername(),
                permResult.getPermCodes() != null ? permResult.getPermCodes().size() : 0,
                permResult.getApiPaths() != null ? permResult.getApiPaths().size() : 0);

        // 设置操作日志的操作人信息（登录是白名单接口，网关不会设置 X-Operator-Name 请求头）
        request.setAttribute("X-Operator-Name", user.getUsername());
        request.setAttribute("X-Operator-Id", String.valueOf(user.getId()));

        return Result.success(loginVO);
    }

    /**
     * 【等保2.0】退出登录 - 将Token加入黑名单使其立即失效，并注销 Refresh Token
     * 等保要求：用户主动退出登录时，系统应立即使该会话Token失效
     * body 可选携带 refreshToken：提供则精确注销；同时按用户反向索引吊销全部 refresh token
     */
    @OperationLog(module = "用户管理", operation = "退出登录", description = "退出登录")
    @Operation(summary = "退出登录（Token注销）")
    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request,
            @org.springframework.web.bind.annotation.RequestBody(required = false)
            com.aidemo.api.admin.vo.LogoutRequest body) {
        String authHeader = request.getHeader("Authorization");
        String token = (authHeader != null && authHeader.startsWith("Bearer ")) ? authHeader.substring(7) : null;
        if (token == null) {
            log.warn("退出登录: 未找到有效的Bearer token");
        }
        String refreshToken = body != null ? body.getRefreshToken() : null;
        sysUserService.logout(token, refreshToken);
        log.info("用户退出登录，Token已加入黑名单，Refresh Token 已注销");
        return Result.success();
    }

    @OperationLog(module = "用户管理", operation = "分页查询用户", description = "分页查询用户列表")
    @Operation(summary = "分页查询用户列表")
    /** 分页查询用户列表。// URL去ID：查询对象含 departmentId（ID 类字段）→ POST body SysUserPageQuery（字段名不变，类不变） */
    @PostMapping("/page")
    public Result<PageResult<SysUserVO>> page(@RequestBody SysUserPageQuery query) {

        log.info("分页查询用户列表, pageNum: {}, pageSize: {}, username: {}, status: {}, departmentId: {}",
                query.getPageNum(), query.getPageSize(), query.getUsername(), query.getStatus(), query.getDepartmentId());

        PageResult<SysUser> pageResult = sysUserService.pageUsers(
                query.getPageNum(), query.getPageSize(),
                query.getUsername(), query.getStatus(), query.getDepartmentId());

        List<SysUserVO> voRecords = pageResult.getRecords().stream()
                .map(SysUserVO::fromEntity)
                .collect(Collectors.toList());
        // 【等保2.0】个人信息保护：列表批量展示脱敏手机号/邮箱（编辑走详情接口取完整值）
        voRecords.forEach(vo -> {
            vo.setPhone(com.aidemo.api.admin.util.PrivacyMask.maskPhone(vo.getPhone()));
            vo.setEmail(com.aidemo.api.admin.util.PrivacyMask.maskEmail(vo.getEmail()));
        });
        // 回填角色ID列表（sys_user_role 关联表）：一次 IN 批量查询，避免逐行 N+1
        // sys_user.role_ids 列已删除，roleIds 改由关联表组装
        java.util.Map<Long, String> roleIdsByUser = sysUserService.getRoleIdsCsvByUserIds(
                voRecords.stream().map(SysUserVO::getId).collect(Collectors.toList()));
        // 回填角色组ID列表（sys_user_role_group 关联表）
        voRecords.forEach(vo -> {
            vo.setRoleIds(roleIdsByUser.get(vo.getId()));
            vo.setGroupIds(joinCsv(sysRoleGroupService.getUserGroupIds(vo.getId())));
        });
        PageResult<SysUserVO> pageResultVO = PageResult.of(
                voRecords,
                pageResult.getTotal(),
                query.getPageNum(),
                query.getPageSize()
        );

        log.info("分页查询用户列表结果, 共 {} 条", pageResultVO.getTotal());
        return Result.success(pageResultVO);
    }

    @OperationLog(module = "用户管理", operation = "查询用户详情", description = "根据ID查询用户")
    @Operation(summary = "根据ID查询用户")
    @PostMapping("/detail")
    // 读接口收紧：接入 user:view 按钮级校验（网关 api_path 前缀放行了全部 user:* 码持有者，
    // 显式要求"查看用户"码；合法调用方=UserList 编辑预取流（user:edit 持有者，角色 1/6 均含 user:view），查看型角色（业务员/审计员）本就被网关拦截，不受影响）
    // URL去ID：GET id → POST body IdSo
    public Result<SysUserVO> getById(@Valid @RequestBody IdSo so, HttpServletRequest httpRequest) {
        // 操作人改走网关签名校验口径（COD-AUTH-01）
        requireButtonPermission(httpRequest, "user:view");
        Long id = so.getId();
        log.info("根据ID查询用户, id: {}", id);
        SysUser user = sysUserService.getById(id);
        if (user == null) {
            log.warn(MSG_USER_NOT_FOUND_WITH_ID, id);
            return Result.error(MSG_USER_NOT_FOUND);
        }
        user.setGroupIds(joinCsv(sysRoleGroupService.getUserGroupIds(id)));
        SysUserVO vo = SysUserVO.fromEntity(user);
        // roleIds 从 sys_user_role 关联表组装（列已删除）
        vo.setRoleIds(sysUserService.getRoleIdsCsv(id));
        // SEC-010 水平越权：非本人且非超管读取他人详情时，
        // 手机号/邮箱强制脱敏（列表口径一致），防止低权账号拉取他人联系方式
        // （2026-11-15 FIX：viewer 同步改走 ServletRequestUtil 签名校验口径，签名不可信按非本人脱敏）
        Long viewer = com.aidemo.common.util.ServletRequestUtil.getOperatorId(httpRequest);
        boolean self = viewer != null && viewer.equals(id);
        boolean superAdmin = viewer != null && viewer == 1L;
        if (!self && !superAdmin) {
            vo.setPhone(maskPhone(vo.getPhone()));
            vo.setEmail(maskEmail(vo.getEmail()));
            log.info("非本人查看他人详情，已脱敏: viewer={}, target={}", viewer, id);
        }
        log.info("查询用户成功, id: {}", id);
        return Result.success(vo);
    }

    @OperationLog(module = "用户管理", operation = "查询用户权限概览", description = "按用户名或ID查询所属部门、角色名称、角色组与分模块功能权限（不含内部ID）")
    @Operation(summary = "查询用户权限概览")
    @PostMapping("/access-summary")
    public Result<java.util.Map<String, Object>> accessSummary(@RequestBody java.util.Map<String, Object> req,
                                                               HttpServletRequest httpRequest) {
        requireButtonPermission(httpRequest, "user:view");
        SysUser user = resolveTargetUser(req);
        if (user == null) {
            return Result.error(MSG_USER_NOT_FOUND);
        }

        String departmentName = resolveDepartmentName(user.getDepartmentId());
        List<String> roles = resolveRoleNames(user.getId());
        List<String> roleGroups = resolveRoleGroupNames(user.getId());
        List<com.aidemo.api.admin.entity.SysPermission> perms = tokenService.listUserPermissions(user.getId());
        java.util.Map<Long, String> menuNames = tokenService.getMenuNameMap();

        java.util.Map<String, java.util.Set<String>> grouped = new java.util.LinkedHashMap<>();
        java.util.Set<String> distinctPerms = new java.util.LinkedHashSet<>();
        for (var p : perms) {
            if (p == null) {
                continue;
            }
            String permName = hasText(p.getPermName()) ? p.getPermName().trim() : p.getPermCode();
            if (!hasText(permName) || !distinctPerms.add(permName)) {
                continue;
            }
            String module = p.getMenuId() != null ? menuNames.getOrDefault(p.getMenuId(), "其他功能") : "其他功能";
            grouped.computeIfAbsent(module, k -> new java.util.LinkedHashSet<>()).add(permName);
        }

        List<java.util.Map<String, Object>> permissionModules = new java.util.ArrayList<>();
        for (var entry : grouped.entrySet()) {
            java.util.Map<String, Object> mod = new java.util.LinkedHashMap<>();
            mod.put("module", entry.getKey());
            mod.put("permissions", new java.util.ArrayList<>(entry.getValue()));
            permissionModules.add(mod);
        }

        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("username", user.getUsername());
        out.put("realName", hasText(user.getRealName()) ? user.getRealName() : user.getUsername());
        out.put("status", Integer.valueOf(1).equals(user.getStatus()) ? "正常" : "禁用");
        out.put("departmentName", departmentName);
        out.put("roles", roles);
        out.put("roleGroups", roleGroups);
        out.put("totalPermissionCount", distinctPerms.size());
        out.put("permissionModules", permissionModules);
        return Result.success(out);
    }

    private SysUser resolveTargetUser(java.util.Map<String, Object> req) {
        if (req == null) {
            return null;
        }
        Object rawId = req.get("id");
        if (rawId != null && !String.valueOf(rawId).isBlank()) {
            try {
                return sysUserService.getById(Long.parseLong(String.valueOf(rawId).trim()));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        Object rawUsername = req.get("username");
        if (rawUsername != null && !String.valueOf(rawUsername).isBlank()) {
            return sysUserService.getByUsername(String.valueOf(rawUsername).trim());
        }
        return null;
    }

    private String resolveDepartmentName(Long departmentId) {
        if (departmentId == null) {
            return "未分配部门";
        }
        var dept = sysDepartmentService.getById(departmentId);
        return dept != null && hasText(dept.getName()) ? dept.getName() : "未分配部门";
    }

    private List<String> resolveRoleNames(Long userId) {
        String csv = sysUserService.getRoleIdsCsv(userId);
        if (!hasText(csv)) {
            return java.util.Collections.emptyList();
        }
        List<String> names = new java.util.ArrayList<>();
        for (String part : csv.split(",")) {
            if (!hasText(part)) {
                continue;
            }
            try {
                var role = sysRoleService.getById(Long.parseLong(part.trim()));
                if (role != null && hasText(role.getRoleName())) {
                    names.add(role.getRoleName());
                }
            } catch (NumberFormatException ignored) {
                // ignore malformed id
            }
        }
        return names;
    }

    private List<String> resolveRoleGroupNames(Long userId) {
        List<Long> groupIds = sysRoleGroupService.getUserGroupIds(userId);
        if (groupIds == null || groupIds.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        List<String> names = new java.util.ArrayList<>();
        for (Long gid : groupIds) {
            if (gid == null) {
                continue;
            }
            var group = sysRoleGroupService.getById(gid);
            if (group != null && hasText(group.getGroupName())) {
                names.add(group.getGroupName());
            }
        }
        return names;
    }

    /** // SEC-010：139****1111 掩码 */
    private static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone == null ? null : "";
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    /** // SEC-010：a***@domain 掩码 */
    private static String maskEmail(String email) {
        if (email == null || !email.contains("@")) {
            return email;
        }
        int at = email.indexOf('@');
        String local = email.substring(0, at);
        return (local.isEmpty() ? "*" : local.charAt(0) + "***") + email.substring(at);
    }

    @OperationLog(module = "用户管理", operation = "新增用户", description = "新增用户")
    @Operation(summary = "新增用户")
    @PostMapping
    public Result<String> save(@Valid @RequestBody SysUserCreateRequest request, HttpServletRequest httpRequest) {
        // COD-AUTH-06：涉及角色/角色组绑定（提权路径）时 step-up 双因素
        log.info("操作: 新增用户, username: {}", request.getUsername());

        // 【等保2.0】密码复杂度校验（Controller层双重校验，Service层已有校验）
        PasswordValidator.ValidationResult pwdResult = PasswordValidator.validate(request.getPassword());
        if (!pwdResult.isValid()) {
            return Result.error(pwdResult.getMessage());
        }

        // 创建用户并绑定角色/角色组属提权路径：操作人已绑定 TOTP 时必须校验动态码
        //（复用 StepUpTotpGuard，与角色改绑同口径；register 的唯一业务入口即本端点，导入走独立服务）。
        // 操作人取 ServletRequestUtil 网关签名校验口径（COD-AUTH-01），签名不可信时 guard 按 fail-closed 拒绝
        if (hasText(request.getRoleIds()) || hasText(request.getGroupIds())) {
            Long operatorId = com.aidemo.common.util.ServletRequestUtil.getOperatorId(httpRequest);
            requireStepUpTotp(operatorId, request.getTotpCode());
        }

        SysUser user = new SysUser();
        BeanUtils.copyProperties(request, user);
        // roleIds 由 VO 契约字段传入，写 sys_user_role 关联表（不再落 sys_user.role_ids 列）
        boolean success = sysUserService.register(user, request.getRoleIds());
        log.info("新增用户结果: {}, username: {}, id: {}", success ? "成功" : "失败", request.getUsername(), user.getId());
        // 返回新用户 ID（供默认驾驶舱等创建后置操作使用） //
        return success ? Result.success(String.valueOf(user.getId())) : Result.error("新增失败");
    }

    /** 空白串判断（roleIds/groupIds 是否参与了角色绑定） */
    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    @OperationLog(module = "用户管理", operation = "修改用户", description = "更新用户信息")
    @Operation(summary = "更新用户信息")
    @PostMapping("/update")
    public Result<Void> update(@Valid @RequestBody SysUserUpdateRequest request, HttpServletRequest httpRequest) {
        // 等保越权整改：update 涉及 roleIds 改绑（可提权），补按钮级权限+超管保护（原实现缺失）
        // COD-AUTH-01/03/04：操作人走网关签名口径；roleIds 空串=清空全部角色同样走越权检查；groupIds 纳入同口径越权检查；改 status 需 user:status 权限
        Long id = request.getId();
        Long operatorId = requireButtonPermission(httpRequest, "user:edit");
        protectSuperAdmin(id, operatorId, "更新用户");
        SysUser existing = sysUserService.getById(id);
        if (existing == null) {
            log.warn(MSG_USER_NOT_FOUND_WITH_ID, id);
            return Result.error(MSG_USER_NOT_FOUND);
        }
        // status 变更走独立按钮权限码：/update 原本仅 user:edit 即可
        // 禁用/启用账号（绕过 /status 端点的 user:status 校验），现对齐双端点口径
        if (request.getStatus() != null && !request.getStatus().equals(existing.getStatus())) {
            requireButtonPermission(httpRequest, "user:status");
        }
        // 【等保2.0】角色/角色组改绑是提权路径：实际发生变更时需 role:assign-user，且禁止分配超管角色；
        // 【SEC-011】目标角色集合互斥校验 + 【SEC-016】step-up 双因素鉴别（2026-11-11）
        // roleIds 空串=清空全部角色（Service 全量覆盖语义）不再被跳过；
        // groupIds 与 roleIds 同口径越权检查（目标组授予的角色不得含超管，除非操作人本人是超管）
        requireRoleAssignPermission(operatorId, id, request.getRoleIds(), request.getGroupIds(), request.getTotpCode());
        log.info("操作: 更新用户, id: {}, operatorId: {}", id, operatorId);
        SysUser user = new SysUser();
        BeanUtils.copyProperties(request, user);
        user.setId(id);
        // roleIds 由 VO 契约字段传入，同步 sys_user_role 关联表（不再落 sys_user.role_ids 列）
        boolean success = sysUserService.updateById(user, request.getRoleIds());
        // 改状态后必须失效权限快照缓存：禁用账号立即在网关按最小权限拒绝
        //（权限缓存清除后 admin-auth 读不到快照即 401/403，与 /status 端点行为对齐；禁用同时吊销 Refresh Token）
        if (request.getStatus() != null && !request.getStatus().equals(existing.getStatus())) {
            tokenService.evictPermissionCache(id);
            if (Integer.valueOf(0).equals(request.getStatus())) {
                tokenService.invalidateUserRefreshTokens(id);
            }
        }
        log.info("更新用户结果: {}, id: {}", success ? "成功" : "失败", id);
        return success ? Result.success() : Result.error("更新失败");
    }

    @OperationLog(module = "用户管理", operation = "删除用户", description = "删除用户", isAudit = true, riskLevel = "HIGH", resourceType = "SYS_USER")
    @Operation(summary = "删除用户")
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody com.aidemo.api.admin.vo.IdSo body, HttpServletRequest httpRequest) {
        // 【等保2.0】按钮级权限二次校验
        // 操作人改走网关签名校验口径（COD-AUTH-01）
        Long id = body.getId();
        Long operatorId = requireButtonPermission(httpRequest, "user:delete");
        // 【SEC-016】删除用户属高危操作：已绑定 TOTP 的操作人必须携带有效动态码
        requireStepUpTotp(operatorId, body.getTotpCode());
        log.info("操作: 删除用户, id: {}, operatorId: {}", id, operatorId);
        // 超管/当前登录用户保护与级联清理在 Service 层完成
        boolean success = sysUserService.removeById(id, operatorId);
        if (success) {
            // 【等保2.0】删除用户后吊销其全部会话，账号立即失效
            tokenService.evictPermissionCache(id);
            tokenService.invalidateUserRefreshTokens(id);
        }
        log.info("删除用户结果: {}, id: {}", success ? "成功" : "失败", id);
        return success ? Result.success() : Result.error("删除失败");
    }

    @OperationLog(module = "用户管理", operation = "批量删除", description = "批量删除用户")
    @Operation(summary = "批量删除用户")
    @PostMapping("/batch-delete")
    public Result<Void> batchDelete(@Valid @RequestBody com.aidemo.api.admin.vo.SysUserBatchDeleteRequest request,
            HttpServletRequest httpRequest) {
        // 【等保2.0】按钮级权限二次校验
        // 操作人改走网关签名校验口径（COD-AUTH-01）
        Long operatorId = requireButtonPermission(httpRequest, "user:delete");
        // 【SEC-016】批量删除同属高危操作：已绑定 TOTP 的操作人必须携带有效动态码
        requireStepUpTotp(operatorId, request.getTotpCode());
        // 超管/当前登录用户保护与批量级联清理在 Service 层完成
        int count = sysUserService.batchDelete(request.getIds(), operatorId);
        // 【等保2.0】批量吊销被删除用户的会话
        request.getIds().forEach(id -> {
            tokenService.evictPermissionCache(id);
            tokenService.invalidateUserRefreshTokens(id);
        });
        log.info("批量删除用户完成, count={}", count);
        return Result.success();
    }

    @OperationLog(module = "用户管理", operation = "导出", description = "导出用户 xlsx（勾选或按筛选条件全量）")
    @Operation(summary = "导出用户")
    @PostMapping("/export")
    public byte[] export(@Valid @RequestBody com.aidemo.api.admin.vo.SysUserExportRequest request,
            jakarta.servlet.http.HttpServletResponse response,
            jakarta.servlet.http.HttpServletRequest httpRequest) throws java.io.IOException {
        // 等保越权整改：导出含个人信息，补按钮级权限校验（原实现缺失）
        // 操作人改走网关签名校验口径（COD-AUTH-01）
        requireButtonPermission(httpRequest, "user:export");
        // ids 非空=勾选导出；为空=按列表页筛选条件导出全部匹配用户（不分页）
        log.info("[export] 导出用户, ids={}, username={}, status={}, departmentId={}",
                request.getIds(), request.getUsername(), request.getStatus(), request.getDepartmentId());
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment;filename=" +
                java.net.URLEncoder.encode("用户数据.xlsx", java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20"));
        return sysUserImportService.exportUsers(request.getIds(), request.getUsername(),
                request.getStatus(), request.getDepartmentId());
    }

    @Operation(summary = "新人引导状态")
    // 首次登录弹出新人引导，完成后不再弹出
    @GetMapping("/guide/status")
    public Result<Boolean> guideStatus(@RequestHeader(value = "X-User-Id", required = false) String userId) {
        Long uid = parseUserId(userId);
        return Result.success(sysUserService.isGuideCompleted(uid));
    }

    @OperationLog(module = "用户管理", operation = "完成新人引导", description = "标记当前用户新人引导完成")
    @Operation(summary = "完成新人引导")
    @PostMapping("/guide/complete")
    public Result<Void> completeGuide(@RequestHeader(value = "X-User-Id", required = false) String userId) {
        Long uid = parseUserId(userId);
        sysUserService.completeGuide(uid);
        return Result.success();
    }

    // ── 个人信息自助接口（仅本人；身份一律取自网关签名头 X-User-Id，不接受请求体传 ID） ──────
    // 说明：这三个端点供所有登录用户使用（含无 user:* 权限的等保角色），
    // 故不做按钮级权限校验，授权边界由"只操作 X-User-Id 对应用户"决定；
    // admin-auth 的 AuthService 已把 /api/admin/user/profile 加入登录用户自助放行段。

    @Operation(summary = "查询本人资料")
    @PostMapping("/profile/current")
    public Result<SysUserVO> currentProfile(
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader) {
        Long userId = parseUserId(userIdHeader);
        return Result.success(SysUserVO.fromEntity(sysUserService.getSelfProfile(userId)));
    }

    @OperationLog(module = "个人信息", operation = "校验登录密码", description = "修改个人信息前的身份校验")
    @Operation(summary = "校验登录密码")
    @PostMapping("/profile/verify-password")
    public Result<Void> verifyProfilePassword(
            @Valid @RequestBody SysUserProfileVerifyRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader) {
        Long userId = parseUserId(userIdHeader);
        sysUserService.verifyProfilePassword(userId, request.getPassword());
        return Result.success();
    }

    @OperationLog(module = "个人信息", operation = "修改个人信息", description = "本人修改姓名/性别/手机号/邮箱")
    @Operation(summary = "修改本人资料")
    @PostMapping("/profile")
    public Result<SysUserVO> updateProfile(
            @Valid @RequestBody SysUserProfileUpdateRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader) {
        Long userId = parseUserId(userIdHeader);
        sysUserService.updateSelfProfile(userId, request);
        // 回传最新资料，前端据此刷新本地登录快照
        return Result.success(SysUserVO.fromEntity(sysUserService.getSelfProfile(userId)));
    }

    /** 解析网关传入的用户ID */
    private static Long parseUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new com.aidemo.common.exception.BusinessException(401, "未登录或缺少用户身份");
        }
        try {
            long parsed = Long.parseLong(userId);
        if (parsed <= 0) {
            throw new NumberFormatException();
        }
            return parsed;
        } catch (NumberFormatException e) {
            throw new com.aidemo.common.exception.BusinessException(401, "用户身份无效");
        }
    }

    /**
     * 【等保2.0】按钮级权限后端二次校验：网关仅按 api_path 前缀授权，
     * 同一 api_path 下的高危按钮操作（重置密码/删除/禁用）必须核对具体权限编码，
     * 防止仅有查看权限的账号调用高危接口（前端 hasPermission 只是展示控制，不构成访问控制）。
     *
     * @return 操作人ID
     * // COD-AUTH-01：入参改 HttpServletRequest，
     * 操作人经 ServletRequestUtil 网关签名校验口径解析（内网直连伪造身份头无法通过）
     */
    private Long requireButtonPermission(HttpServletRequest request, String permCode) {
        // SEC-005：私有实现收敛到共享 ButtonPermissionChecker（判定口径不变）
        return buttonPermissionChecker.require(request, permCode);
    }

    /** 【等保2.0】超级管理员(id=1)的高危变更仅允许其本人操作，防止横向接管内置账号 */
    private void protectSuperAdmin(Long targetUserId, Long operatorId, String action) {
        if (Long.valueOf(1L).equals(targetUserId) && !Long.valueOf(1L).equals(operatorId)) {
            log.warn("【等保2.0】超管保护: operatorId={} 尝试对超管账号 {}", operatorId, action);
            throw new com.aidemo.common.exception.BusinessException(403, "不允许对超级管理员执行该操作");
        }
    }

    /**
     * 【等保2.0】角色/角色组改绑提权校验。
     * <p> 语义修正：
     * <ul>
     *   <li>roleIds 空（null=不触碰角色；空串/空白=清空全部角色，与 Service 全量覆盖语义一致）——
     *       只有 null 才跳过；空串在"当前持有角色非空"时同样视为实际变更并走完整越权检查
     *       （旧实现因 `isBlank()` 提前返回，凭 user:edit 即可无检查清空任意用户全部角色）；</li>
     *   <li>groupIds 纳入同口径越权检查：目标组授予的角色不得包含超管角色（roleId=1），
     *       除非操作人本人是超管；目标角色（直授）∪ 目标组授予角色还需通过互斥矩阵。</li>
     * </ul>
     * 变更需 role:assign-user 权限；【SEC-011】互斥校验；【SEC-016】改绑需 step-up 双因素。
     */
    private void requireRoleAssignPermission(Long operatorId, Long targetUserId,
                                             String roleIds, String groupIds, String totpCode) {
        boolean roleChange = roleIds != null
                && !normalizeRoleIds(sysUserService.getRoleIdsCsv(targetUserId)).equals(normalizeRoleIds(roleIds));
        boolean groupChange = groupIds != null && !normalizeRoleIds(
                joinCsv(sysRoleGroupService.getUserGroupIds(targetUserId))).equals(normalizeRoleIds(groupIds));
        if (!roleChange && !groupChange) {
            return;
        }
        if (!tokenService.hasPermissionCode(operatorId, "role:assign-user")) {
            log.warn("【等保2.0】越权拦截: operatorId={} 无 role:assign-user 权限却尝试改绑用户角色/角色组", operatorId);
            throw new com.aidemo.common.exception.BusinessException(403, "无分配角色的权限");
        }
        if (roleChange) {
            boolean grantsSuperAdmin = java.util.Arrays.stream(roleIds.split(","))
                    .map(String::trim)
                    .anyMatch("1"::equals);
            if (grantsSuperAdmin && !Long.valueOf(1L).equals(operatorId)) {
                log.warn("【等保2.0】越权拦截: operatorId={} 尝试分配超级管理员角色", operatorId);
                throw new com.aidemo.common.exception.BusinessException(403, "不允许分配超级管理员角色");
            }
            // 【SEC-011】目标角色全量集合互斥校验（update 的 roleIds 为最终态全量覆盖）
            checkRoleMutexForTargetSet(operatorId, targetUserId, roleIds);
        }
        if (groupChange) {
            checkGroupGrantedRoles(operatorId, groupIds);
        }
        // 【SEC-016】角色/角色组改绑属提权路径：已绑定 TOTP 的操作人必须携带有效动态码
        requireStepUpTotp(operatorId, totpCode);
    }

    /**
     * 角色组授予角色越权检查（syncUserGroups 前置校验）：
     * 目标组授予的角色不得高于操作人——本 RBAC 无角色层级，按与直授 roleIds 相同口径落为
     * "不得包含超管角色（roleId=1），除非操作人本人是超管"；并校验"目标直授角色 ∪ 组授予角色"
     * 不命中互斥矩阵（组授予同样是用户最终生效角色，绕过矩阵即绕过三权分立）。
     * 组→角色解析走 SysRoleGroupService 批量查询，不循环打库。
     */
    private void checkGroupGrantedRoles(Long operatorId, String groupIds) {
        List<Long> targetGroupIds = java.util.Arrays.stream(groupIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> {
                    try {
                        return Long.valueOf(s);
                    } catch (NumberFormatException e) {
                        return null;
                    }
                })
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (targetGroupIds.isEmpty()) {
            return; // 清空角色组：无新增授予面，role:assign-user + step-up 已在入口覆盖
        }
        // 组→角色解析：单条 IN 查询（COD-AUTH-03，禁循环内打库）
        Set<Long> grantedRoleIds = new java.util.HashSet<>(
                sysRoleGroupService.getGroupGrantedRoleIds(targetGroupIds));
        if (grantedRoleIds.isEmpty()) {
            return;
        }
        if (grantedRoleIds.contains(1L) && !Long.valueOf(1L).equals(operatorId)) {
            log.warn("【等保2.0】越权拦截: operatorId={} 尝试通过角色组 {} 授予超级管理员角色",
                    operatorId, targetGroupIds);
            throw new com.aidemo.common.exception.BusinessException(403, "角色组内含超级管理员角色，不允许分配");
        }
        // 互斥矩阵：组授予角色同样构成用户最终生效角色，命中互斥组即绕过三权分立
        if (roleMutexPolicy.getGroupSpecs().isEmpty()) {
            return;
        }
        java.util.Map<Long, String> codeById = sysRoleService.getRoleCodesByIds(grantedRoleIds);
        String conflictGroup = roleMutexPolicy.findConflictingGroup(codeById.values());
        if (conflictGroup != null) {
            log.warn("【SEC-011】角色互斥拦截: operatorId={} 分配的角色组授予角色命中互斥组 [{}]", operatorId, conflictGroup);
            throw new com.aidemo.common.exception.BusinessException(403, "所选角色组与用户角色存在互斥约束，无法保存");
        }
    }

    /**
     * 【SEC-011】目标角色集合互斥校验：update 的 roleIds 为该用户最终角色全量集合，
     * 解析 role_code 后任一互斥组内出现 ≥2 个角色即拒绝（403，文案不含角色明细）。
     */
    private void checkRoleMutexForTargetSet(Long operatorId, Long targetUserId, String roleIds) {
        if (roleMutexPolicy.getGroupSpecs().isEmpty()) {
            return;
        }
        List<Long> targetRoleIds = java.util.Arrays.stream(roleIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> {
                    try {
                        return Long.valueOf(s);
                    } catch (NumberFormatException e) {
                        return null;
                    }
                })
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (targetRoleIds.size() < 2) {
            return;
        }
        java.util.Map<Long, String> codeById = sysRoleService.getRoleCodesByIds(targetRoleIds);
        String conflictGroup = roleMutexPolicy.findConflictingGroup(codeById.values());
        if (conflictGroup != null) {
            log.warn("【SEC-011】角色互斥拦截: operatorId={} 修改用户 {} 目标角色集合命中互斥组 [{}]",
                    operatorId, targetUserId, conflictGroup);
            throw new com.aidemo.common.exception.BusinessException(403, "所选角色组合存在互斥约束，无法保存");
        }
    }

    /**
     * 【SEC-016】高危操作 step-up 双因素鉴别：实现见 {@code support/StepUpTotpGuard}
     * （已绑定 TOTP 的操作人必须携带有效动态码；未绑定放行并告警，渐进式强制）。
     */
    private void requireStepUpTotp(Long operatorId, String totpCode) {
        stepUpTotpGuard.require(operatorId, totpCode);
    }

    /** 角色ID串归一化（去空、排序），用于判断是否真的发生变更 */
    private static String normalizeRoleIds(String csv) {
        if (csv == null || csv.isBlank()) {
            return "";
        }
        return java.util.Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .sorted()
                .collect(java.util.stream.Collectors.joining(","));
    }

    @OperationLog(module = "用户管理", operation = "修改密码", description = "修改密码")
    @Operation(summary = "修改密码")
    @PostMapping("/password")
    public Result<Void> changePassword(
            @Valid @RequestBody SysUserPasswordRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String operatorIdHeader) {
        // 【等保2.0】越权整改：本接口仅允许修改本人密码；管理员重置他人密码须走 /reset-password（带 user:reset-password 权限）
        Long id = request.getId();
        Long operatorId = parseUserId(operatorIdHeader);
        if (!operatorId.equals(id)) {
            log.warn("【等保2.0】越权拦截: operatorId={} 尝试修改他人密码 userId={}", operatorId, id);
            throw new com.aidemo.common.exception.BusinessException(403, "仅允许修改本人密码");
        }
        log.info("操作: 修改密码, userId: {}, operatorId: {}", id, operatorId);

        // 【等保2.0】密码复杂度校验（Controller层双重校验，Service层已有校验）
        PasswordValidator.ValidationResult pwdResult = PasswordValidator.validate(request.getNewPassword());
        if (!pwdResult.isValid()) {
            return Result.error(pwdResult.getMessage());
        }

        boolean success = sysUserService.changePassword(id, request.getOldPassword(), request.getNewPassword());
        log.info("修改密码结果: {}, userId: {}", success ? "成功" : "失败", id);
        if (success) {
            // 【等保2.0】密码变更后吊销该用户全部会话（权限缓存+Refresh Token），强制重新认证
            tokenService.evictPermissionCache(id);
            tokenService.invalidateUserRefreshTokens(id);
        }
        return success ? Result.success() : Result.error("修改密码失败");
    }

    @OperationLog(module = "用户管理", operation = "重置密码", description = "重置密码(管理员操作，系统生成)", isAudit = true, riskLevel = "HIGH", resourceType = "SYS_USER")
    @Operation(summary = "重置密码(管理员操作，系统生成)", description = "后端生成强随机密码并加密落库，明文仅在本次响应返回一次，供管理员弹窗展示给用户")
    @PostMapping("/reset-password")
    public Result<String> resetPassword(
            @Valid @RequestBody SysUserResetPasswordRequest request,
            HttpServletRequest httpRequest) {
        // 【等保2.0】按钮级权限二次校验：仅授予 user:reset-password 的账号可执行
        // 操作人改走网关签名校验口径（COD-AUTH-01）
        Long id = request.getId();
        Long operatorId = requireButtonPermission(httpRequest, "user:reset-password");
        protectSuperAdmin(id, operatorId, "重置密码");
        // 【SEC-016】重置他人密码属高危操作：已绑定 TOTP 的操作人必须携带有效动态码
        requireStepUpTotp(operatorId, request.getTotpCode());
        log.info("操作: 重置密码, userId: {}, operatorId: {}", id, operatorId);
        // 系统生成模式：后端生成强随机密码（用户不再输入），完整流程下沉 Service
        // 系统生成+明文一次性返回
        String generatedPassword = sysUserService.resetPasswordWithGenerated(id);
        // 【等保2.0】重置密码后吊销目标用户全部会话，旧凭据立即失效
        tokenService.evictPermissionCache(id);
        tokenService.invalidateUserRefreshTokens(id);
        // 生成的新密码明文仅在本次响应返回一次（前端弹窗展示）；日志禁止打印
        log.info("重置密码结果: 成功(系统生成), userId: {}", id);
        return Result.success(generatedPassword);
    }

    @OperationLog(module = "用户管理", operation = "修改用户状态", description = "启用/禁用用户", isAudit = true, riskLevel = "MEDIUM", resourceType = "SYS_USER")
    @Operation(summary = "启用/禁用用户")
    @PostMapping("/status")
    public Result<Void> updateStatus(
            @Valid @RequestBody SysUserStatusRequest request,
            HttpServletRequest httpRequest) {
        // 【等保2.0】按钮级权限二次校验
        // 操作人改走网关签名校验口径（COD-AUTH-01）
        Long id = request.getId();
        Long operatorId = requireButtonPermission(httpRequest, "user:status");
        protectSuperAdmin(id, operatorId, "启用/禁用");
        log.info("操作: 启用/禁用用户, id: {}, status: {}, operatorId: {}", id, request.getStatus(), operatorId);
        // 业务流程下沉到 Service
        sysUserService.updateStatus(id, request.getStatus());
        // 【等保2.0】禁用用户立即吊销其全部会话：权限缓存清除后网关按最小权限拒绝，
        // Refresh Token 同步吊销，防止被禁用账号在 Token 有效期内继续访问
        if (Integer.valueOf(0).equals(request.getStatus())) {
            tokenService.evictPermissionCache(id);
            tokenService.invalidateUserRefreshTokens(id);
        }
        log.info("启用/禁用用户结果: 成功, id: {}, status: {}", id, request.getStatus());
        return Result.success();
    }

    /**
     * 获取客户端IP地址
     */
    private String getClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String headerIp = firstValidIp(
                request.getHeader("X-Forwarded-For"),
                request.getHeader("Proxy-Client-IP"),
                request.getHeader("WL-Proxy-Client-IP"));
        // 头部链全部无效时回退 TCP 对端地址（保持原实现语义：remoteAddr 不再二次校验）
        String ip = headerIp != null ? headerIp : request.getRemoteAddr();
        return trimToFirstHop(ip);
    }

    /** 依序取第一个非空且非 unknown 的候选 IP（S1541 收口：三段重复守卫收进循环） */
    private static String firstValidIp(String... candidates) {
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isEmpty() && !IP_UNKNOWN.equalsIgnoreCase(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    /** 多级代理链取第一跳（最左为最初客户端） */
    private static String trimToFirstHop(String ip) {
        if (ip != null && ip.contains(",")) {
            return ip.split(",")[0].trim();
        }
        return ip;
    }
}
