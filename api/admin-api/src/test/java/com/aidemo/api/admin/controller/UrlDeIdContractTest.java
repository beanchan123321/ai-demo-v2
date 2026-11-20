//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - 构造器适配：SysRoleController 移除未用 tokenService 依赖
//@AI-GEN:2026-11-15 [MOD] by [GLM] CHB - 2026-11-15 FIX 回归适配：ButtonPermissionChecker.require 入参改 HttpServletRequest（网关签名口径，COD-AUTH-01）；SysMenuController/SysRoleController 构造器新增 StepUpTotpGuard
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.entity.SysMenu;
import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.service.CaptchaService;
import com.aidemo.api.admin.service.SysDepartmentService;
import com.aidemo.api.admin.service.SysMenuService;
import com.aidemo.api.admin.service.SysPermissionService;
import com.aidemo.api.admin.service.SysRoleGroupService;
import com.aidemo.api.admin.service.SysRoleService;
import com.aidemo.api.admin.service.SysUserImportService;
import com.aidemo.api.admin.service.SysUserService;
import com.aidemo.api.admin.service.TokenService;
import com.aidemo.api.admin.service.TotpService;
import com.aidemo.api.admin.support.ButtonPermissionChecker;
import com.aidemo.api.admin.support.RoleMutexPolicy;
import com.aidemo.api.admin.support.StepUpTotpGuard;
import com.aidemo.api.admin.vo.SysMenuVO;
import com.aidemo.api.admin.vo.SysPermissionVO;
import com.aidemo.api.admin.vo.SysRoleGroupDetailVO;
import com.aidemo.api.admin.vo.SysRoleDetailVO;
import com.aidemo.api.admin.vo.SysUserPageQuery;
import com.aidemo.api.admin.vo.SysUserVO;
import com.aidemo.common.handler.GlobalExceptionHandler;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * admin-api「URL 去 ID」契约回归（契约 .deploy26/CONTRACT-URL-DEID.md，Wave B）：
 * <ul>
 *   <li>16 个含 ID 类参数的 GET 端点翻转为 POST + JSON body——旧 GET 一律不再映射（404）；</li>
 *   <li>role/menus、role/permissions、role/users 读端点因既有 POST（分配语义）占用同路径，
 *       改子路径 /menus/query、/permissions/query、/users/query（api_path /api/admin/role 裸路径前缀匹配覆盖）；</li>
 *   <li>page 类查询对象（user/page、role/page、role-group/page、permission/page，均含 ID 类字段
 *       departmentId/deptId/menuId）改 @RequestBody，类不变；</li>
 *   <li>豁免端点（menu/tree、menu/current、menu/list、role/list、role-group/list、permission/list、
 *       message/page、user/captcha、user/guide/status、dept/tree、dept/list、模板下载、Totp status）
 *       保持 GET。</li>
 * </ul>
 * api_path 覆盖核对：/api/admin/user、/api/admin/role、/api/admin/menu、/api/admin/permission、
 * /api/admin/dept、/api/admin/role-group（init.sql 526-563 裸路径条目）——方法无关，零种子改动。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("admin-api URL去ID 契约：GET→POST 翻转与旧 GET 删除")
class UrlDeIdContractTest {

    @Mock private SysMenuService sysMenuService;
    @Mock private SysDepartmentService departmentService;
    @Mock private SysRoleService sysRoleService;
    @Mock private SysRoleGroupService sysRoleGroupService;
    @Mock private SysPermissionService sysPermissionService;
    @Mock private SysUserService sysUserService;
    @Mock private TokenService tokenService;
    @Mock private SysUserImportService sysUserImportService;
    @Mock private CaptchaService captchaService;
    @Mock private TotpService totpService;
    @Mock private ButtonPermissionChecker buttonPermissionChecker;
    @Mock private RoleMutexPolicy roleMutexPolicy;
    @Mock private StepUpTotpGuard stepUpTotpGuard;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = JsonMapperFactory.create();

    @BeforeEach
    void setUp() {
        //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB 构造器适配：menu/role 控制器新增 StepUpTotpGuard 依赖
        SysMenuController menuController = new SysMenuController(sysMenuService, buttonPermissionChecker, stepUpTotpGuard);
        SysDepartmentController deptController = new SysDepartmentController(departmentService, buttonPermissionChecker);
        SysRoleController roleController = new SysRoleController(sysRoleService,
                buttonPermissionChecker, stepUpTotpGuard);
        SysRoleGroupController roleGroupController = new SysRoleGroupController(sysRoleGroupService, buttonPermissionChecker);
        SysPermissionController permissionController = new SysPermissionController(sysPermissionService, buttonPermissionChecker);
        SysUserController userController = new SysUserController(sysUserService, tokenService, sysRoleGroupService,
                sysRoleService, sysUserImportService, captchaService, totpService, departmentService,
                buttonPermissionChecker, roleMutexPolicy, stepUpTotpGuard);
        mockMvc = MockMvcBuilders.standaloneSetup(
                        menuController, deptController, roleController, roleGroupController,
                        permissionController, userController)
                .setControllerAdvice(new GlobalExceptionHandler(null, JsonMapperFactory.create()))
                .build();
    }

    /** 全部被翻转端点的旧 GET 形态：一律应 404（方法不支持/无映射），ID 不再出现在 URL */
    static Stream<String> flippedLegacyGetUrls() {
        return Stream.of(
                "/api/admin/menu/detail?id=1",
                "/api/admin/dept/detail?id=1",
                "/api/admin/role/page?pageNum=1&pageSize=10&deptId=1",
                "/api/admin/role/detail?id=1",
                "/api/admin/role/baseDetail?id=1",
                "/api/admin/role/menus?id=1",
                "/api/admin/role/permissions?id=1",
                "/api/admin/role/users?id=1",
                "/api/admin/role-group/page?pageNum=1&pageSize=10",
                "/api/admin/role-group/detail?id=1",
                "/api/admin/permission/page?pageNum=1&pageSize=10",
                "/api/admin/permission/menu?menuId=1",
                "/api/admin/permission/detail?id=1",
                "/api/admin/user/page?pageNum=1&pageSize=10",
                "/api/admin/user/detail?id=1",
                "/api/admin/user/vo?id=1");
    }

    @ParameterizedTest(name = "[{index}] 旧 GET 已删除：{0}")
    @DisplayName("全部被翻转端点：旧 GET 一律 404（方法不支持），ID 不再出现在 URL")
    @MethodSource("flippedLegacyGetUrls")
    void legacyGetShouldBeGone(String url) throws Exception {
        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404));
    }

    @Test
    @DisplayName("POST /menu/detail：body {id} 命中菜单详情")
    void menuDetailByPostBody() throws Exception {
        when(sysMenuService.getById(1L)).thenReturn(new SysMenu());
        mockMvc.perform(post("/api/admin/menu/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(sysMenuService).getById(1L);
    }

    @Test
    @DisplayName("POST /role/detail、/role/baseDetail：body {id}")
    void roleDetailByPostBody() throws Exception {
        when(sysRoleService.getRoleDetail(2L)).thenReturn(new SysRoleDetailVO());
        mockMvc.perform(post("/api/admin/role/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(sysRoleService).getRoleDetail(2L);
    }

    @Test
    @DisplayName("POST /role/menus/query：body {id}（冲突改径），旧 GET /menus 已删除")
    void roleMenusQueryByPostBody() throws Exception {
        when(sysRoleService.getRoleMenuIds(2L)).thenReturn(List.of(10L, 11L));
        mockMvc.perform(post("/api/admin/role/menus/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(sysRoleService).getRoleMenuIds(2L);
    }

    @Test
    @DisplayName("POST /role/permissions/query：body {id}（冲突改径），权限 ID 字符串化口径不变")
    void rolePermissionsQueryByPostBody() throws Exception {
        when(sysRoleService.getRolePermissionIdsAsStrings(2L)).thenReturn(List.of("100", "101"));
        mockMvc.perform(post("/api/admin/role/permissions/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(sysRoleService).getRolePermissionIdsAsStrings(2L);
    }

    @Test
    @DisplayName("POST /role/users/query：body {id} + role:assign-user 按钮校验保留（冲突改径）")
    void roleUsersQueryByPostBody() throws Exception {
        when(sysRoleService.getRoleUserIds(2L)).thenReturn(List.of(7L));
        mockMvc.perform(post("/api/admin/role/users/query")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB checker 入参改 HttpServletRequest（网关签名口径）
        verify(buttonPermissionChecker).require(any(HttpServletRequest.class), eq("role:assign-user"));
        verify(sysRoleService).getRoleUserIds(2L);
    }

    @Test
    @DisplayName("POST /role/page：body {pageNum,pageSize,deptId}（查询对象类不变，无 @Valid 校验分组触发）")
    void rolePageByPostBody() throws Exception {
        when(sysRoleService.pageRoles(1, 10, null, 5L))
                .thenReturn(PageResult.of(List.of(), 0L, 1, 10));
        mockMvc.perform(post("/api/admin/role/page")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pageNum\":1,\"pageSize\":10,\"deptId\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(sysRoleService).pageRoles(1, 10, null, 5L);
    }

    @Test
    @DisplayName("POST /role-group/detail：body {id}")
    void roleGroupDetailByPostBody() throws Exception {
        when(sysRoleGroupService.getDetail(3L)).thenReturn(new SysRoleGroupDetailVO());
        mockMvc.perform(post("/api/admin/role-group/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(sysRoleGroupService).getDetail(3L);
    }

    @Test
    @DisplayName("POST /permission/menu：body {menuId}（新 MenuIdSo，字段名与原 query 一致）")
    void permissionByMenuIdByPostBody() throws Exception {
        when(sysPermissionService.getByMenuId(4L)).thenReturn(List.of());
        mockMvc.perform(post("/api/admin/permission/menu")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"menuId\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(sysPermissionService).getByMenuId(4L);
    }

    @Test
    @DisplayName("POST /permission/menu：body 缺 menuId → 400（@NotNull 生效）")
    void permissionByMenuIdMissingShould400() throws Exception {
        mockMvc.perform(post("/api/admin/permission/menu")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
        verify(sysPermissionService, never()).getByMenuId(any());
    }

    @Test
    @DisplayName("POST /permission/detail：body {id}")
    void permissionDetailByPostBody() throws Exception {
        when(sysPermissionService.getById(5L)).thenReturn(new com.aidemo.api.admin.entity.SysPermission());
        mockMvc.perform(post("/api/admin/permission/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(sysPermissionService).getById(5L);
    }

    @Test
    @DisplayName("POST /user/detail：body {id} + user:view 按钮校验保留；非本人非超管出参脱敏口径不变")
    void userDetailByPostBody() throws Exception {
        when(sysUserService.getById(6L)).thenReturn(new SysUser());
        mockMvc.perform(post("/api/admin/user/detail")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":6}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB checker 入参改 HttpServletRequest（网关签名口径）
        verify(buttonPermissionChecker).require(any(HttpServletRequest.class), eq("user:view"));
        verify(sysUserService).getById(6L);
    }

    @Test
    @DisplayName("POST /user/vo：body {id} + user:edit 按钮校验保留")
    void userVoByPostBody() throws Exception {
        when(sysUserService.getById(6L)).thenReturn(new SysUser());
        mockMvc.perform(post("/api/admin/user/vo")
                        .header("X-User-Id", "42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":6}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB checker 入参改 HttpServletRequest（网关签名口径）
        verify(buttonPermissionChecker).require(any(HttpServletRequest.class), eq("user:edit"));
    }

    @Test
    @DisplayName("POST /user/page：body {pageNum,pageSize,departmentId}（查询对象类不变）")
    void userPageByPostBody() throws Exception {
        when(sysUserService.pageUsers(anyInt(), anyInt(), any(), any(), any()))
                .thenReturn(PageResult.of(List.of(), 0L, 1, 10));
        when(sysUserService.getRoleIdsCsvByUserIds(any())).thenReturn(java.util.Map.of());
        SysUserPageQuery query = new SysUserPageQuery();
        query.setPageNum(1);
        query.setPageSize(10);
        query.setDepartmentId(9L);
        mockMvc.perform(post("/api/admin/user/page")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(query)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(sysUserService).pageUsers(1, 10, null, null, 9L);
    }

    @Test
    @DisplayName("POST /dept/detail：body {id}")
    void deptDetailByPostBody() throws Exception {
        when(departmentService.getById(8L)).thenReturn(new com.aidemo.api.admin.entity.SysDepartment());
        mockMvc.perform(post("/api/admin/dept/detail")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":8}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(departmentService).getById(8L);
    }

    @Test
    @DisplayName("豁免端点保持 GET：menu/tree、menu/current、role/list（契约豁免清单抽查）")
    void exemptEndpointsStayGet() throws Exception {
        when(sysMenuService.getMenuTree()).thenReturn(List.of());
        when(sysMenuService.getCurrentUserMenuTree()).thenReturn(List.of());
        when(sysRoleService.listAll()).thenReturn(List.of());
        mockMvc.perform(get("/api/admin/menu/tree"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(get("/api/admin/menu/current"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(get("/api/admin/role/list"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(sysMenuService).getMenuTree();
        verify(sysMenuService).getCurrentUserMenuTree();
        verify(sysRoleService).listAll();
    }
}
