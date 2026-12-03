// 系统配置 Controller：公开读取 + 管理端读写 + 构建信息
// 按钮级校验改传 HttpServletRequest（网关签名口径 ServletRequestUtil，COD-AUTH-01），不再解析原始 X-User-Id
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.service.SysConfigService;
import com.aidemo.api.admin.support.ButtonPermissionChecker;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.util.HashMap;
import java.util.Map;

/**
 * 系统配置接口。
 *
 * <p>两个面：/config/public 免鉴权（网关白名单，登录前读取系统名称/版本/版权）；
 * 管理端列表与保存走常规鉴权 + 按钮级二次校验（sys-config:edit）。</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/config")
@RequiredArgsConstructor
public class SysConfigController {

    private final SysConfigService sysConfigService;
    private final ButtonPermissionChecker buttonPermissionChecker;
    /** jar 未带 build-info.properties（本地 IDE 直跑）时为 null，构建信息降级为空 */
    private final ObjectProvider<BuildProperties> buildProperties;

    /** 公开配置 + 后端构建信息（登录页/关于弹窗用；免鉴权，白名单路径） */
    @GetMapping("/public")
    public Result<Map<String, Object>> publicConfig() {
        Map<String, Object> data = new HashMap<>();
        data.put("configs", sysConfigService.getPublicMap());
        data.put("build", buildInfoMap());
        return Result.success(data);
    }

    /** 管理端全量配置（含非公开键） */
    @GetMapping
    public Result<Map<String, Object>> list() {
        Map<String, Object> data = new HashMap<>();
        Map<String, String> all = new HashMap<>();
        sysConfigService.listAll().forEach(c -> all.put(c.getConfigKey(), c.getConfigValue()));
        data.put("configs", all);
        data.put("build", buildInfoMap());
        return Result.success(data);
    }

    /** 批量保存（按钮级二次校验 + 操作审计） */
    @OperationLog(module = "系统配置", operation = "编辑", description = "保存系统名称/版本/版权等配置", isAudit = true, riskLevel = "HIGH", resourceType = "SYS_CONFIG")
    // PUT→POST：网关 11.1 起默认方法白名单不含 PUT（与全仓 URL去ID 的 POST 风格一致）
    @PostMapping
    public Result<Void> save(@RequestBody Map<String, String> values, HttpServletRequest request) {
        // 操作人改走网关签名校验口径（COD-AUTH-01）
        Long operatorId = buttonPermissionChecker.require(request, "sys-config:edit");
        sysConfigService.saveAll(values, operatorId);
        return Result.success();
    }

    /**
     * 上传系统 Logo（multipart/form-data，字段 file）：校验后转 data URL 写入 system.logo，返回 {url}。
     *
     * <p>入参取 MultipartHttpServletRequest 而非 MultipartFile：{@code @OperationLog} 切面会把方法入参
     * 整体 JSON 化，MultipartFile#getBytes() 会把图片内容以 base64 写进操作日志；Servlet 请求对象在切面中
     * 被排除，这样既保留操作审计，又不把文件内容落到日志。文件缺失/为空由 Service 统一按 400 拒绝。</p>
     */
    @OperationLog(module = "系统配置", operation = "编辑", description = "上传系统 Logo", isAudit = true, riskLevel = "MEDIUM", resourceType = "SYS_CONFIG")
    @PostMapping("/logo")
    public Result<Map<String, String>> uploadLogo(MultipartHttpServletRequest request) {
        Long operatorId = buttonPermissionChecker.require(request, "sys-config:edit");
        MultipartFile file = request.getFile("file");
        return Result.success(Map.of("url", sysConfigService.uploadLogo(file, operatorId)));
    }

    /** 构建信息：版本取 pom（build-info 注入），构建时间为产物生成时刻 */
    private Map<String, Object> buildInfoMap() {
        Map<String, Object> build = new HashMap<>();
        BuildProperties props = buildProperties.getIfAvailable();
        if (props != null) {
            build.put("version", props.getVersion());
            // Boot 4 BuildProperties.getTime() 返回 Instant
            java.time.Instant t = props.getTime();
            build.put("time", t == null ? null : t.toString());
        } else {
            build.put("version", null);
            build.put("time", null);
        }
        return build;
    }
}
