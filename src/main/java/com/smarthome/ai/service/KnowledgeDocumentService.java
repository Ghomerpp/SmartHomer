package com.smarthome.ai.service;

import com.smarthome.ai.dto.resp.KnowledgeDocumentPreviewView;
import com.smarthome.ai.dto.resp.KnowledgeDocumentView;
import com.smarthome.ai.dto.resp.KnowledgeUploadResult;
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
