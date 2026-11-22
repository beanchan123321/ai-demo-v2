//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 行/字段权限配置归属校验回归（等保遗留 #3）
//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH：list 读路径按创建者隔离回归（create_by=operator 过滤、缺失 401）
package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.entity.BiFieldPermission;
import com.aidemo.api.bi.entity.BiRowPermission;
import com.aidemo.api.bi.mapper.BiFieldPermissionMapper;
import com.aidemo.api.bi.mapper.BiRowPermissionMapper;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PermissionServiceImpl 单元测试（等保遗留 #3 修复回归）：
 * 行/字段权限配置新增记录 create_by=操作人；更新/删除前 selectById 并按
 * 「创建者本人 / admin / create_by 为 NULL 或 "system" 放行，其余 403」校验，
 * 口径与 PanelServiceImpl#assureWriteAccess 一致；越权一律零副作用。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PermissionServiceImpl - 行/字段权限归属校验")
class PermissionServiceImplTest {

    @Mock
    private BiRowPermissionMapper rowPermissionMapper;
    @Mock
    private BiFieldPermissionMapper fieldPermissionMapper;

    @InjectMocks
    private PermissionServiceImpl permissionService;

    private BiRowPermission row(Long id, String createBy) {
        BiRowPermission entity = new BiRowPermission();
        entity.setId(id);
        entity.setDatasetId(5L);
        entity.setTargetType("user");
        entity.setTargetId(1L);
        entity.setFieldName("dept");
        entity.setCreateBy(createBy);
        return entity;
    }

    private BiFieldPermission field(Long id, String createBy) {
        BiFieldPermission entity = new BiFieldPermission();
        entity.setId(id);
        entity.setDatasetId(5L);
        entity.setFieldName("phone");
        entity.setPermission("masked");
        //@AI-GEN:2026-11-16 [MOD] by [GLM] CHB 补脱敏规则：saveFieldPermission 新增「masked 必须携带规则」校验
        entity.setMaskRule("phone");
        entity.setCreateBy(createBy);
        return entity;
    }

    // ═══ 行级权限：删除归属校验 ═══

    @Nested
    @DisplayName("deleteRowPermission - 行级权限删除归属")
    class RowDeleteTests {

        @Test
        @DisplayName("创建者本人删除 → 通过")
        void shouldDeleteByOwner() {
            when(rowPermissionMapper.selectById(1L)).thenReturn(row(1L, "op"));

            permissionService.deleteRowPermission(1L, "op");

            verify(rowPermissionMapper).deleteById(1L);
        }

        @Test
        @DisplayName("越权删除 → 403，零副作用（不执行 deleteById）")
        void shouldRejectDeleteByNonOwner() {
            when(rowPermissionMapper.selectById(1L)).thenReturn(row(1L, "alice"));

            BusinessException e = assertThrows(BusinessException.class,
                    () -> permissionService.deleteRowPermission(1L, "mallory"));
            assertEquals(403, e.getCode());
            verify(rowPermissionMapper, never()).deleteById(anyLong());
        }

        @Test
        @DisplayName("admin 删除他人配置 → 通过")
        void shouldDeleteByAdmin() {
            when(rowPermissionMapper.selectById(1L)).thenReturn(row(1L, "alice"));

            permissionService.deleteRowPermission(1L, "admin");

            verify(rowPermissionMapper).deleteById(1L);
        }

        @Test
        @DisplayName("历史无主配置（create_by 为 NULL）→ 放行（与 assureWriteAccess 口径一致，不回填）")
        void shouldDeleteLegacyOwnerlessRow() {
            when(rowPermissionMapper.selectById(1L)).thenReturn(row(1L, null));

            permissionService.deleteRowPermission(1L, "whoever");

            verify(rowPermissionMapper).deleteById(1L);
        }

        @Test
        @DisplayName("system 历史占位（create_by=system）→ 视同无主放行")
        void shouldDeleteSystemPlaceholderRow() {
            when(rowPermissionMapper.selectById(1L)).thenReturn(row(1L, "system"));

            permissionService.deleteRowPermission(1L, "whoever");

            verify(rowPermissionMapper).deleteById(1L);
        }

        @Test
        @DisplayName("配置不存在 → 抛「权限配置不存在」，不做删除")
        void shouldThrowWhenRowMissing() {
            when(rowPermissionMapper.selectById(99L)).thenReturn(null);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> permissionService.deleteRowPermission(99L, "op"));
            assertTrue(e.getMessage().contains("权限配置不存在"));
            verify(rowPermissionMapper, never()).deleteById(anyLong());
        }
    }

    // ═══ 行级权限：保存归属（create_by 记录 + 更新前校验） ═══

    @Nested
    @DisplayName("saveRowPermission - 行级权限保存归属")
    class RowSaveTests {

        @Test
        @DisplayName("新增 → create_by 记录操作人（忽略客户端伪造值）")
        void shouldRecordCreateByOnInsert() {
            BiRowPermission entity = row(null, "mallory"); // 客户端试图伪造 create_by

            permissionService.saveRowPermission(entity, "op");

            ArgumentCaptor<BiRowPermission> captor = ArgumentCaptor.forClass(BiRowPermission.class);
            verify(rowPermissionMapper).insert(captor.capture());
            assertEquals("op", captor.getValue().getCreateBy());
        }

        @Test
        @DisplayName("越权更新他人配置 → 403，零副作用（不执行 updateById）")
        void shouldRejectUpdateByNonOwner() {
            when(rowPermissionMapper.selectById(1L)).thenReturn(row(1L, "alice"));
            BiRowPermission entity = row(1L, null);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> permissionService.saveRowPermission(entity, "mallory"));
            assertEquals(403, e.getCode());
            verify(rowPermissionMapper, never()).updateById(any(BiRowPermission.class));
        }

        @Test
        @DisplayName("创建者本人更新 → 通过")
        void shouldUpdateByOwner() {
            when(rowPermissionMapper.selectById(1L)).thenReturn(row(1L, "op"));
            BiRowPermission entity = row(1L, null);

            permissionService.saveRowPermission(entity, "op");

            verify(rowPermissionMapper).updateById(entity);
        }

        @Test
        @DisplayName("更新目标不存在 → 抛「权限配置不存在」")
        void shouldThrowWhenUpdateTargetMissing() {
            when(rowPermissionMapper.selectById(99L)).thenReturn(null);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> permissionService.saveRowPermission(row(99L, null), "op"));
            assertTrue(e.getMessage().contains("权限配置不存在"));
            verify(rowPermissionMapper, never()).updateById(any(BiRowPermission.class));
        }
    }

    // ═══ 字段权限：删除归属校验 ═══

    @Nested
    @DisplayName("deleteFieldPermission - 字段权限删除归属")
    class FieldDeleteTests {

        @Test
        @DisplayName("创建者本人删除 → 通过")
        void shouldDeleteByOwner() {
            when(fieldPermissionMapper.selectById(2L)).thenReturn(field(2L, "op"));

            permissionService.deleteFieldPermission(2L, "op");

            verify(fieldPermissionMapper).deleteById(2L);
        }

        @Test
        @DisplayName("越权删除 → 403，零副作用（不执行 deleteById）")
        void shouldRejectDeleteByNonOwner() {
            when(fieldPermissionMapper.selectById(2L)).thenReturn(field(2L, "alice"));

            BusinessException e = assertThrows(BusinessException.class,
                    () -> permissionService.deleteFieldPermission(2L, "mallory"));
            assertEquals(403, e.getCode());
            verify(fieldPermissionMapper, never()).deleteById(anyLong());
        }

        @Test
        @DisplayName("历史无主配置（create_by 为 NULL）→ 放行")
        void shouldDeleteLegacyOwnerlessField() {
            when(fieldPermissionMapper.selectById(2L)).thenReturn(field(2L, null));

            permissionService.deleteFieldPermission(2L, "whoever");

            verify(fieldPermissionMapper).deleteById(2L);
        }

        @Test
        @DisplayName("配置不存在 → 抛「权限配置不存在」，不做删除")
        void shouldThrowWhenFieldMissing() {
            when(fieldPermissionMapper.selectById(99L)).thenReturn(null);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> permissionService.deleteFieldPermission(99L, "op"));
            assertTrue(e.getMessage().contains("权限配置不存在"));
            verify(fieldPermissionMapper, never()).deleteById(anyLong());
        }
    }

    // ═══ 字段权限：保存归属 ═══

    @Nested
    @DisplayName("saveFieldPermission - 字段权限保存归属")
    class FieldSaveTests {

        @Test
        @DisplayName("新增 → create_by 记录操作人")
        void shouldRecordCreateByOnInsert() {
            BiFieldPermission entity = field(null, null);

            permissionService.saveFieldPermission(entity, "op");

            ArgumentCaptor<BiFieldPermission> captor = ArgumentCaptor.forClass(BiFieldPermission.class);
            verify(fieldPermissionMapper).insert(captor.capture());
            assertEquals("op", captor.getValue().getCreateBy());
        }

        @Test
        @DisplayName("越权更新他人配置 → 403，零副作用（不执行 updateById）")
        void shouldRejectUpdateByNonOwner() {
            when(fieldPermissionMapper.selectById(2L)).thenReturn(field(2L, "alice"));

            BusinessException e = assertThrows(BusinessException.class,
                    () -> permissionService.saveFieldPermission(field(2L, null), "mallory"));
            assertEquals(403, e.getCode());
            verify(fieldPermissionMapper, never()).updateById(any(BiFieldPermission.class));
        }

        @Test
        @DisplayName("system 历史占位 → 视同无主，任意操作人可更新")
        void shouldUpdateSystemPlaceholderField() {
            when(fieldPermissionMapper.selectById(2L)).thenReturn(field(2L, "system"));

            permissionService.saveFieldPermission(field(2L, null), "whoever");

            verify(fieldPermissionMapper).updateById(any(BiFieldPermission.class));
        }

        @Test
        @DisplayName("admin 更新他人配置 → 通过")
        void shouldUpdateByAdmin() {
            when(fieldPermissionMapper.selectById(2L)).thenReturn(field(2L, "alice"));

            permissionService.saveFieldPermission(field(2L, null), "admin");

            verify(fieldPermissionMapper).updateById(any(BiFieldPermission.class));
        }
    }

    // ═══ COD-AUTH：list 读路径按创建者隔离（create_by=operator 过滤，历史 NULL 行 fail-closed 隐藏） ═══

    @Nested
    @DisplayName("listRowPermissions / listFieldPermissions - 读路径创建者隔离")
    class ListOwnerFilterTests {

        @Test
        @DisplayName("行级权限列表 → mapper 收到 operator 过滤参数")
        void shouldPassOperatorToRowListQuery() {
            when(rowPermissionMapper.selectByDatasetId(5L, "op")).thenReturn(List.of(row(1L, "op")));

            List<BiRowPermission> list = permissionService.listRowPermissions(5L, "op");

            assertEquals(1, list.size());
            verify(rowPermissionMapper).selectByDatasetId(5L, "op");
        }

        @Test
        @DisplayName("行级权限列表 operator 缺失 → 401，不查询")
        void shouldRejectRowListWithoutOperator() {
            BusinessException e = assertThrows(BusinessException.class,
                    () -> permissionService.listRowPermissions(5L, " "));
            assertEquals(401, e.getCode());
            verify(rowPermissionMapper, never()).selectByDatasetId(anyLong(), any());
        }

        @Test
        @DisplayName("字段权限列表 → mapper 收到 operator 过滤参数")
        void shouldPassOperatorToFieldListQuery() {
            when(fieldPermissionMapper.selectByDatasetId(5L, "op")).thenReturn(List.of(field(2L, "op")));

            List<BiFieldPermission> list = permissionService.listFieldPermissions(5L, "op");

            assertEquals(1, list.size());
            verify(fieldPermissionMapper).selectByDatasetId(5L, "op");
        }

        @Test
        @DisplayName("字段权限列表 operator 缺失 → 401，不查询")
        void shouldRejectFieldListWithoutOperator() {
            BusinessException e = assertThrows(BusinessException.class,
                    () -> permissionService.listFieldPermissions(5L, null));
            assertEquals(401, e.getCode());
            verify(fieldPermissionMapper, never()).selectByDatasetId(anyLong(), any());
        }
    }
}
