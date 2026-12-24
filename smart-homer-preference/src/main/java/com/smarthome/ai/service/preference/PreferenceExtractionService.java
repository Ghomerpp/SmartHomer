package com.smarthome.ai.service.preference;

/**
 * 从住客对话中抽取偏好候选
 */
public interface PreferenceExtractionService {

    /**
     * 管理员手动触发一次抽取。
     */
    void extractNow(Long stayId);

    /**
     * 执行一个已入队的抽取任务。
     */
    void runJob(Long jobId);

    /**
     * 经理复核定稿后调用：没有待复核候选时关闭任务并清理原始对话。
     */
    void onReviewCompleted(Long stayId);
}
