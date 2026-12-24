package com.smarthome.ai.service.knowledge;

import com.smarthome.ai.dto.resp.knowledge.KnowledgeDocumentPreviewView;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeDocumentView;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeUploadResult;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface KnowledgeDocumentService {

    KnowledgeUploadResult upload(MultipartFile file, String title, String docType, Long knowledgeBaseId);

    List<KnowledgeDocumentView> list(Long knowledgeBaseId);

    KnowledgeDocumentView get(Long id);

    KnowledgeDocumentPreviewView preview(Long id);

    void delete(Long id);

    KnowledgeDocumentView reindex(Long id);
}
