package com.aidemo.api.kb;

import com.aidemo.api.kb.base.controller.ApprovalController;
import com.aidemo.api.kb.base.controller.KbBaseController;
import com.aidemo.api.kb.base.controller.KbCategoryController;
import com.aidemo.api.kb.base.controller.KbDocumentController;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbCategory;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbApprovalRecordMapper;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbCategoryMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.service.ApprovalService;
import com.aidemo.api.kb.base.service.DocApprovalTarget;
import com.aidemo.api.kb.base.service.KbBaseService;
import com.aidemo.api.kb.base.service.KbCategoryService;
import com.aidemo.api.kb.base.service.KbChunkService;
import com.aidemo.api.kb.base.service.KbDocumentService;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.event.KbApprovedEvent;
import com.aidemo.api.kb.common.tenant.TenantInterceptor;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.handler.GlobalExceptionHandler;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web 层端到端冒烟测试（MockMvc + TenantInterceptor + GlobalExceptionHandler + Service）。
 * 覆盖：未鉴权拦截、知识库/分类树/文档/切片接口序列、删除保护、状态机审批与领域事件发布。
 */
@ExtendWith(MockitoExtension.class)
class KbPhase0SmokeTest {

    private static final long TENANT = 1L;
    private static final String BEAN2_ID = "378852044603129856";

    @Mock private KbBaseMapper baseMapper;
    @Mock private KbCategoryMapper categoryMapper;
    @Mock private KbDocumentMapper documentMapper;
    @Mock private KbChunkMapper chunkMapper;
    @Mock private KbApprovalRecordMapper recordMapper;
    @Mock private ApplicationEventPublisher publisher;

    private MockMvc mvc;

    @BeforeAll
    static void initAuth() {
        InternalAuthToken.configure("", true);
    }

    @AfterAll
    static void restoreAuth() {
        InternalAuthToken.configure("", false);
    }

    @BeforeEach
    void setUp() {
        SnowflakeIdGenerator ids = new SnowflakeIdGenerator(0, 0);
        KbBaseService baseService = new KbBaseService(baseMapper, categoryMapper, documentMapper, ids);
        KbCategoryService categoryService = new KbCategoryService(categoryMapper, documentMapper, baseService, ids);
        KbDocumentService docService = new KbDocumentService(documentMapper, chunkMapper, baseService, categoryService, ids);
        KbChunkService chunkService = new KbChunkService(chunkMapper, docService, ids);
        ApprovalService approvalService = new ApprovalService(
                List.of(new DocApprovalTarget(documentMapper)), recordMapper, ids, publisher);

        mvc = MockMvcBuilders
                .standaloneSetup(
                        new KbBaseController(baseService),
                        new KbCategoryController(categoryService),
                        new KbDocumentController(docService, chunkService),
                        new ApprovalController(approvalService))
                .setControllerAdvice(new GlobalExceptionHandler(null, null))
                .addInterceptors(new TenantInterceptor(TENANT))
                .build();
    }

    @Test
    void unauthenticatedRequestBlockedWith401() throws Exception {
        mvc.perform(get("/api/kb/bases"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void bean2EndToEndBaseCategoryDocAndApproveSmoke() throws Exception {
        // 1. 建知识库
        mvc.perform(post("/api/kb/bases")
                        .header("X-User-Id", BEAN2_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"研发知识库\",\"description\":\"Phase 0 冒烟\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.tenantId").value(1));

        // 2. 删存在子分类的分类被拒绝 409
        KbCategory cat = new KbCategory();
        cat.setId(10L);
        cat.setKbId(5L);
        cat.setParentId(0L);
        cat.setAncestors("0");
        when(categoryMapper.selectById(TENANT, 10L)).thenReturn(cat);
        when(categoryMapper.countChildren(TENANT, 10L)).thenReturn(1L);

        mvc.perform(delete("/api/kb/categories/10").header("X-User-Id", BEAN2_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(409));

        // 3. 建文档 + 加切片 + 提交 -> 通过审批 -> 发布 KbApprovedEvent
        KbBase kb = new KbBase();
        kb.setId(5L);
        when(baseMapper.selectById(TENANT, 5L)).thenReturn(kb);
        mvc.perform(post("/api/kb/documents")
                        .header("X-User-Id", BEAN2_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kbId\":5,\"categoryId\":10,\"title\":\"架构手册\",\"fileType\":\"md\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.approvalStatus").value("DRAFT"));

        KbDocument doc = new KbDocument();
        doc.setId(20L);
        doc.setKbId(5L);
        doc.setApprovalStatus("DRAFT");
        when(documentMapper.selectById(TENANT, 20L)).thenReturn(doc);
        mvc.perform(post("/api/kb/documents/20/auto-chunk")
                        .header("X-User-Id", BEAN2_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rawText\":\"第一章 概览\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        when(documentMapper.selectApprovalStatus(TENANT, 20L)).thenReturn("PENDING");
        when(documentMapper.casApprovalStatus(TENANT, 20L, "PENDING", "APPROVED", Long.parseLong(BEAN2_ID))).thenReturn(1);

        mvc.perform(post("/api/kb/approvals/DOC/20/approve")
                        .header("X-User-Id", BEAN2_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"冒烟通过\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.toStatus").value("APPROVED"));

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(publisher).publishEvent(captor.capture());
        KbApprovedEvent event = assertInstanceOf(KbApprovedEvent.class, captor.getValue());
        assertEquals(BizType.DOC, event.bizType());
        assertEquals(20L, event.bizId());
    }
}
