package com.smarthome.ai.common.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.StaffContext;
import com.smarthome.ai.common.security.StaffPrincipal;
import com.smarthome.ai.common.security.StaffTokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 员工接口鉴权：员工/管理/前台/清洁工端接口需要 Bearer Token。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class StaffAuthFilter extends OncePerRequestFilter {

    private static final List<String> PROTECTED_PREFIXES = List.of(
            "/api/v1/guests",
            "/api/v1/rooms",
            "/api/v1/stays",
            "/api/v1/staff-members",
            "/api/v1/admin",
            "/api/v1/auth/sessions/current",
            "/api/v1/cleaning-requests"
    );

    private final StaffTokenService tokenService;
    private final ObjectMapper objectMapper;

    public StaffAuthFilter(StaffTokenService tokenService, ObjectMapper objectMapper) {
        this.tokenService = tokenService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!isProtected(path) || "OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String header = request.getHeader("Authorization");
        String token = StringUtils.hasText(header) && header.startsWith("Bearer ")
                ? header.substring(7).trim() : null;
        StaffPrincipal principal = tokenService.verify(token);
        if (principal == null) {
            writeUnauthorized(response);
            return;
        }

        StaffContext.set(principal);
        try {
            filterChain.doFilter(request, response);
        } finally {
            StaffContext.clear();
        }
    }

    private boolean isProtected(String path) {
        return PROTECTED_PREFIXES.stream().anyMatch(path::startsWith);
    }

    private void writeUnauthorized(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(objectMapper.writeValueAsString(
                Result.failed(ResultCode.UNAUTHORIZED, "请先登录")));
    }
}
