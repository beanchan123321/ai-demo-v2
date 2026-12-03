package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.service.SysDepartmentService;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 内部组织行级范围接口：供 ontology-service 等内部微服务解析用户可见部门范围。
 */
@Slf4j
@RestController
@RequestMapping("/internal/org")
@RequiredArgsConstructor
public class InternalOrgController {

    private final SysDepartmentService departmentService;

    /**
     * 查询指定用户的可见部门 ID 列表（含下级子部门；超管返回全量部门）。
     */
    @PostMapping("/user-scope")
    public Result<Map<String, Object>> userScope(HttpServletRequest request,
                                                 @RequestBody(required = false) Map<String, Object> body) {
        if (!InternalAuthToken.isExplicitlyDisabled()
                && !InternalAuthToken.matches(request.getHeader("X-Internal-Token"))) {
            throw new BusinessException(403, "非法内部调用令牌");
        }
        Long operatorId = ServletRequestUtil.getOperatorId(request);
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(401, "身份签名缺失或无效");
        }
        ServletRequestUtil.getTrustedTenantId(request, 1L);

        Long targetUserId = parseUserId(body);
        if (targetUserId == null || targetUserId <= 0) {
            targetUserId = operatorId;
        }
        List<Long> deptIds = departmentService.getVisibleDepartmentIds(targetUserId);
        return Result.success(Map.of("deptIds", deptIds));
    }

    private Long parseUserId(Map<String, Object> body) {
        if (body == null || body.get("userId") == null) {
            return null;
        }
        Object raw = body.get("userId");
        if (raw instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(400, "userId 非法");
        }
    }
}
