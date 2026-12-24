package com.smarthome.ai.service.device;

import com.smarthome.ai.dto.ha.HomeAssistantState;
import com.smarthome.ai.dto.resp.device.DeviceView;

import java.util.List;

/**
 * 设备查询与名称映射
 */
public interface DeviceService {

    /**
     * 把用户说的设备名映射成 Home Assistant 实体
     *
     * @param deviceName 用户说法，如"客厅灯"
     * @param domain     设备域，如 light / switch / cover / climate
     * @throws com.smarthome.ai.common.exception.BusinessException 找不到或多台匹配时抛出
     */
    HomeAssistantState resolveDevice(String deviceName, String domain);

    /**
     * 生成给大模型看的真实设备清单，避免模型编造不存在的设备
     */
    String buildDeviceContext();

    /**
     * 设备列表：本地元数据 + HA 实时在线状态
     */
    List<DeviceView> listDevices();
}
