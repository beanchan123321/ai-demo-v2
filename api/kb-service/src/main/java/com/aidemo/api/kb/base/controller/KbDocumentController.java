package com.aidemo.api.kb.base.controller;

import com.aidemo.api.kb.base.dto.AutoChunkReq;
import com.aidemo.api.kb.base.dto.ChunkReq;
import com.aidemo.api.kb.base.dto.DocumentQuery;
import com.aidemo.api.kb.base.dto.DocumentReq;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.service.KbChunkService;
import com.aidemo.api.kb.base.service.KbDocumentService;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/kb")
public class KbDocumentController {

    private final KbDocumentService documentService;
    private final KbChunkService chunkService;

    public KbDocumentController(KbDocumentService documentService, KbChunkService chunkService) {
        this.documentService = documentService;
        this.chunkService = chunkService;
    }

    @PostMapping("/documents")
    public Result<KbDocument> create(@Valid @RequestBody DocumentReq req) {
        return Result.success(documentService.create(req));
    }

    @RequestMapping(value = {"/documents/{id}", "/documents/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<KbDocument> update(@PathVariable long id, @Valid @RequestBody DocumentReq req) {
        return Result.success(documentService.update(id, req));
    }

    @RequestMapping(value = {"/documents/{id}", "/documents/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> delete(@PathVariable long id) {
        documentService.delete(id);
        return Result.success();
    }

    @GetMapping("/documents/{id}")
    public Result<KbDocument> get(@PathVariable long id) {
        return Result.success(documentService.get(id));
    }

    @GetMapping("/documents")
    public Result<PageResult<KbDocument>> page(DocumentQuery query) {
        return Result.success(documentService.page(query));
    }

    @PostMapping("/documents/{docId}/chunks")
    public Result<KbChunk> addChunk(@PathVariable long docId, @Valid @RequestBody ChunkReq req) {
        return Result.success(chunkService.add(docId, req));
    }

    @PostMapping("/documents/{docId}/auto-chunk")
    public Result<List<KbChunk>> autoChunk(@PathVariable long docId,
                                           @Valid @RequestBody(required = false) AutoChunkReq req) {
        return Result.success(chunkService.autoChunk(docId, req));
    }

    @GetMapping("/documents/{docId}/chunks")
    public Result<List<KbChunk>> listChunks(@PathVariable long docId) {
        return Result.success(chunkService.list(docId));
    }

    @RequestMapping(value = {"/chunks/{id}", "/chunks/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<KbChunk> updateChunk(@PathVariable long id, @Valid @RequestBody ChunkReq req) {
        return Result.success(chunkService.update(id, req));
    }

    @RequestMapping(value = {"/chunks/{id}", "/chunks/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> deleteChunk(@PathVariable long id) {
        chunkService.delete(id);
        return Result.success();
    }
}
