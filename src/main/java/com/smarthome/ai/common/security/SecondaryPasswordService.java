package com.smarthome.ai.common.security;

import com.smarthome.ai.common.exception.BusinessException;
import com.smarthome.ai.common.result.ResultCode;
import com.smarthome.ai.config.AuthProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 高权限操作的二级密码校验。密码从配置/环境变量读取，默认仅用于本地测试。
 */
@Component
public class SecondaryPasswordService {

    private final byte[] expected;

    public SecondaryPasswordService(AuthProperties properties) {
        String value = properties.getSecondaryPassword();
        this.expected = (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
    }

    public void require(String password) {
        byte[] actual = (password == null ? "" : password).getBytes(StandardCharsets.UTF_8);
        if (!StringUtils.hasText(password) || !MessageDigest.isEqual(expected, actual)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "二级密码错误");
        }
    }
}
