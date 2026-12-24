package com.smarthome.ai.service.knowledge;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.config.KnowledgeProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class KnowledgeStorageService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeStorageService.class);

    private final Path root;

    public KnowledgeStorageService(KnowledgeProperties properties) {
        this.root = Paths.get(properties.getStorageRoot()).toAbsolutePath().normalize();
    }

    public StoredFile save(MultipartFile file, String tenantId) {
        String safeName = sanitize(file.getOriginalFilename());
        String relativeDir = tenantId + "/" + UUID.randomUUID();
        Path targetDir = root.resolve(relativeDir).normalize();
        if (!targetDir.startsWith(root)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "非法文件路径");
        }
        try {
            Files.createDirectories(targetDir);
            byte[] bytes = file.getBytes();
            Files.write(targetDir.resolve(safeName), bytes);
            return new StoredFile(relativeDir + "/" + safeName, sha256(bytes), bytes.length);
        } catch (IOException e) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "保存知识文件失败", e);
        }
    }

    public Path resolve(String storagePath) {
        Path path = root.resolve(storagePath).normalize();
        if (!path.startsWith(root)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "非法文件路径");
        }
        return path;
    }

    public void delete(String storagePath) {
        try {
            Files.deleteIfExists(resolve(storagePath));
        } catch (Exception e) {
            log.warn("删除知识文件失败: path={}, error={}", storagePath, e.getMessage());
        }
    }

    private String sanitize(String original) {
        String name = StringUtils.hasText(original) ? original : "upload.bin";
        name = name.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (!StringUtils.hasText(name)) {
            name = "upload.bin";
        }
        if (name.length() > 120) {
            int dot = name.lastIndexOf('.');
            String ext = dot > 0 ? name.substring(dot) : "";
            name = name.substring(0, 100) + ext;
        }
        return name;
    }

    private String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "计算文件哈希失败", e);
        }
    }

    public record StoredFile(String storagePath, String fileHash, long size) {
    }
}
