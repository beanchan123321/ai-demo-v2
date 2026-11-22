//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - 整改架构债 A7：手工 JSON 统一走 JsonMapperFactory（补齐 JavaTime/忽略未知字段），禁止再 new ObjectMapper
//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 等保遗留 #6：模板保存（/template/save）归属校验回归
//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH：/usages 读路径仅模板创建者（admin/历史无主同写口径）可查回归
package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.entity.BiPanelGroup;
import com.aidemo.api.bi.entity.BiPanelTemplate;
import com.aidemo.api.bi.mapper.BiChartViewMapper;
import com.aidemo.api.bi.mapper.BiPanelGroupMapper;
import com.aidemo.api.bi.mapper.BiPanelTemplateMapper;
import com.aidemo.api.bi.mapper.BiTemplateUsageMapper;
import com.aidemo.api.bi.vo.TemplateRequest;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TemplateServiceImpl 单元测试（P0-4 IDOR 修复回归 + 等保遗留 #6）：
 * 删除模板保留"系统模板不可删"守卫，另加创建者归属——仅创建者本人或 admin 可删；
 * 历史无主模板（createBy 为空）放行，与 PanelServiceImpl#assureWriteAccess 口径一致；
 * 保存模板：更新分支同口径归属校验，新增分支从 sourcePanelId 复制前校验源大屏写权限。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TemplateServiceImpl - 模板归属校验")
class TemplateServiceImplTest {

    @Mock
    private BiPanelTemplateMapper templateMapper;
    @Mock
    private BiPanelGroupMapper panelGroupMapper;
    @Mock
    private BiTemplateUsageMapper templateUsageMapper;
    @Mock
    private BiChartViewMapper chartViewMapper;
    /** applyToPanel/save(sourcePanelId) 归属校验依赖 PanelService#assureWriteAccess //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB */
    @Mock
    private com.aidemo.api.bi.service.PanelService panelService;
    /** rebuildTemplateCharts 数据集存在性探测依赖（问题44） //@AI-GEN:2026-11-11 [MOD] by [GLM] ZR */
    @Mock
    private com.aidemo.api.bi.client.DataWarehouseClient dataWarehouseClient;

    private TemplateServiceImpl templateService;

    @BeforeEach
    void setUp() {
        templateService = new TemplateServiceImpl(templateMapper, panelGroupMapper,
                templateUsageMapper, chartViewMapper, JsonMapperFactory.create(), panelService, dataWarehouseClient);
        // IdUtil 是 Spring 注入的静态持有者，单测里手动装配雪花生成器（与 LinkServiceImplSecurityTest 同法）
        // //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 消除仅跑本类时 idGenerator=null 的用例间顺序依赖
        new com.aidemo.common.util.IdUtil().setIdGenerator(new com.aidemo.common.id.SnowflakeIdGenerator(0L, 0L));
    }

    private BiPanelTemplate template(Long id, String templateType, String createBy) {
        BiPanelTemplate entity = new BiPanelTemplate();
        entity.setId(id);
        entity.setName("运营监控模板");
        entity.setTemplateType(templateType);
        entity.setCreateBy(createBy);
        return entity;
    }

    @Test
    @DisplayName("系统预置模板 → 即使 admin 也不可删（守卫优先）")
    void shouldRejectSystemTemplateEvenForAdmin() {
        when(templateMapper.selectById(1L)).thenReturn(template(1L, "system", "admin"));

        BusinessException e = assertThrows(BusinessException.class,
                () -> templateService.delete(1L, "admin"));
        assertTrue(e.getMessage().contains("系统预置模板"));
        verify(templateMapper, never()).deleteById(anyLong());
    }

    @Test
    @DisplayName("创建者本人删除 → 通过")
    void shouldDeleteByCreator() {
        when(templateMapper.selectById(1L)).thenReturn(template(1L, "self", "op"));

        templateService.delete(1L, "op");

        verify(templateMapper).deleteById(1L);
    }

    @Test
    @DisplayName("admin 删除他人模板 → 通过")
    void shouldDeleteByAdmin() {
        when(templateMapper.selectById(1L)).thenReturn(template(1L, "self", "alice"));

        templateService.delete(1L, "admin");

        verify(templateMapper).deleteById(1L);
    }

    @Test
    @DisplayName("历史无主模板（createBy 为空）→ 放行，保持既有口径")
    void shouldDeleteLegacyTemplateWithoutOwner() {
        when(templateMapper.selectById(1L)).thenReturn(template(1L, "self", null));

        templateService.delete(1L, "whoever");

        verify(templateMapper).deleteById(1L);
    }

    @Test
    @DisplayName("非创建者删除他人模板 → 403，不执行删除")
    void shouldRejectDeleteByNonOwner() {
        when(templateMapper.selectById(1L)).thenReturn(template(1L, "self", "alice"));

        BusinessException e = assertThrows(BusinessException.class,
                () -> templateService.delete(1L, "mallory"));
        assertEquals(403, e.getCode());
        verify(templateMapper, never()).deleteById(anyLong());
    }

    @Test
    @DisplayName("模板不存在 → 抛业务异常")
    void shouldThrowWhenTemplateMissing() {
        when(templateMapper.selectById(99L)).thenReturn(null);

        BusinessException e = assertThrows(BusinessException.class,
                () -> templateService.delete(99L, "op"));
        assertTrue(e.getMessage().contains("不存在"));
        verify(templateMapper, never()).deleteById(anyLong());
    }

    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 等保遗留 #6：使用模板新建大屏须记录 create_by（原成无主屏）
    @Test
    @DisplayName("使用模板新建大屏 → create_by 记录操作人（不再生成无主大屏）")
    void shouldRecordCreateByOnUseTemplate() {
        when(templateMapper.selectById(7L)).thenReturn(template(7L, "self", "someone"));
        when(panelGroupMapper.countNameConflict(any(), anyString(), anyString(), any(), any())).thenReturn(0);

        templateService.useTemplate(7L, 1L, "op", null, null);

        ArgumentCaptor<BiPanelGroup> captor = ArgumentCaptor.forClass(BiPanelGroup.class);
        verify(panelGroupMapper).insert(captor.capture());
        assertEquals("op", captor.getValue().getCreateBy());
    }

    // ═══ 等保遗留 #6：保存（/template/save）归属校验 //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB ═══

    @Nested
    @DisplayName("save - 模板保存归属校验")
    class SaveOwnershipTests {

        @Test
        @DisplayName("更新：越权改写他人模板 → 403，零副作用（不 update）")
        void shouldRejectUpdateByNonOwner() {
            when(templateMapper.selectById(1L)).thenReturn(template(1L, "self", "alice"));
            TemplateRequest request = new TemplateRequest();
            request.setId(1L);
            request.setName("篡改后的模板名");

            BusinessException e = assertThrows(BusinessException.class,
                    () -> templateService.save(request, "mallory"));
            assertEquals(403, e.getCode());
            verify(templateMapper, never()).updateById(any(BiPanelTemplate.class));
        }

        @Test
        @DisplayName("更新：创建者本人 → 通过")
        void shouldUpdateByOwner() {
            when(templateMapper.selectById(1L)).thenReturn(template(1L, "self", "op"));
            TemplateRequest request = new TemplateRequest();
            request.setId(1L);
            request.setName("改名");

            templateService.save(request, "op");

            verify(templateMapper).updateById(any(BiPanelTemplate.class));
        }

        @Test
        @DisplayName("新增：从他人 sourcePanelId 复制画布 → 403，零副作用（不读图表不 insert）")
        void shouldRejectCreateFromOthersPanel() {
            doThrow(new BusinessException(403, "仅大屏创建者可执行该操作"))
                    .when(panelService).assureWriteAccess(100L, "mallory");
            TemplateRequest request = new TemplateRequest();
            request.setName("偷模板");
            request.setSourcePanelId(100L);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> templateService.save(request, "mallory"));
            assertEquals(403, e.getCode());
            verify(chartViewMapper, never()).selectByPanelId(anyLong());
            verify(templateMapper, never()).insert(any(BiPanelTemplate.class));
        }

        @Test
        @DisplayName("新增：从本人 sourcePanelId 复制 → 通过，create_by 记录操作人（覆盖请求体伪造值）")
        void shouldCreateFromOwnPanel() {
            BiPanelGroup source = new BiPanelGroup();
            source.setId(100L);
            source.setPanelStyle("{\"width\":1920}");
            source.setPanelData("[]");
            when(panelGroupMapper.selectById(100L)).thenReturn(source);
            when(chartViewMapper.selectByPanelId(100L)).thenReturn(Collections.emptyList());
            TemplateRequest request = new TemplateRequest();
            request.setName("我的模板");
            request.setSourcePanelId(100L);
            request.setCreateBy("mallory"); // 客户端伪造值应被网关操作人覆盖

            templateService.save(request, "op");

            ArgumentCaptor<BiPanelTemplate> captor = ArgumentCaptor.forClass(BiPanelTemplate.class);
            verify(templateMapper).insert(captor.capture());
            assertEquals("op", captor.getValue().getCreateBy());
        }

        @Test
        @DisplayName("新增：纯请求体配置（无 sourcePanelId）→ 无需大屏归属校验，create_by 记录操作人")
        void shouldCreateFromRequestBodyWithoutPanelCheck() {
            TemplateRequest request = new TemplateRequest();
            request.setName("裸模板");
            request.setPanelStyle("{}");
            request.setPanelData("[]");

            templateService.save(request, "op");

            verify(panelService, never()).assureWriteAccess(anyLong(), anyString());
            ArgumentCaptor<BiPanelTemplate> captor = ArgumentCaptor.forClass(BiPanelTemplate.class);
            verify(templateMapper).insert(captor.capture());
            assertEquals("op", captor.getValue().getCreateBy());
        }
    }

    // ═══ 模板分类（ops/overview/monitor 页签数据源）//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB ═══

    @Nested
    @DisplayName("save - 模板分类")
    class CategoryTests {

        @Test
        @DisplayName("新增：category=ops → 落库为 ops")
        void shouldSaveCategoryOnCreate() {
            TemplateRequest request = new TemplateRequest();
            request.setName("运营看板模板");
            request.setCategory("ops");

            templateService.save(request, "op");

            ArgumentCaptor<BiPanelTemplate> captor = ArgumentCaptor.forClass(BiPanelTemplate.class);
            verify(templateMapper).insert(captor.capture());
            assertEquals("ops", captor.getValue().getCategory());
        }

        @Test
        @DisplayName("新增：category 为空 → 落库为 null（未分类）")
        void shouldSaveNullCategoryWhenBlank() {
            TemplateRequest request = new TemplateRequest();
            request.setName("未分类模板");
            request.setCategory("  ");

            templateService.save(request, "op");

            ArgumentCaptor<BiPanelTemplate> captor = ArgumentCaptor.forClass(BiPanelTemplate.class);
            verify(templateMapper).insert(captor.capture());
            assertEquals(null, captor.getValue().getCategory());
        }

        @Test
        @DisplayName("新增：非法分类 → 400，不 insert")
        void shouldRejectInvalidCategory() {
            TemplateRequest request = new TemplateRequest();
            request.setName("非法分类模板");
            request.setCategory("hacker");

            BusinessException e = assertThrows(BusinessException.class,
                    () -> templateService.save(request, "op"));
            assertEquals(400, e.getCode());
            verify(templateMapper, never()).insert(any(BiPanelTemplate.class));
        }

        @Test
        @DisplayName("更新：category=overview → 落库为 overview")
        void shouldUpdateCategory() {
            when(templateMapper.selectById(1L)).thenReturn(template(1L, "self", "op"));
            TemplateRequest request = new TemplateRequest();
            request.setId(1L);
            request.setCategory("OVERVIEW");

            templateService.save(request, "op");

            ArgumentCaptor<BiPanelTemplate> captor = ArgumentCaptor.forClass(BiPanelTemplate.class);
            verify(templateMapper).updateById(captor.capture());
            assertEquals("overview", captor.getValue().getCategory());
        }

        //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH：create_by 只取网关操作人，不再回退请求体伪造值
        @Test
        @DisplayName("新增：operator 缺失 → 401，不 insert（不再回退 request.createBy）")
        void shouldRejectSaveWithoutOperator() {
            TemplateRequest request = new TemplateRequest();
            request.setName("无主模板");
            request.setCreateBy("mallory");

            BusinessException e = assertThrows(BusinessException.class,
                    () -> templateService.save(request, " "));
            assertEquals(401, e.getCode());
            verify(templateMapper, never()).insert(any(BiPanelTemplate.class));
        }
    }

    // ═══ COD-AUTH：/usages 读路径仅模板创建者可查 //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB ═══

    @Nested
    @DisplayName("listUsages - 模板使用记录归属校验")
    class UsagesReadAccessTests {

        @Test
        @DisplayName("模板创建者 → 可查使用记录")
        void shouldListByOwner() {
            when(templateMapper.selectMetaById(7L)).thenReturn(template(7L, "self", "op"));
            when(templateUsageMapper.selectByTemplateId(7L)).thenReturn(Collections.emptyList());

            var result = templateService.listUsages(7L, "op");

            assertTrue(result.isEmpty());
            verify(templateUsageMapper).selectByTemplateId(7L);
        }

        @Test
        @DisplayName("非创建者 → 403，不查使用记录（防枚举他人面板清单）")
        void shouldRejectListByNonOwner() {
            when(templateMapper.selectMetaById(7L)).thenReturn(template(7L, "self", "alice"));

            BusinessException e = assertThrows(BusinessException.class,
                    () -> templateService.listUsages(7L, "mallory"));
            assertEquals(403, e.getCode());
            verify(templateUsageMapper, never()).selectByTemplateId(anyLong());
        }

        @Test
        @DisplayName("admin → 可查（与模板写口径一致的豁免）")
        void shouldListByAdmin() {
            when(templateMapper.selectMetaById(7L)).thenReturn(template(7L, "self", "alice"));
            when(templateUsageMapper.selectByTemplateId(7L)).thenReturn(Collections.emptyList());

            assertTrue(templateService.listUsages(7L, "admin").isEmpty());
        }

        @Test
        @DisplayName("历史无主模板（createBy 为空）→ 放行（同写口径）")
        void shouldListLegacyOwnerlessTemplate() {
            when(templateMapper.selectMetaById(7L)).thenReturn(template(7L, "self", null));
            when(templateUsageMapper.selectByTemplateId(7L)).thenReturn(Collections.emptyList());

            assertTrue(templateService.listUsages(7L, "whoever").isEmpty());
        }

        @Test
        @DisplayName("模板不存在 → 抛业务异常")
        void shouldThrowWhenTemplateMissing() {
            when(templateMapper.selectMetaById(99L)).thenReturn(null);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> templateService.listUsages(99L, "op"));
            assertTrue(e.getMessage().contains("不存在"));
            verify(templateUsageMapper, never()).selectByTemplateId(anyLong());
        }
    }
}
