package com.smarthome.ai.common.security;

import com.smarthome.ai.service.auth.StaffTokenService;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.config.AuthProperties;
import com.smarthome.ai.entity.auth.StaffUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StaffTokenServiceTest {

    private StaffTokenService tokenService;
    private StaffUser user;
    private final Map<String, String> store = new HashMap<>();

    @BeforeEach
    void setUp() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        doAnswer(invocation -> {
            store.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(ops).set(anyString(), anyString(), any(Duration.class));
        when(ops.get(anyString())).thenAnswer(invocation -> store.get(invocation.getArgument(0)));
        when(redis.delete(anyString())).thenAnswer(invocation -> store.remove(invocation.getArgument(0)) != null);

        AuthProperties properties = new AuthProperties();
        properties.setTokenTtlHours(72);
        tokenService = new StaffTokenService(redis, new ObjectMapper(), properties);

        user = new StaffUser();
        user.setId(10L);
        user.setUsername("frontdesk");
        user.setDisplayName("前台");
        user.setRole(StaffPrincipal.ROLE_FRONT_DESK);
        user.setHotelId(1L);
    }

    @Test
    void shouldIssueAndVerifyToken() {
        StaffTokenService.TokenResult result = tokenService.issue(user);

        StaffPrincipal principal = tokenService.verify(result.token());

        assertThat(principal).isNotNull();
        assertThat(principal.staffId()).isEqualTo(10L);
        assertThat(principal.username()).isEqualTo("frontdesk");
        assertThat(principal.role()).isEqualTo(StaffPrincipal.ROLE_FRONT_DESK);
        assertThat(principal.hotelId()).isEqualTo(1L);
        assertThat(result.expiresAt()).isNotNull();
        assertThat(store).hasSize(1);
    }

    @Test
    void shouldRejectTamperedOrEmptyToken() {
        String token = tokenService.issue(user).token();

        assertThat(tokenService.verify(token + "x")).isNull();
        assertThat(tokenService.verify("")).isNull();
        assertThat(tokenService.verify(null)).isNull();
    }

    @Test
    void shouldRevokeToken() {
        String token = tokenService.issue(user).token();

        tokenService.revoke(token);

        assertThat(tokenService.verify(token)).isNull();
    }
}
