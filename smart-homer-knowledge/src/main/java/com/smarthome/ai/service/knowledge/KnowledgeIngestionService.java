package com.smarthome.ai.service.knowledge;

public interface KnowledgeIngestionService {

    /**
     * 解析、切分并写入向量库。可重复执行：每次先清理旧内容再重建。
     */
    void ingest(Long documentId);

    /**
     * 清理文档的 chunk、向量和磁盘文件。可重复执行。
     */
    void purge(Long documentId);
}
