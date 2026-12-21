package com.smarthome.ai.event;

/**
 * 偏好抽取任务创建事件，在退房事务提交后投递到消息队列。
 */
public record PreferenceJobCreatedEvent(Long jobId, Long stayId, Long guestId) {
}
