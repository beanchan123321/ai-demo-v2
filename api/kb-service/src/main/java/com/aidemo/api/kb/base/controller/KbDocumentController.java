package com.aidemo.api.kb.base.controller;

import com.aidemo.api.kb.base.dto.AutoChunkReq;
import com.aidemo.api.kb.base.dto.DocumentQuery;
import com.aidemo.api.kb.base.dto.DocumentReq;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.service.KbChunkService;
import com.aidemo.api.kb.base.service.KbDocumentService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

@OperationLog(module = "知识库文档", operation = "文档与切片管理")
@RestController
@RequestMapping("/api/kb")
public class KbDocumentController {

    private final KbDocumentService documentService;
    private final KbChunkService chunkService;

    public KbDocumentController(KbDocumentService documentService, KbChunkService chunkService) {
        this.documentService = documentService;
        this.chunkService = chunkService;
    }

    @OperationLog(module = "知识库文档", operation = "上传文档", description = "上传文件并创建知识库文档")
    @PostMapping(value = "/documents/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<KbDocument> upload(@RequestParam long kbId,
                                     @RequestParam(required = false) Long categoryId,
                                     @RequestParam(required = false) Long deptId,
                                     @RequestParam(required = false) String shareType,
                                     @RequestParam(required = false) List<Long> aclDeptIds,
                                     @RequestParam(required = false) String title,
                                     @RequestParam(defaultValue = "false") boolean overwrite,
                                     @RequestPart("file") MultipartFile file) throws IOException {
        Path tmp = Files.createTempFile("kb-upload-", ".tmp");
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            return Result.success(documentService.upload(
                    kbId, categoryId, deptId, shareType, aclDeptIds, title,
                    file.getOriginalFilename(), tmp, overwrite));
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    @OperationLog(module = "知识库文档", operation = "新增文档", description = "创建知识库文档元数据")
    @PostMapping("/documents")
    public Result<KbDocument> create(@Valid @RequestBody DocumentReq req) {
        return Result.success(documentService.create(req));
    }

    @OperationLog(module = "知识库文档", operation = "更新文档", description = "修改知识库文档元数据")
    @RequestMapping(value = {"/documents/{id}", "/documents/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<KbDocument> update(@PathVariable long id, @Valid @RequestBody DocumentReq req) {
        return Result.success(documentService.update(id, req));
    }

    @OperationLog(module = "知识库文档", operation = "删除文档", description = "软删除知识库文档并清理切片与索引")
    @RequestMapping(value = {"/documents/{id}", "/documents/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> delete(@PathVariable long id) {
        documentService.delete(id);
        return Result.success();
    }

    @OperationLog(module = "知识库文档", operation = "查询文档详情", description = "根据ID查询知识库文档详情")
    @RequestMapping(value = {"/documents/{id}", "/documents/{id}/detail"}, method = {RequestMethod.GET, RequestMethod.POST})
    public Result<KbDocument> get(@PathVariable long id) {
        return Result.success(documentService.get(id));
    }

    @OperationLog(module = "知识库文档", operation = "查询文档版本链", description = "查询文档完整版本链列表")
    @RequestMapping(value = "/documents/{id}/versions", method = {RequestMethod.GET, RequestMethod.POST})
    public Result<List<KbDocument>> versions(@PathVariable long id) {
        return Result.success(documentService.listVersions(id));
    }

    @OperationLog(module = "知识库文档", operation = "分页查询文档", description = "按空间、分类、状态与生命周期分页查询文档")
    @PostMapping("/documents/list")
    public Result<PageResult<KbDocument>> pagePost(@RequestBody(required = false) DocumentQuery query) {
        return Result.success(documentService.page(query != null ? query : new DocumentQuery()));
    }

    @OperationLog(module = "知识库文档", operation = "分页查询文档", description = "按空间、分类、状态与生命周期分页查询文档")
    @GetMapping("/documents")
    public Result<PageResult<KbDocument>> page(DocumentQuery query) {
        return Result.success(documentService.page(query));
    }

    @OperationLog(module = "知识库文档", operation = "上传新版文档", description = "上传新版文档并自动归档旧版及清理旧检索索引")
    @PostMapping(value = "/documents/{id}/new-version", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<KbDocument> newVersion(@PathVariable long id,
                                         @RequestParam(required = false) Long categoryId,
                                         @RequestParam(required = false) Long deptId,
                                         @RequestParam(required = false) String shareType,
                                         @RequestParam(required = false) List<Long> aclDeptIds,
                                         @RequestParam(required = false) String title,
                                         @RequestParam(required = false) String effectiveUntil,
                                         @RequestPart("file") MultipartFile file) throws IOException {
        java.time.LocalDateTime until = (effectiveUntil != null && !effectiveUntil.isBlank())
                ? java.time.LocalDateTime.parse(effectiveUntil.trim()) : null;
        Path tmp = Files.createTempFile("kb-newver-", ".tmp");
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            return Result.success(documentService.newVersion(
                    id, categoryId, deptId, shareType, aclDeptIds, title, file.getOriginalFilename(), tmp, until));
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    @OperationLog(module = "知识库文档", operation = "归档下线文档", description = "将文档置为归档状态并移除向量/全文索引")
    @PostMapping("/documents/{id}/archive")
    public Result<KbDocument> archive(@PathVariable long id) {
        return Result.success(documentService.archive(id));
    }

    @OperationLog(module = "知识库文档", operation = "自动切片", description = "按空间切块策略对文档执行自动切片")
    @PostMapping("/documents/{docId}/auto-chunk")
    public Result<List<KbChunk>> autoChunk(@PathVariable long docId,
                                           @RequestBody(required = false) AutoChunkReq req) {
        return Result.success(chunkService.autoChunk(docId, req));
    }

    @OperationLog(module = "知识库文档", operation = "查询文档切片", description = "查询指定文档的切片列表")
    @RequestMapping(value = "/documents/{docId}/chunks", method = {RequestMethod.GET, RequestMethod.POST})
    public Result<List<KbChunk>> listChunks(@PathVariable long docId) {
        return Result.success(chunkService.list(docId));
    }

    @OperationLog(module = "知识库文档", operation = "重试语义加工", description = "定向重试慢通道图谱与Wiki合成，不影响检索索引")
    @PostMapping("/documents/{id}/retry-semantic")
    public Result<Void> retrySemantic(@PathVariable long id) {
        documentService.retrySemantic(id);
        return Result.success();
    }
}
