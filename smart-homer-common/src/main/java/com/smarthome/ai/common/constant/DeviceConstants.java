package com.smarthome.ai.common.constant;

import java.util.Set;

/**
 * 设备控制参数范围，禁止在业务代码里写魔法数字
 */
public final class DeviceConstants {

    public static final int MIN_BRIGHTNESS = 0;
    public static final int MAX_BRIGHTNESS = 100;

    public static final int MIN_COLOR_TEMP = 2700;
    public static final int MAX_COLOR_TEMP = 6500;

    /**
     * 当前纳入设备同步与控制的 HA 域
     */
    public static final Set<String> CONTROLLABLE_DOMAINS =
            Set.of("light", "switch", "cover", "climate");

    private DeviceConstants() {
    }
}
