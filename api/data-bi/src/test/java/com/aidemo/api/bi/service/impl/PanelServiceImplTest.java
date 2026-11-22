//@AI-GEN:2026-10-14 [NEW] by [GLM] CHB
//@AI-GEN:2026-10-12 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH 读路径收口回归：getById 草稿读私有、listHomeScopes
// 按大屏创建者隔离、save/setHomeScope 身份缺失 401
package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.entity.BiChartView;
import com.aidemo.api.bi.entity.BiPanelDesign;
import com.aidemo.api.bi.entity.BiPanelGroup;
import com.aidemo.api.bi.entity.BiPanelHomeScope;
import com.aidemo.api.bi.entity.BiPanelPublished;
import com.aidemo.api.bi.mapper.BiChartViewMapper;
import com.aidemo.api.bi.mapper.BiPanelDesignMapper;
import com.aidemo.api.bi.mapper.BiPanelFilterMapper;
import com.aidemo.api.bi.mapper.BiPanelGroupMapper;
import com.aidemo.api.bi.mapper.BiPanelHomeScopeMapper;
import com.aidemo.api.bi.mapper.BiPanelLinkMapper;
import com.aidemo.api.bi.mapper.BiPanelPublishedMapper;
import com.aidemo.api.bi.mapper.BiPanelShareMapper;
import com.aidemo.api.bi.vo.PanelRequest;
import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * PanelServiceImpl 首页驾驶舱相关单元测试
 *
 * <p>覆盖场景：
 * <ul>
 *   <li>setHomePanel: 已发布大屏设为首页（先清后置）</li>
 *   <li>setHomePanel: 草稿大屏 → 抛 BusinessException</li>
 *   <li>setHomePanel: 大屏不存在 / 文件夹节点 → 抛 BusinessException</li>
 *   <li>getHomePanelForUser: 未设置首页 → null（回退默认驾驶舱）</li>
 *   <li>getHomePanelForUser: 已设置且有权限 → 返回含图表的大屏详情</li>
 *   <li>getHomePanelForUser: 已设置但无权限 → null（不抛异常，前端回退）</li>
 *   <li>delete: 级联删除含发布授权表清理</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PanelServiceImpl - 首页驾驶舱测试")
class PanelServiceImplTest {

    @Mock
    private BiPanelGroupMapper panelGroupMapper;
    @Mock
    private BiChartViewMapper chartViewMapper;
    @Mock
    private BiPanelDesignMapper panelDesignMapper;
    @Mock
    private BiPanelLinkMapper linkMapper;
    @Mock
    private BiPanelShareMapper shareMapper;
    @Mock
    private BiPanelFilterMapper filterMapper;
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（首页作用域绑定 mock）
    @Mock
    private BiPanelHomeScopeMapper homeScopeMapper;
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB（publish 冻结内容 mock）
    @Mock
    private BiPanelPublishedMapper panelPublishedMapper;

    @InjectMocks
    private PanelServiceImpl panelService;

    /** IdUtil 是 Spring 注入的静态持有者，单测里手动装配雪花生成器（与 LinkServiceImplSecurityTest 同法）
     *  //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 消除仅跑本类时 idGenerator=null 的用例间顺序依赖 */
    @BeforeEach
    void initIdGenerator() {
        new com.aidemo.common.util.IdUtil().setIdGenerator(new com.aidemo.common.id.SnowflakeIdGenerator(0L, 0L));
    }

    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（首页作用域绑定构造辅助）
    private BiPanelHomeScope scope(String type, Long scopeId, Long panelId) {
        BiPanelHomeScope s = new BiPanelHomeScope();
        s.setId(panelId);
        s.setScopeType(type);
        s.setScopeId(scopeId);
        s.setPanelId(panelId);
        return s;
    }

    private BiPanelGroup panel(Long id, String nodeType, String status) {
        BiPanelGroup entity = new BiPanelGroup();
        entity.setId(id);
        entity.setName("监控大屏");
        entity.setNodeType(nodeType);
        entity.setStatus(status);
        entity.setPublishScope("ALL");
        entity.setDeleted(0);
        //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 默认归属 "op"（与多数用例操作人一致）：无主放行口径已取消，
        // createBy 为空将 fail-closed 403，显式测无主的用例须自行置空并断言 403
        entity.setCreateBy("op");
        return entity;
    }

    // ═══════════════════════════════════════════════════

    @Nested
    @DisplayName("setHomePanel - 设为首页")
    class SetHomePanelTests {

        @Test
        @DisplayName("已发布大屏 → 先清旧标记再置 1")
        void shouldClearThenSet() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);
            when(panelGroupMapper.clearHomeFlag()).thenReturn(1);

            panelService.setHomePanel(100L, "op"); //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB（签名加操作人；//@AI-GEN:2026-11-13 无主放行取消，helper 默认归属 op）

            verify(panelGroupMapper).clearHomeFlag();
            ArgumentCaptor<BiPanelGroup> captor = ArgumentCaptor.forClass(BiPanelGroup.class);
            verify(panelGroupMapper).updateById(captor.capture());
            assertEquals(1, captor.getValue().getIsHome());
        }

        @Test
        @DisplayName("草稿大屏 → 抛业务异常且不清标记")
        void shouldRejectDraft() {
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(panel(100L, "panel", "draft"));

            BusinessException e = assertThrows(BusinessException.class, () -> panelService.setHomePanel(100L, "op"));
            assertTrue(e.getMessage().contains("请先发布"));
            verify(panelGroupMapper, never()).clearHomeFlag();
            verify(panelGroupMapper, never()).updateById(any());
        }

        @Test
        @DisplayName("大屏不存在 → 抛业务异常")
        void shouldRejectMissing() {
            when(panelGroupMapper.selectMetaById(999L)).thenReturn(null);
            assertThrows(BusinessException.class, () -> panelService.setHomePanel(999L, "op"));
        }

        @Test
        @DisplayName("文件夹节点 → 抛业务异常")
        void shouldRejectFolder() {
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(panel(100L, "folder", "draft"));
            assertThrows(BusinessException.class, () -> panelService.setHomePanel(100L, "op"));
        }
    }

    @Nested
    @DisplayName("getHomePanelForUser - 首页驾驶舱查询")
    class GetHomePanelTests {

        @Test
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（三级解析适配：无个人/角色组/全局首页 → null）
        @DisplayName("三级均未设置首页 → 返回 null（前端回退默认驾驶舱）")
        void shouldReturnNullWhenNoHome() {
            when(homeScopeMapper.selectByScope("USER", 1L)).thenReturn(null);
            when(homeScopeMapper.selectUserGroupIds(1L)).thenReturn(Collections.emptyList());
            when(panelGroupMapper.selectHomePanel()).thenReturn(null);
            assertNull(panelService.getHomePanelForUser(1L));
            verify(panelGroupMapper, never()).selectPublishedByIdForUser(any(), any());
        }

        @Test
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（个人首页优先于全局）
        @DisplayName("个人首页设置 → 优先于全局返回")
        void shouldPreferPersonalHome() {
            BiPanelGroup personal = panel(200L, "panel", "published");
            when(homeScopeMapper.selectByScope("USER", 1L)).thenReturn(scope("USER", 1L, 200L));
            when(panelGroupMapper.selectPublishedByIdForUser(200L, 1L)).thenReturn(personal);
            when(chartViewMapper.selectByPanelId(200L)).thenReturn(Collections.emptyList());
            when(panelDesignMapper.selectByPanelId(200L)).thenReturn(Collections.emptyList());

            PanelVO vo = panelService.getHomePanelForUser(1L);

            assertNotNull(vo);
            assertEquals(200L, vo.getId());
            //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 个人首页需回传来源与个人绑定，供前端区分"我的首页"
            assertEquals("USER", vo.getHomeSource());
            assertEquals(200L, vo.getPersonalHomeId());
            verify(panelGroupMapper, never()).selectHomePanel();
        }

        @Test
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（角色组首页次优先）
        @DisplayName("角色组首页 → 无个人设置时按角色组返回")
        void shouldUseRoleGroupHome() {
            BiPanelGroup groupPanel = panel(300L, "panel", "published");
            when(homeScopeMapper.selectByScope("USER", 1L)).thenReturn(null);
            when(homeScopeMapper.selectUserGroupIds(1L)).thenReturn(List.of(9L));
            when(homeScopeMapper.selectRoleGroupBindings(List.of(9L)))
                    .thenReturn(List.of(scope("ROLE_GROUP", 9L, 300L)));
            when(panelGroupMapper.selectPublishedByIdForUser(300L, 1L)).thenReturn(groupPanel);
            when(chartViewMapper.selectByPanelId(300L)).thenReturn(Collections.emptyList());
            when(panelDesignMapper.selectByPanelId(300L)).thenReturn(Collections.emptyList());

            PanelVO vo = panelService.getHomePanelForUser(1L);

            assertNotNull(vo);
            assertEquals(300L, vo.getId());
            //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 角色组继承首页：无个人绑定
            assertEquals("ROLE_GROUP", vo.getHomeSource());
            assertNull(vo.getPersonalHomeId());
            verify(panelGroupMapper, never()).selectHomePanel();
        }

        @Test
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（个人无权时降级到全局）
        @DisplayName("个人首页无权查看 → 降级到全局首页")
        void shouldFallThroughWhenPersonalDenied() {
            BiPanelGroup global = panel(100L, "panel", "published");
            when(homeScopeMapper.selectByScope("USER", 1L)).thenReturn(scope("USER", 1L, 200L));
            when(homeScopeMapper.selectUserGroupIds(1L)).thenReturn(Collections.emptyList());
            when(panelGroupMapper.selectPublishedByIdForUser(200L, 1L)).thenReturn(null);
            when(panelGroupMapper.selectHomePanel()).thenReturn(global);
            when(panelGroupMapper.selectPublishedByIdForUser(100L, 1L)).thenReturn(global);
            when(chartViewMapper.selectByPanelId(100L)).thenReturn(Collections.emptyList());
            when(panelDesignMapper.selectByPanelId(100L)).thenReturn(Collections.emptyList());

            PanelVO vo = panelService.getHomePanelForUser(1L);

            assertNotNull(vo);
            assertEquals(100L, vo.getId());
            //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 个人绑定无权查看时降级全局，但个人绑定仍需回传（前端显示准确状态）
            assertEquals("GLOBAL", vo.getHomeSource());
            assertEquals(200L, vo.getPersonalHomeId());
        }

        @Test
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（适配三级链 stub）
        @DisplayName("全局首页有权限 → 返回含图表的大屏详情")
        void shouldReturnPanelWhenPermitted() {
            when(homeScopeMapper.selectByScope("USER", 1L)).thenReturn(null);
            when(homeScopeMapper.selectUserGroupIds(1L)).thenReturn(Collections.emptyList());
            BiPanelGroup home = panel(100L, "panel", "published");
            when(panelGroupMapper.selectHomePanel()).thenReturn(home);
            when(panelGroupMapper.selectPublishedByIdForUser(100L, 1L)).thenReturn(home);
            when(chartViewMapper.selectByPanelId(100L)).thenReturn(Collections.emptyList());
            when(panelDesignMapper.selectByPanelId(100L)).thenReturn(Collections.emptyList());

            PanelVO vo = panelService.getHomePanelForUser(1L);

            assertNotNull(vo);
            assertEquals(100L, vo.getId());
            //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 全局继承首页：来源 GLOBAL、无个人绑定
            assertEquals("GLOBAL", vo.getHomeSource());
            assertNull(vo.getPersonalHomeId());
            assertNotNull(vo.getCharts());
            assertNotNull(vo.getDesigns());
        }

        @Test
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（适配三级链 stub）
        @DisplayName("全局首页无权限 → 返回 null 而不抛异常")
        void shouldReturnNullWhenNotPermitted() {
            when(homeScopeMapper.selectByScope("USER", 1L)).thenReturn(null);
            when(homeScopeMapper.selectUserGroupIds(1L)).thenReturn(Collections.emptyList());
            BiPanelGroup home = panel(100L, "panel", "published");
            home.setPublishScope("SELECTED");
            when(panelGroupMapper.selectHomePanel()).thenReturn(home);
            when(panelGroupMapper.selectPublishedByIdForUser(100L, 1L)).thenReturn(null);

            assertNull(panelService.getHomePanelForUser(1L));
        }

        @Test
        @DisplayName("未登录用户 → 抛 401")
        void shouldRejectAnonymous() {
            assertThrows(BusinessException.class, () -> panelService.getHomePanelForUser(null));
        }
    }

    @Nested
    @DisplayName("delete - 级联删除")
    class DeleteTests {

        @Test
        @DisplayName("删除大屏 → 级联清理含发布授权表")
        void shouldCascadeDeletePublishUsers() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy("test-op"); //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 归属与操作人对齐（无主放行已取消）
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);
            panelService.delete(100L, "test-op");

            verify(chartViewMapper).deleteByPanelId(100L);
            verify(panelDesignMapper).deleteByPanelId(100L);
            verify(linkMapper).deleteByPanelId(100L);
            verify(shareMapper).deleteByPanelId(100L);
            verify(filterMapper).deleteByPanelId(100L);
            verify(panelGroupMapper).deletePublishUsersByPanelId(100L);
            //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（级联清理首页作用域绑定）
            verify(homeScopeMapper).deleteByPanelId(100L);
            verify(panelGroupMapper).deleteById(100L);
        }
    }

    // ═══ P0-4：publish/unpublish 所有权校验 //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB ═══

    @Nested
    @DisplayName("publish/unpublish - 发布与取消发布（含所有权校验）")
    class PublishOwnershipTests {

        @Test
        @DisplayName("非创建者发布 → 403，不改动状态与授权名单")
        void shouldRejectPublishByNonOwner() {
            BiPanelGroup entity = panel(100L, "panel", "draft");
            entity.setCreateBy("alice");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> panelService.publish(100L, new com.aidemo.api.bi.vo.PublishRequest(), "mallory"));
            assertEquals(403, e.getCode());
            verify(panelGroupMapper, never()).updateById(any());
            verify(panelGroupMapper, never()).deletePublishUsersByPanelId(anyLong());
            verify(panelGroupMapper, never()).deletePublishTargetsByPanelId(anyLong());
            verify(panelPublishedMapper, never()).insertOrUpdate(any(BiPanelPublished.class));
        }

        @Test
        @DisplayName("创建者发布 → 冻结内容并置为 published")
        void shouldPublishByOwner() {
            BiPanelGroup entity = panel(100L, "panel", "draft");
            entity.setCreateBy("op");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);
            when(panelGroupMapper.selectById(100L)).thenReturn(entity);
            when(chartViewMapper.selectByPanelId(100L)).thenReturn(Collections.emptyList());

            panelService.publish(100L, new com.aidemo.api.bi.vo.PublishRequest(), "op");

            ArgumentCaptor<BiPanelGroup> captor = ArgumentCaptor.forClass(BiPanelGroup.class);
            verify(panelGroupMapper).updateById(captor.capture());
            assertEquals("published", captor.getValue().getStatus());
            verify(panelPublishedMapper).insertOrUpdate(any(BiPanelPublished.class));
        }

        @Test
        @DisplayName("非创建者取消发布 → 403，不改动状态")
        void shouldRejectUnpublishByNonOwner() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy("alice");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> panelService.unpublish(100L, "mallory"));
            assertEquals(403, e.getCode());
            verify(panelGroupMapper, never()).deletePublishUsersByPanelId(anyLong());
            verify(panelGroupMapper, never()).updateById(any());
        }

        @Test
        @DisplayName("历史无主大屏（createBy 为空）→ 403（无主放行口径已取消，fail-closed）")
        void shouldUnpublishLegacyPanel() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy(null); //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 无主行 fail-closed，任意操作人均 403
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> panelService.unpublish(100L, "someone"));
            assertEquals(403, e.getCode());
            verify(panelGroupMapper, never()).deletePublishUsersByPanelId(anyLong());
            verify(panelGroupMapper, never()).updateById(any());
        }
    }

    // ═══ 等保遗留 #6：set-home/set-default/home-scope 族归属校验 //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB ═══

    @Nested
    @DisplayName("set-home/set-default 族 - 归属校验（语义等同 publish）")
    class HomeDefaultOwnershipTests {

        @Test
        @DisplayName("非创建者设全局首页 → 403，不清标记不改状态")
        void shouldRejectSetHomeByNonOwner() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy("alice");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            BusinessException e = assertThrows(BusinessException.class, () -> panelService.setHomePanel(100L, "mallory"));
            assertEquals(403, e.getCode());
            verify(panelGroupMapper, never()).clearHomeFlag();
            verify(panelGroupMapper, never()).updateById(any());
        }

        @Test
        @DisplayName("创建者设全局首页 → 通过")
        void shouldSetHomeByOwner() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy("op");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);
            when(panelGroupMapper.clearHomeFlag()).thenReturn(1);

            panelService.setHomePanel(100L, "op");

            verify(panelGroupMapper).clearHomeFlag();
            verify(panelGroupMapper).updateById(any());
        }

        @Test
        @DisplayName("非创建者设默认驾驶舱 → 403，不清默认标记")
        void shouldRejectSetDefaultByNonOwner() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy("alice");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            BusinessException e = assertThrows(BusinessException.class, () -> panelService.setDefaultPanel(100L, "mallory"));
            assertEquals(403, e.getCode());
            verify(panelGroupMapper, never()).clearDefaultFlag();
            verify(panelGroupMapper, never()).updateById(any());
        }

        @Test
        @DisplayName("创建者设默认驾驶舱（已发布）→ 通过")
        void shouldSetDefaultByOwner() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy("op");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            panelService.setDefaultPanel(100L, "op");

            verify(panelGroupMapper).clearDefaultFlag();
            verify(panelGroupMapper).updateById(any());
        }

        @Test
        @DisplayName("非创建者取消默认驾驶舱 → 403，不改动")
        void shouldRejectUnsetDefaultByNonOwner() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy("alice");
            entity.setIsDefault(1);
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            BusinessException e = assertThrows(BusinessException.class, () -> panelService.unsetDefaultPanel(100L, "mallory"));
            assertEquals(403, e.getCode());
            verify(panelGroupMapper, never()).updateById(any());
        }
    }

    @Nested
    @DisplayName("home-scope 作用域绑定 - 归属校验")
    class HomeScopeOwnershipTests {

        private com.aidemo.api.bi.vo.HomeScopeRequest request(String scopeType, Long scopeId, Long targetUserId) {
            com.aidemo.api.bi.vo.HomeScopeRequest r = new com.aidemo.api.bi.vo.HomeScopeRequest();
            r.setPanelId(100L);
            r.setScopeType(scopeType);
            r.setScopeId(scopeId);
            r.setTargetUserId(targetUserId);
            return r;
        }

        @Test
        @DisplayName("非创建者设角色组首页 → 403，不写绑定")
        void shouldRejectRoleGroupByNonOwner() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy("alice");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> panelService.setHomeScope(100L, request("ROLE_GROUP", 9L, null), 1L, "mallory"));
            assertEquals(403, e.getCode());
            verify(homeScopeMapper, never()).upsert(any());
        }

        @Test
        @DisplayName("创建者设角色组首页 → 通过并写绑定")
        void shouldSetRoleGroupByOwner() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy("op");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            panelService.setHomeScope(100L, request("ROLE_GROUP", 9L, null), 1L, "op");

            ArgumentCaptor<BiPanelHomeScope> captor = ArgumentCaptor.forClass(BiPanelHomeScope.class);
            verify(homeScopeMapper).upsert(captor.capture());
            assertEquals("ROLE_GROUP", captor.getValue().getScopeType());
            assertEquals(9L, captor.getValue().getScopeId());
        }

        @Test
        @DisplayName("USER 作用域绑本人 → 免大屏归属校验（自助个人首页）")
        void shouldAllowUserScopeSelfBinding() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy("alice");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            // 面板属主是 alice，操作人 mallory 绑自己 → 放行
            panelService.setHomeScope(100L, request("USER", null, null), 2L, "mallory");

            verify(homeScopeMapper).upsert(any());
        }

        @Test
        @DisplayName("USER 作用域代设他人个人首页 → 403，不写绑定")
        void shouldRejectUserScopeForOtherUser() {
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy("alice");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            BusinessException e = assertThrows(BusinessException.class,
                    // 操作人 mallory(userId=2) 代设 userId=9 的个人首页
                    () -> panelService.setHomeScope(100L, request("USER", null, 9L), 2L, "mallory"));
            assertEquals(403, e.getCode());
            verify(homeScopeMapper, never()).upsert(any());
        }

        @Test
        @DisplayName("非创建者解除角色组绑定 → 403，不删除")
        void shouldRejectRoleGroupDeleteByNonOwner() {
            when(homeScopeMapper.selectByScope("ROLE_GROUP", 9L)).thenReturn(scope("ROLE_GROUP", 9L, 100L));
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy("alice");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> panelService.deleteHomeScope("ROLE_GROUP", 9L, 1L, "mallory"));
            assertEquals(403, e.getCode());
            verify(homeScopeMapper, never()).deleteByScope(any(), any());
        }

        @Test
        @DisplayName("无主大屏的角色组绑定 → 403（无主放行口径已取消，fail-closed）")
        void shouldDeleteRoleGroupBindingWhenOwnerless() {
            when(homeScopeMapper.selectByScope("ROLE_GROUP", 9L)).thenReturn(scope("ROLE_GROUP", 9L, 100L));
            BiPanelGroup entity = panel(100L, "panel", "published");
            entity.setCreateBy(null); //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 无主行 fail-closed，任意操作人均 403
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> panelService.deleteHomeScope("ROLE_GROUP", 9L, 1L, "someone"));
            assertEquals(403, e.getCode());
            verify(homeScopeMapper, never()).deleteByScope(any(), any());
        }

        @Test
        @DisplayName("USER 作用域他人解除 → 403（既有守卫保持）")
        void shouldRejectUserScopeDeleteForOther() {
            BusinessException e = assertThrows(BusinessException.class,
                    () -> panelService.deleteHomeScope("USER", 9L, 1L, "mallory"));
            assertEquals(403, e.getCode());
            verify(homeScopeMapper, never()).deleteByScope(any(), any());
        }
    }

    // ═══ 同名唯一校验按创建者隔离 //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB ═══

    @Nested
    @DisplayName("save/rename - 同名按创建者隔离（别人用过不阻塞本人）")
    class NameUniquenessScopeTests {

        @Test
        @DisplayName("创建大屏 → 冲突计数按本人 create_by 过滤（crew=操作人）")
        void shouldCheckNameScopedToCreator() {
            when(panelGroupMapper.countNameConflict(isNull(), eq("驾驶舱"), eq("panel"), eq(0L), eq("op")))
                    .thenReturn(0);
            PanelRequest request = new PanelRequest();
            request.setName("驾驶舱");

            panelService.save(request, "op");

            verify(panelGroupMapper).countNameConflict(isNull(), eq("驾驶舱"), eq("panel"), eq(0L), eq("op"));
            verify(panelGroupMapper).insert(any());
        }

        @Test
        @DisplayName("本人名下已有同名 → 抛业务异常且不落库")
        void shouldRejectOwnDuplicate() {
            when(panelGroupMapper.countNameConflict(isNull(), eq("驾驶舱"), eq("panel"), eq(0L), eq("op")))
                    .thenReturn(1);
            PanelRequest request = new PanelRequest();
            request.setName("驾驶舱");

            BusinessException e = assertThrows(BusinessException.class, () -> panelService.save(request, "op"));

            assertTrue(e.getMessage().contains("已被您创建"));
            verify(panelGroupMapper, never()).insert(any());
        }

        @Test
        @DisplayName("重命名 → 冲突计数使用库内 create_by（排除自身）")
        void shouldCheckRenameScopedToOwner() {
            BiPanelGroup entity = panel(100L, "panel", "draft");
            entity.setCreateBy("op");
            entity.setPid(0L);
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(entity);
            when(panelGroupMapper.countNameConflict(eq(100L), eq("新名称"), eq("panel"), eq(0L), eq("op")))
                    .thenReturn(0);

            panelService.renamePanel(100L, "新名称", "op");

            verify(panelGroupMapper).countNameConflict(eq(100L), eq("新名称"), eq("panel"), eq(0L), eq("op"));
            verify(panelGroupMapper).updateById(any());
        }

        //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH：operator 缺失 401（create_by 是所有权凭据，不落无主行）
        @Test
        @DisplayName("创建大屏 operator 缺失 → 401，不落库")
        void shouldRejectSaveWithoutOperator() {
            PanelRequest request = new PanelRequest();
            request.setName("无主驾驶舱");

            BusinessException e = assertThrows(BusinessException.class, () -> panelService.save(request, " "));
            assertEquals(401, e.getCode());
            verify(panelGroupMapper, never()).insert(any());
        }
    }

    // ═══ COD-AUTH：getById 草稿读私有（published 公开读） //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB ═══

    @Nested
    @DisplayName("getById - 草稿读私有校验（编辑器装载）")
    class GetByIdDraftGuardTests {

        @Test
        @DisplayName("非创建者读草稿 → 403，不加载详情")
        void shouldRejectDraftReadByNonOwner() {
            BiPanelGroup meta = panel(100L, "panel", "draft");
            meta.setCreateBy("alice");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(meta);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> panelService.getById(100L, "mallory"));
            assertEquals(403, e.getCode());
            verify(panelGroupMapper, never()).selectById(any());
        }

        @Test
        @DisplayName("创建者读草稿 → 通过")
        void shouldAllowDraftReadByOwner() {
            BiPanelGroup meta = panel(100L, "panel", "draft");
            meta.setCreateBy("op");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(meta);
            when(panelGroupMapper.selectById(100L)).thenReturn(meta);
            when(chartViewMapper.selectByPanelId(100L)).thenReturn(Collections.emptyList());
            when(panelDesignMapper.selectByPanelId(100L)).thenReturn(Collections.emptyList());

            PanelVO vo = panelService.getById(100L, "op");

            assertNotNull(vo);
            assertEquals(100L, vo.getId());
        }

        @Test
        @DisplayName("published 面板 → 所有人可读（草稿守卫 no-op，不破坏公开预览）")
        void shouldAllowPublishedReadByAnyone() {
            BiPanelGroup meta = panel(100L, "panel", "published");
            when(panelGroupMapper.selectMetaById(100L)).thenReturn(meta);
            when(panelGroupMapper.selectById(100L)).thenReturn(meta);
            when(chartViewMapper.selectByPanelId(100L)).thenReturn(Collections.emptyList());
            when(panelDesignMapper.selectByPanelId(100L)).thenReturn(Collections.emptyList());

            PanelVO vo = panelService.getById(100L, "anyone");

            assertNotNull(vo);
            assertEquals(100L, vo.getId());
        }
    }

    // ═══ COD-AUTH：listHomeScopes 按大屏创建者隔离 //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB ═══

    @Nested
    @DisplayName("listHomeScopes - 首页绑定按大屏创建者隔离")
    class ListHomeScopesOwnerFilterTests {

        private BiPanelGroup panelMeta(Long id, String name, String createBy) {
            BiPanelGroup meta = new BiPanelGroup();
            meta.setId(id);
            meta.setName(name);
            meta.setCreateBy(createBy);
            return meta;
        }

        @Test
        @DisplayName("仅回传绑定大屏可由 operator 编辑的记录（他人面板绑定 fail-closed 隐藏）")
        void shouldFilterScopesByPanelOwnership() {
            when(homeScopeMapper.selectAll()).thenReturn(List.of(
                    scope("ROLE_GROUP", 9L, 100L),
                    scope("USER", 2L, 200L)));
            when(panelGroupMapper.selectNamesByIds(List.of(100L, 200L))).thenReturn(List.of(
                    panelMeta(100L, "我的大屏", "op"),
                    panelMeta(200L, "别人的大屏", "alice")));

            List<com.aidemo.api.bi.vo.HomeScopeVO> result = panelService.listHomeScopes("op");

            assertEquals(1, result.size());
            assertEquals(100L, result.get(0).getPanelId());
        }

        @Test
        @DisplayName("绑定大屏已删除（元数据缺失）→ 不回传")
        void shouldHideScopeWhenPanelMissing() {
            when(homeScopeMapper.selectAll()).thenReturn(List.of(scope("ROLE_GROUP", 9L, 100L)));
            when(panelGroupMapper.selectNamesByIds(List.of(100L))).thenReturn(List.of());

            List<com.aidemo.api.bi.vo.HomeScopeVO> result = panelService.listHomeScopes("op");

            assertTrue(result.isEmpty());
        }

        @Test
        @DisplayName("operator 缺失 → 401")
        void shouldRejectBlankOperator() {
            BusinessException e = assertThrows(BusinessException.class, () -> panelService.listHomeScopes(null));
            assertEquals(401, e.getCode());
            verify(homeScopeMapper, never()).selectAll();
        }
    }

    // ═══ COD-AUTH：setHomeScope 身份口径（杜绝 "null" 字面量 create_by） //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB ═══

    @Nested
    @DisplayName("setHomeScope - 登录身份强制")
    class SetHomeScopeIdentityTests {

        private com.aidemo.api.bi.vo.HomeScopeRequest request(String scopeType, Long scopeId, Long targetUserId) {
            com.aidemo.api.bi.vo.HomeScopeRequest r = new com.aidemo.api.bi.vo.HomeScopeRequest();
            r.setPanelId(100L);
            r.setScopeType(scopeType);
            r.setScopeId(scopeId);
            r.setTargetUserId(targetUserId);
            return r;
        }

        @Test
        @DisplayName("operatorUserId 缺失 → 401，不写绑定（原 String.valueOf 落字面量 \"null\"）")
        void shouldRejectWhenUserIdMissing() {
            BusinessException e = assertThrows(BusinessException.class,
                    () -> panelService.setHomeScope(100L, request("USER", null, null), null, "op"));
            assertEquals(401, e.getCode());
            verify(homeScopeMapper, never()).upsert(any());
        }
    }
}
