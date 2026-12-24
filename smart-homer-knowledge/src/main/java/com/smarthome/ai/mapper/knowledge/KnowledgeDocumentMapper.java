package com.smarthome.ai.mapper.knowledge;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smarthome.ai.entity.knowledge.KnowledgeDocument;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface KnowledgeDocumentMapper extends BaseMapper<KnowledgeDocument> {

    /**
     * 锁定文档行，让同一文档的入队/删除/重建在数据库里串行执行。
     * 必须在事务中调用，事务结束自动释放。
     */
    @Select("SELECT id FROM knowledge_document WHERE id = #{id} FOR UPDATE")
    Long lockById(@Param("id") Long id);
}
