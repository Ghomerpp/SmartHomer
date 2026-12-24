package com.smarthome.ai.service.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.common.security.StaffPrincipal;
import com.smarthome.ai.config.AuthProperties;
import com.smarthome.ai.entity.auth.StaffUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;

/**
 * 员工登录会话：随机 Token 作为 Key 存 Redis，TTL 由 auth.token-ttl-hours 控制。
 * Redis 只保存会话主体（员工 ID、用户名、角色等），不保存密码或密码哈希。
 */
@Service
public class StaffTokenService {

    private static final Logger log = LoggerFactory.getLogger(StaffTokenService.class);
    private static final String KEY_PREFIX = "auth:staff:session:";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final Duration ttl;

    public StaffTokenService(StringRedisTemplate redisTemplate,
                             ObjectMapper objectMapper,
                             AuthProperties properties) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.ttl = Duration.ofHours(Math.max(1, properties.getTokenTtlHours()));
    }

    public TokenResult issue(StaffUser user) {
        String token = randomToken();
        StaffPrincipal principal = new StaffPrincipal(user.getId(), user.getUsername(),
                user.getDisplayName(), user.getRole(), user.getHotelId());
        try {
            redisTemplate.opsForValue().set(key(token),
                    objectMapper.writeValueAsString(principal), ttl);
        } catch (Exception e) {
            throw new IllegalStateException("创建登录会话失败", e);
        }
        LocalDateTime expiresAt = LocalDateTime.now().plus(ttl);
        return new TokenResult(token, expiresAt);
    }

    public StaffPrincipal verify(String token) {
        if (!StringUtils.hasText(token)) {
            return null;
        }
        try {
            String json = redisTemplate.opsForValue().get(key(token));
            if (json == null) {
                return null;
            }
            return objectMapper.readValue(json, StaffPrincipal.class);
        } catch (Exception e) {
            log.warn("员工会话校验失败: {}", e.getMessage());
            return null;
        }
    }

    public void revoke(String token) {
        if (!StringUtils.hasText(token)) {
            return;
        }
        try {
            redisTemplate.delete(key(token));
        } catch (Exception e) {
            log.warn("注销员工会话失败: {}", e.getMessage());
        }
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String key(String token) {
        return KEY_PREFIX + token;
    }

    public record TokenResult(String token, LocalDateTime expiresAt) {
    }
}
