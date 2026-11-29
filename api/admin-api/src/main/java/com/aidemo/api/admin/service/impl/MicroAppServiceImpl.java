// 微应用注册中心实现：契约校验集中在服务层，保证 Controller 薄且错误码统一（BusinessException=500）
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysMicroApp;
import com.aidemo.api.admin.mapper.SysMicroAppMapper;
import com.aidemo.api.admin.service.MicroAppService;
import com.aidemo.api.admin.vo.MicroAppQuery;
import com.aidemo.api.admin.vo.MicroAppRequest;
import com.aidemo.api.admin.vo.MicroAppVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.PageBounds;
import com.aidemo.common.util.SqlLikeEscape;
import com.aidemo.common.util.TimeZones;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 微应用注册中心服务实现。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MicroAppServiceImpl implements MicroAppService {

    /** appCode：小写字母开头，2-32 位，仅小写字母/数字/中划线（与前端校验一致） */
    private static final Pattern APP_CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9-]{1,31}$");
    /** entryUrl：/micro/&lt;appCode&gt;/remoteEntry.js */
    private static final Pattern ENTRY_URL_PATTERN = Pattern.compile("^/micro/[a-z0-9-]+/remoteEntry\\.js$");
    /** routePrefix：/ 开头，仅小写字母/数字/中划线 */
    private static final Pattern ROUTE_PREFIX_PATTERN = Pattern.compile("^/[a-z0-9-]+$");
    /** version：语义化 x.y.z */
    private static final Pattern VERSION_PATTERN = Pattern.compile("^\\d+\\.\\d+\\.\\d+$");

    private static final int APP_NAME_MAX_LENGTH = 32;
    private static final int DESCRIPTION_MAX_LENGTH = 200;

    private final SysMicroAppMapper sysMicroAppMapper;

    @Override
    public PageResult<MicroAppVO> page(MicroAppQuery query) {
        MicroAppQuery q = query != null ? query : new MicroAppQuery();
        int pageNum = PageBounds.safePageNum(q.getPageNum());
        int pageSize = PageBounds.safePageSize(q.getPageSize());
        int offset = PageBounds.safeOffset(pageNum, pageSize);
        Integer status = parseStatusFilter(q.getStatus());
        // COD-SQL-04：LIKE 通配符预转义（XML 配套 ESCAPE）
        String keyword = SqlLikeEscape.escape(trimToNull(q.getKeyword()));

        List<SysMicroApp> records = sysMicroAppMapper.selectPage(keyword, status, offset, pageSize);
        long total = sysMicroAppMapper.countPage(keyword, status);
        List<MicroAppVO> voRecords = records.stream().map(MicroAppVO::fromEntity).toList();
        log.info("分页查询微应用, pageNum: {}, pageSize: {}, keyword: {}, status: {}, total: {}",
                pageNum, pageSize, keyword, status, total);
        return PageResult.of(voRecords, total, pageNum, pageSize);
    }

    @Override
    public List<MicroAppVO> listEnabled() {
        List<MicroAppVO> list = sysMicroAppMapper.selectEnabled().stream()
                .map(MicroAppVO::fromEntity)
                .toList();
        log.info("查询启用微应用清单, 共 {} 个", list.size());
        return list;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long save(MicroAppRequest request) {
        if (request == null) {
            throw new BusinessException("请求参数不能为空");
        }
        String appCode = trimToNull(request.getAppCode());
        if (appCode == null) {
            throw new BusinessException("appCode 不能为空");
        }
        if (!APP_CODE_PATTERN.matcher(appCode).matches()) {
            throw new BusinessException("appCode 格式不正确：2-32 位，小写字母开头，仅允许小写字母、数字和中划线");
        }
        // 唯一索引覆盖已删记录，唯一性校验不能过滤 deleted
        if (sysMicroAppMapper.selectByAppCode(appCode) != null) {
            throw new BusinessException("appCode 已存在");
        }
        validateEditableFields(request);

        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        SysMicroApp app = new SysMicroApp();
        app.setId(IdUtil.nextId());
        app.setAppCode(appCode);
        app.setAppName(trimToNull(request.getAppName()));
        app.setEntryUrl(trimToNull(request.getEntryUrl()));
        app.setRoutePrefix(trimToNull(request.getRoutePrefix()));
        app.setVersion(trimToNull(request.getVersion()));
        app.setDescription(trimToNull(request.getDescription()));
        app.setSortOrder(request.getSortOrder() != null ? request.getSortOrder() : 0);
        app.setStatus(request.getStatus() != null ? request.getStatus() : 1);
        app.setDeleted(0);
        app.setCreateTime(now);
        app.setUpdateTime(now);
        try {
            sysMicroAppMapper.insert(app);
        } catch (DuplicateKeyException e) {
            // 并发插入撞唯一索引：仍按契约返回 500 + appCode 已存在
            throw new BusinessException("appCode 已存在");
        }
        log.info("新增微应用成功, id: {}, appCode: {}", app.getId(), appCode);
        return app.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(MicroAppRequest request) {
        if (request == null || request.getId() == null) {
            throw new BusinessException("微应用ID不能为空");
        }
        SysMicroApp exist = sysMicroAppMapper.selectById(request.getId());
        if (exist == null) {
            throw new BusinessException("微应用不存在");
        }
        // 契约：appCode 不允许修改，入参中的 appCode 直接忽略
        validateEditableFields(request);

        SysMicroApp app = new SysMicroApp();
        app.setId(request.getId());
        app.setAppName(trimToNull(request.getAppName()));
        app.setEntryUrl(trimToNull(request.getEntryUrl()));
        app.setRoutePrefix(trimToNull(request.getRoutePrefix()));
        app.setVersion(trimToNull(request.getVersion()));
        app.setDescription(trimToNull(request.getDescription()));
        app.setSortOrder(request.getSortOrder() != null ? request.getSortOrder() : exist.getSortOrder());
        app.setStatus(request.getStatus() != null ? request.getStatus() : exist.getStatus());
        app.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        if (sysMicroAppMapper.updateById(app) <= 0) {
            throw new BusinessException("微应用不存在");
        }
        log.info("更新微应用成功, id: {}, appCode: {}", app.getId(), exist.getAppCode());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        if (id == null) {
            throw new BusinessException("微应用ID不能为空");
        }
        if (sysMicroAppMapper.logicalDelete(id) <= 0) {
            throw new BusinessException("微应用不存在");
        }
        log.info("逻辑删除微应用成功, id: {}", id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Integer status) {
        if (id == null) {
            throw new BusinessException("微应用ID不能为空");
        }
        if (status == null) {
            throw new BusinessException("状态不能为空");
        }
        if (status != 0 && status != 1) {
            throw new BusinessException("状态只能为 0 或 1");
        }
        if (sysMicroAppMapper.updateStatus(id, status) <= 0) {
            throw new BusinessException("微应用不存在");
        }
        log.info("更新微应用状态成功, id: {}, status: {}", id, status);
    }

    /** 编辑类字段校验（新增与编辑共用；appCode 单独在 save 校验） */
    private void validateEditableFields(MicroAppRequest request) {
        validateAppName(trimToNull(request.getAppName()));
        validateEntryUrl(trimToNull(request.getEntryUrl()));
        validateRoutePrefix(trimToNull(request.getRoutePrefix()));
        validateVersion(trimToNull(request.getVersion()));
        validateDescription(request.getDescription());
        validateStatus(request.getStatus());
    }

    /** 应用名非空且不超过 32 字符 */
    private void validateAppName(String appName) {
        if (appName == null) {
            throw new BusinessException("appName 不能为空");
        }
        if (appName.length() > APP_NAME_MAX_LENGTH) {
            throw new BusinessException("appName 长度不能超过 32");
        }
    }

    /** 入口地址必须为 /micro/<appCode>/remoteEntry.js 形态 */
    private void validateEntryUrl(String entryUrl) {
        if (entryUrl == null || !ENTRY_URL_PATTERN.matcher(entryUrl).matches()) {
            throw new BusinessException("entryUrl 格式不正确，应为 /micro/<appCode>/remoteEntry.js");
        }
    }

    /** 路由前缀以 / 开头且仅含小写字母、数字和中划线 */
    private void validateRoutePrefix(String routePrefix) {
        if (routePrefix == null || !ROUTE_PREFIX_PATTERN.matcher(routePrefix).matches()) {
            throw new BusinessException("routePrefix 格式不正确，应以 / 开头且仅含小写字母、数字和中划线");
        }
    }

    /** 版本号必须为 x.y.z 三段数字 */
    private void validateVersion(String version) {
        if (version == null || !VERSION_PATTERN.matcher(version).matches()) {
            throw new BusinessException("version 格式不正确，应为 x.y.z");
        }
    }

    /** 描述可选，超过 200 字符拒绝 */
    private static void validateDescription(String description) {
        if (description != null && description.length() > DESCRIPTION_MAX_LENGTH) {
            throw new BusinessException("description 长度不能超过 200");
        }
    }

    /** 状态可选，仅接受 0 或 1 */
    private static void validateStatus(Integer status) {
        if (status != null && status != 0 && status != 1) {
            throw new BusinessException("状态只能为 0 或 1");
        }
    }

    /** 状态筛选：空串/null 忽略；仅接受 0/1 */
    private static Integer parseStatusFilter(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            return null;
        }
        String value = rawStatus.trim();
        if ("0".equals(value) || "1".equals(value)) {
            return Integer.valueOf(value);
        }
        throw new BusinessException("状态筛选参数不合法");
    }

    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }
}
