//@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.entity.SysMessage;
import com.aidemo.api.admin.service.SysMessageService;
import com.aidemo.api.admin.support.ButtonPermissionChecker;
import com.aidemo.api.admin.vo.IdSo;
import com.aidemo.api.admin.vo.SysMessageDeleteSo;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 系统消息接口（系统模块-系统消息页面：每人只能看到自己的消息）
 *
 * <p>身份取网关注入的 X-User-Id 头（网关已剥离外部伪造的同名头）；
 * 缺失时拒绝而非降级，避免无主查询。</p>
 */
@Slf4j
@Tag(name = "系统消息", description = "系统消息查看与已读管理（每人只看自己的）")
@RestController
@RequestMapping("/api/admin/message")
@RequiredArgsConstructor
public class SysMessageController {

    private final SysMessageService sysMessageService;
    private final ButtonPermissionChecker buttonPermissionChecker;

    @Operation(summary = "分页查询我的消息")
    @OperationLog(module = "系统消息", operation = "分页查询", description = "查询当前用户系统消息")
    @GetMapping("/page")
    public Result<PageResult<SysMessage>> page(
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
            @RequestParam(required = false) Integer readFlag,
            @RequestParam(required = false) String msgType,
            @RequestParam(required = false) String refType,
            @RequestParam(required = false) Boolean excludeRestart,
            @RequestParam(required = false) Boolean unexpired,
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "10") Integer pageSize) {
        Long userId = requireUserId(userIdHeader);
        //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S107 参数打包
        var filter = new com.aidemo.api.admin.vo.SysMessagePageFilter(
                userId, readFlag, msgType, refType, excludeRestart, unexpired);
        return Result.success(sysMessageService.page(filter, pageNum, pageSize));
    }

    @Operation(summary = "我的未读数")
    @OperationLog(module = "系统消息", operation = "未读数", description = "查询当前用户未读消息数")
    @GetMapping("/unread-count")
    public Result<Integer> unreadCount(
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader) {
        Long userId = requireUserId(userIdHeader);
        return Result.success(sysMessageService.countUnread(userId));
    }

    @Operation(summary = "标记单条已读")
    @OperationLog(module = "系统消息", operation = "标记已读", description = "标记当前用户一条消息已读")
    @PostMapping("/read")
    public Result<Void> markRead(
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
            @Valid @RequestBody IdSo so) {
        Long userId = requireUserId(userIdHeader);
        sysMessageService.markRead(userId, so.getId());
        return Result.success();
    }

    @Operation(summary = "全部标记已读")
    @OperationLog(module = "系统消息", operation = "全部已读", description = "标记当前用户全部消息已读")
    @PostMapping("/read-all")
    public Result<Void> markAllRead(
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader) {
        Long userId = requireUserId(userIdHeader);
        sysMessageService.markAllRead(userId);
        return Result.success();
    }

    @Operation(summary = "删除消息（勾选删除 / 行内单条删除）")
    @OperationLog(module = "系统消息", operation = "删除", description = "删除当前用户勾选的系统消息")
    @PostMapping("/delete")
    public Result<Integer> delete(HttpServletRequest request,
            @Valid @RequestBody SysMessageDeleteSo so) {
        // 删自己的消息不等于人人可删：按钮权限码二次校验，前端 hasPermission 只控制按钮展示
        Long userId = buttonPermissionChecker.require(request, "sys-message:delete");
        return Result.success(sysMessageService.deleteBatch(userId, so.getIds()));
    }

    @Operation(summary = "清空消息（当前用户全部消息）")
    @OperationLog(module = "系统消息", operation = "清空", description = "清空当前用户的全部系统消息")
    @PostMapping("/clear")
    public Result<Integer> clear(HttpServletRequest request) {
        Long userId = buttonPermissionChecker.require(request, "sys-message:clear");
        return Result.success(sysMessageService.clearAll(userId));
    }

    private Long requireUserId(String userIdHeader) {
        if (userIdHeader == null || userIdHeader.isBlank()) {
            throw new BusinessException("未获取到当前用户身份，请重新登录");
        }
        try {
            return Long.parseLong(userIdHeader.trim());
        } catch (NumberFormatException e) {
            throw new BusinessException("用户身份头格式非法");
        }
    }
}
