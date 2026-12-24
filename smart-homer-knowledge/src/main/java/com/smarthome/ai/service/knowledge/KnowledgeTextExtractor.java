package com.smarthome.ai.service.knowledge;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class KnowledgeTextExtractor {

    public String extract(Path path, String fileName) {
        String extension = extension(fileName);
        try {
            String text;
            if ("md".equals(extension) || "markdown".equals(extension) || "txt".equals(extension)) {
                text = Files.readString(path, StandardCharsets.UTF_8);
            } else {
                List<Document> documents = new TikaDocumentReader(new FileSystemResource(path.toFile())).get();
                text = documents.stream()
                        .map(Document::getText)
                        .collect(Collectors.joining("\n\n"));
            }
            if (!StringUtils.hasText(text)) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "未能从文件中提取文本");
            }
            return text;
        } catch (BusinessException e) {
            throw e;
        } catch (IOException e) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "读取知识文件失败", e);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "解析知识文件失败: " + e.getMessage(), e);
        }
    }

    private String extension(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot >= 0 ? fileName.substring(dot + 1).toLowerCase() : "";
    }
}
