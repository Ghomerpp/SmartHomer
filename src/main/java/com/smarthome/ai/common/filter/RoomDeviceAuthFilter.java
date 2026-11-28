package com.smarthome.ai.common.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarthome.ai.common.result.Result;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.common.security.RoomDeviceContext;
import com.smarthome.ai.common.security.RoomDevicePrincipal;
import com.smarthome.ai.service.RoomDeviceService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 房间设备鉴权：/api/room/** 需要 X-Room-Token，/api/room/pair 除外。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RoomDeviceAuthFilter extends OncePerRequestFilter {

    private static final String PREFIX = "/api/room";
    private static final String PAIR_PATH = "/api/room/pair";

    private final RoomDeviceService roomDeviceService;
    private final ObjectMapper objectMapper;

    public RoomDeviceAuthFilter(RoomDeviceService roomDeviceService, ObjectMapper objectMapper) {
        this.roomDeviceService = roomDeviceService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!path.startsWith(PREFIX) || PAIR_PATH.equals(path)
                || "OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        RoomDevicePrincipal principal = roomDeviceService.authenticate(request.getHeader("X-Room-Token"));
        if (principal == null) {
            writeUnauthorized(response);
            return;
        }

        RoomDeviceContext.set(principal);
        try {
            filterChain.doFilter(request, response);
        } finally {
            RoomDeviceContext.clear();
        }
    }

    private void writeUnauthorized(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(objectMapper.writeValueAsString(
                Result.failed(ResultCode.UNAUTHORIZED, "房间设备未配对或凭证已失效")));
    }
}
