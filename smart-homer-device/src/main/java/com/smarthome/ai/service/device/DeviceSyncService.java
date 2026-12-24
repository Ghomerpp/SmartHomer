package com.smarthome.ai.service.device;

import com.smarthome.ai.dto.resp.device.DeviceSyncResult;

/**
 * 把 Home Assistant 的设备同步到本地 device 表
 */
public interface DeviceSyncService {

    /**
     * 执行一次全量同步，定时任务和手动接口共用
     */
    DeviceSyncResult sync();
}
