package com.smarthome.ai.controller.knowledge;

import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.dto.req.knowledge.KnowledgeBaseCreateRequest;
import com.smarthome.ai.dto.req.knowledge.KnowledgeBaseUpdateRequest;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeBaseView;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeDocumentPreviewView;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeDocumentView;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeSearchResult;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeUploadResult;
import com.smarthome.ai.service.knowledge.KnowledgeBaseService;
import com.smarthome.ai.service.knowledge.KnowledgeDocumentService;
import com.smarthome.ai.service.knowledge.KnowledgeSearchService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class KnowledgeController {

    private final KnowledgeDocumentService documentService;
    private final KnowledgeSearchService searchService;
    private final KnowledgeBaseService knowledgeBaseService;

    public KnowledgeController(KnowledgeDocumentService documentService,
                               KnowledgeSearchService searchService,
                               KnowledgeBaseService knowledgeBaseService) {
        this.documentService = documentService;
        this.searchService = searchService;
        this.knowledgeBaseService = knowledgeBaseService;
    }

    @GetMapping("/knowledge-bases")
    public Result<List<KnowledgeBaseView>> listBases() {
        return Result.success(knowledgeBaseService.list());
    }

    @PostMapping("/knowledge-bases")
    public Result<KnowledgeBaseView> createBase(@Valid @RequestBody KnowledgeBaseCreateRequest request) {
        return Result.success(knowledgeBaseService.create(request));
    }

    @PutMapping("/knowledge-bases/{id}")
    public Result<KnowledgeBaseView> updateBase(@PathVariable("id") Long id,
                                                @Valid @RequestBody KnowledgeBaseUpdateRequest request) {
        return Result.success(knowledgeBaseService.update(id, request));
    }

    @DeleteMapping("/knowledge-bases/{id}")
    public Result<Void> deleteBase(@PathVariable("id") Long id) {
        knowledgeBaseService.delete(id);
        return Result.success();
    }

    @PostMapping(value = "/knowledge-documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<KnowledgeUploadResult> upload(@RequestPart("file") MultipartFile file,
                                                @RequestParam(value = "title", required = false) String title,
                                                @RequestParam(value = "docType", required = false) String docType,
                                                @RequestParam(value = "knowledgeBaseId", required = false) Long knowledgeBaseId) {
        return Result.success(documentService.upload(file, title, docType, knowledgeBaseId));
    }

    @GetMapping("/knowledge-documents")
    public Result<List<KnowledgeDocumentView>> list(
            @RequestParam(value = "knowledgeBaseId", required = false) Long knowledgeBaseId) {
        return Result.success(documentService.list(knowledgeBaseId));
    }

    @GetMapping("/knowledge-documents/{id}")
    public Result<KnowledgeDocumentView> get(@PathVariable("id") Long id) {
        return Result.success(documentService.get(id));
    }

    @GetMapping("/knowledge-documents/{id}/chunks")
    public Result<KnowledgeDocumentPreviewView> preview(@PathVariable("id") Long id) {
        return Result.success(documentService.preview(id));
    }

    @DeleteMapping("/knowledge-documents/{id}")
    public Result<Void> delete(@PathVariable("id") Long id) {
        documentService.delete(id);
        return Result.success();
    }

    @PostMapping("/knowledge-documents/{id}/index-tasks")
    public Result<KnowledgeDocumentView> reindex(@PathVariable("id") Long id) {
        return Result.success(documentService.reindex(id));
    }

    @GetMapping("/knowledge-chunks")
    public Result<List<KnowledgeSearchResult>> search(@RequestParam("query") String query,
                                                      @RequestParam(value = "topK", required = false) Integer topK) {
        return Result.success(searchService.search(query, topK));
    }
}
