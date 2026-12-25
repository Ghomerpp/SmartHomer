package com.smarthome.ai.service.menu;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.config.MenuProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class MenuImageStorageService {

    private static final Logger log = LoggerFactory.getLogger(MenuImageStorageService.class);
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");
    private static final String URL_PREFIX = "/media/menu/";
    private static final long MAX_GENERATED_BYTES = 10 * 1024 * 1024L;

    private final Path root;
    private final long maxBytes;
    private final HttpClient httpClient;

    public MenuImageStorageService(MenuProperties properties) {
        this.root = Paths.get(properties.getImageDir()).toAbsolutePath().normalize();
        this.maxBytes = Math.max(1, properties.getMaxImageSizeMb()) * 1024 * 1024;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public StoredImage save(MultipartFile file, Long hotelId) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "请选择要上传的图片");
        }
        if (hotelId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "hotelId 不能为空");
        }
        if (file.getSize() > maxBytes) {
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    "图片不能超过 " + (maxBytes / 1024 / 1024) + "MB");
        }
        String extension = extension(file.getOriginalFilename());
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new BusinessException(ResultCode.PARAM_ERROR,
                    "仅支持 jpg / jpeg / png / webp 图片");
        }
        try {
            return saveBytes(file.getBytes(), extension, hotelId);
        } catch (IOException e) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "保存菜单图片失败", e);
        }
    }

    public StoredImage saveFromUrl(String imageUrl, Long hotelId) {
        if (!StringUtils.hasText(imageUrl)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "图片地址不能为空");
        }
        if (hotelId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "hotelId 不能为空");
        }
        URI uri;
        try {
            uri = URI.create(imageUrl.trim());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "图片地址格式不正确");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "仅支持下载 http/https 图片");
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(45))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE,
                        "下载生成图片失败: HTTP " + response.statusCode());
            }
            byte[] bytes = response.body();
            if (bytes == null || bytes.length == 0) {
                throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "生成图片内容为空");
            }
            if (bytes.length > MAX_GENERATED_BYTES) {
                throw new BusinessException(ResultCode.PARAM_ERROR, "生成图片超过 10MB 限制");
            }
            String contentType = response.headers().firstValue("Content-Type").orElse("");
            String extension = resolveDownloadExtension(uri, contentType);
            return saveBytes(bytes, extension, hotelId);
        } catch (BusinessException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "下载生成图片被中断", e);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.SERVICE_UNAVAILABLE, "下载生成图片失败", e);
        }
    }

    private StoredImage saveBytes(byte[] bytes, String extension, Long hotelId) {
        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + extension;
        Path dir = root.resolve(String.valueOf(hotelId)).normalize();
        if (!dir.startsWith(root)) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "非法文件路径");
        }
        Path target = dir.resolve(fileName).normalize();
        try {
            Files.createDirectories(dir);
            Files.write(target, bytes);
            String url = URL_PREFIX + hotelId + "/" + fileName;
            log.info("菜单图片已保存: hotelId={}, url={}, size={}", hotelId, url, bytes.length);
            return new StoredImage(url, fileName, bytes.length);
        } catch (IOException e) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "保存菜单图片失败", e);
        }
    }

    private String resolveDownloadExtension(URI uri, String contentType) {
        String path = uri.getPath();
        if (StringUtils.hasText(path)) {
            int dot = path.lastIndexOf('.');
            if (dot >= 0 && dot < path.length() - 1) {
                String ext = path.substring(dot + 1).toLowerCase(Locale.ROOT);
                if (ALLOWED_EXTENSIONS.contains(ext)) {
                    return ext;
                }
            }
        }
        String type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        if (type.contains("jpeg") || type.contains("jpg")) {
            return "jpg";
        }
        if (type.contains("webp")) {
            return "webp";
        }
        return "png";
    }

    private String extension(String name) {
        if (!StringUtils.hasText(name)) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    }

    public record StoredImage(String url, String fileName, long size) {
    }
}
