package com.smarthome.ai.config;

import com.smarthome.ai.common.security.PasswordHasher;
import com.smarthome.ai.common.security.StaffPrincipal;
import com.smarthome.ai.entity.auth.StaffUser;
import com.smarthome.ai.mapper.auth.StaffUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class StaffBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StaffBootstrap.class);

    private final StaffUserMapper staffUserMapper;
    private final AuthProperties properties;

    public StaffBootstrap(StaffUserMapper staffUserMapper, AuthProperties properties) {
        this.staffUserMapper = staffUserMapper;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isBootstrapEnabled()) {
            return;
        }
        Long count = staffUserMapper.selectCount(null);
        if (count != null && count > 0) {
            return;
        }
        if (!StringUtils.hasText(properties.getBootstrapAdminPassword())) {
            log.warn("未配置初始管理员密码，跳过管理员初始化");
            return;
        }

        StaffUser admin = new StaffUser();
        admin.setUsername(properties.getBootstrapAdminUsername());
        admin.setDisplayName("超级管理员");
        admin.setPasswordHash(PasswordHasher.hash(properties.getBootstrapAdminPassword()));
        admin.setRole(StaffPrincipal.ROLE_SUPER_ADMIN);
        admin.setStatus(1);
        staffUserMapper.insert(admin);
        log.warn("已创建初始超级管理员: username={}，请尽快修改默认密码", admin.getUsername());
    }
}
