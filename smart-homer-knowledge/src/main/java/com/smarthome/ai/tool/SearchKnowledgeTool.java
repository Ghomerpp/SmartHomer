package com.smarthome.ai.tool;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.config.KnowledgeProperties;
import com.smarthome.ai.dto.resp.knowledge.KnowledgeSearchResult;
import com.smarthome.ai.service.knowledge.KnowledgeSearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * 知识库检索工具：用户问文档/规则/手册/FAQ 时，先检索知识库再回答
 */
@Component
public class SearchKnowledgeTool implements BaseTool {

    private static final Logger log = LoggerFactory.getLogger(SearchKnowledgeTool.class);

    private static final String PARAMETERS_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "query": {
                  "type": "string",
                  "description": "要检索的问题或关键词，尽量保留用户原话"
                },
                "top_k": {
                  "type": "integer",
                  "minimum": 1,
                  "maximum": 10,
                  "description": "返回的知识片段数量，默认 8"
                }
              },
              "required": ["query"]
            }
            """;

    private final KnowledgeSearchService knowledgeSearchService;
    private final KnowledgeProperties properties;

    public SearchKnowledgeTool(KnowledgeSearchService knowledgeSearchService,
                               KnowledgeProperties properties) {
        this.knowledgeSearchService = knowledgeSearchService;
        this.properties = properties;
    }

    @Override
    public String getToolName() {
        return "search_knowledge";
    }

    @Override
    public String getToolDescription() {
        return "检索本地知识库（用户上传的 PDF/Markdown/TXT 等文档）。"
                + "当用户询问文档内容、酒店规则、手册、FAQ、政策、菜单等知识类问题时使用。"
                + "询问某天菜单时，query 尽量带上星期和餐段，例如：周三 早餐 午餐 晚餐 完整菜单。"
                + "回答必须基于检索结果，并标注来源。";
    }

    @Override
    public String getParametersSchema() {
        return PARAMETERS_SCHEMA;
    }

    @Override
    public ToolResult execute(Map<String, Object> args) {
        String query = stringArg(args, "query");
        if (!StringUtils.hasText(query)) {
            return ToolResult.failure("请提供要查询的问题");
        }
        Integer topK = intArg(args, "top_k");
        if (topK == null || topK <= 0) {
            topK = properties.getSearchTopK();
        }

        try {
            List<KnowledgeSearchResult> results = knowledgeSearchService.search(query, topK);
            if (results.isEmpty()) {
                return ToolResult.success("知识库中没有找到相关内容。", List.of());
            }
            String message = "已检索到 " + results.size()
                    + " 个知识片段，请基于片段回答，并标注文档标题/页码等来源。";
            return ToolResult.success(message, results);
        } catch (BusinessException e) {
            log.warn("知识库检索失败: {}", e.getMessage());
            return ToolResult.failure(e.getMessage());
        }
    }

    private String stringArg(Map<String, Object> args, String key) {
        Object value = args.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private Integer intArg(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        return null;
    }
}
