package com.smarthome.ai.service.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.common.constant.KnowledgeConstants;
import com.smarthome.ai.entity.knowledge.KnowledgeDocument;
import com.smarthome.ai.entity.knowledge.KnowledgeTask;
import com.smarthome.ai.mapper.knowledge.KnowledgeDocumentMapper;
import com.smarthome.ai.mapper.knowledge.KnowledgeTaskMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class KnowledgeTaskService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeTaskService.class);

    private final KnowledgeTaskMapper taskMapper;
    private final KnowledgeDocumentMapper documentMapper;

    public KnowledgeTaskService(KnowledgeTaskMapper taskMapper,
                                KnowledgeDocumentMapper documentMapper) {
        this.taskMapper = taskMapper;
        this.documentMapper = documentMapper;
    }

    public void enqueueIngest(KnowledgeDocument document) {
        enqueue(document, KnowledgeConstants.TASK_INGEST, true);
    }

    public void enqueueReindex(KnowledgeDocument document) {
        enqueue(document, KnowledgeConstants.TASK_REINDEX, true);
    }

    public void enqueueDelete(KnowledgeDocument document) {
        enqueue(document, KnowledgeConstants.TASK_DELETE, false);
    }

    private void enqueue(KnowledgeDocument document, String taskType, boolean dedupeIndexing) {
        // 锁住文档行：同一文档的“查重 + 插入”在数据库里串行，避免两个请求同时查到 0 条再各插一条
        documentMapper.lockById(document.getId());

        LambdaQueryWrapper<KnowledgeTask> active = new LambdaQueryWrapper<KnowledgeTask>()
                .eq(KnowledgeTask::getDocumentId, document.getId())
                .in(KnowledgeTask::getStatus,
                        KnowledgeConstants.TASK_STATUS_PENDING,
                        KnowledgeConstants.TASK_STATUS_PROCESSING);
        if (dedupeIndexing) {
            active.in(KnowledgeTask::getTaskType,
                    KnowledgeConstants.TASK_INGEST, KnowledgeConstants.TASK_REINDEX);
        } else {
            active.eq(KnowledgeTask::getTaskType, taskType);
        }
        Long existing = taskMapper.selectCount(active);
        if (existing != null && existing > 0) {
            log.info("已有相同的知识任务在处理中，跳过入队: documentId={}, type={}", document.getId(), taskType);
            return;
        }

        KnowledgeTask task = new KnowledgeTask();
        task.setTaskType(taskType);
        task.setDocumentId(document.getId());
        task.setKnowledgeBaseId(document.getKnowledgeBaseId());
        task.setTenantId(document.getTenantId());
        task.setStatus(KnowledgeConstants.TASK_STATUS_PENDING);
        task.setAttempts(0);
        task.setMaxAttempts(KnowledgeConstants.TASK_MAX_ATTEMPTS);
        task.setNextRetryAt(LocalDateTime.now());
        taskMapper.insert(task);
        log.info("知识任务已入队: id={}, type={}, documentId={}", task.getId(), taskType, document.getId());
    }

    /**
     * 文档删除后，尚未执行的索引任务已经没有意义，直接取消。
     */
    public void cancelPendingIndexing(Long documentId) {
        int canceled = taskMapper.update(null, new LambdaUpdateWrapper<KnowledgeTask>()
                .eq(KnowledgeTask::getDocumentId, documentId)
                .in(KnowledgeTask::getTaskType,
                        KnowledgeConstants.TASK_INGEST, KnowledgeConstants.TASK_REINDEX)
                .eq(KnowledgeTask::getStatus, KnowledgeConstants.TASK_STATUS_PENDING)
                .set(KnowledgeTask::getStatus, KnowledgeConstants.TASK_STATUS_CANCELED)
                .set(KnowledgeTask::getLastError, "文档已删除")
                .set(KnowledgeTask::getFinishedAt, LocalDateTime.now())
                .set(KnowledgeTask::getUpdatedAt, LocalDateTime.now()));
        if (canceled > 0) {
            log.info("已取消 {} 个待执行索引任务: documentId={}", canceled, documentId);
        }
    }

    /**
     * 先查候选，再逐条原子领取；claim 返回 0 说明被其他实例抢先，跳过。
     */
    public List<KnowledgeTask> claimBatch(String owner, int limit, int lockSeconds) {
        List<Long> candidates = taskMapper.selectPendingIds(limit);
        List<KnowledgeTask> claimed = new ArrayList<>();
        if (candidates == null || candidates.isEmpty()) {
            return claimed;
        }
        for (Long id : candidates) {
            if (taskMapper.claim(id, owner, lockSeconds) == 1) {
                KnowledgeTask task = taskMapper.selectById(id);
                if (task != null) {
                    claimed.add(task);
                }
            }
        }
        return claimed;
    }

    public void releaseExpired() {
        int released = taskMapper.releaseExpired();
        if (released > 0) {
            log.warn("回收超时知识任务 {} 个，重新进入待执行队列", released);
        }
    }

    public void markDone(KnowledgeTask task, String owner) {
        int rows = taskMapper.markDone(task.getId(), owner);
        if (rows == 0) {
            log.warn("任务完成时已被其他 Worker 接管或锁已过期: id={}", task.getId());
        }
    }

    /**
     * 失败后按已尝试次数计算退避时间；达到上限则标记 FAILED 等待人工处理。
     */
    public void handleFailure(KnowledgeTask task, String error) {
        KnowledgeTask latest = taskMapper.selectById(task.getId());
        if (latest == null) {
            return;
        }
        int attempts = latest.getAttempts() == null ? 1 : latest.getAttempts();
        int maxAttempts = latest.getMaxAttempts() == null
                ? KnowledgeConstants.TASK_MAX_ATTEMPTS : latest.getMaxAttempts();
        String message = truncate(error);

        LambdaUpdateWrapper<KnowledgeTask> update = new LambdaUpdateWrapper<KnowledgeTask>()
                .eq(KnowledgeTask::getId, task.getId())
                .eq(KnowledgeTask::getStatus, KnowledgeConstants.TASK_STATUS_PROCESSING)
                .eq(KnowledgeTask::getLockedBy, task.getLockedBy())
                .set(KnowledgeTask::getLockedBy, null)
                .set(KnowledgeTask::getLockedUntil, null)
                .set(KnowledgeTask::getLastError, message)
                .set(KnowledgeTask::getUpdatedAt, LocalDateTime.now());

        if (attempts >= maxAttempts) {
            update.set(KnowledgeTask::getStatus, KnowledgeConstants.TASK_STATUS_FAILED)
                    .set(KnowledgeTask::getFinishedAt, LocalDateTime.now());
            taskMapper.update(null, update);
            log.error("知识任务重试次数耗尽，标记失败: id={}, type={}, documentId={}, error={}",
                    task.getId(), task.getTaskType(), task.getDocumentId(), message);
            return;
        }

        LocalDateTime nextRetryAt = LocalDateTime.now().plusSeconds(backoffSeconds(attempts));
        update.set(KnowledgeTask::getStatus, KnowledgeConstants.TASK_STATUS_PENDING)
                .set(KnowledgeTask::getNextRetryAt, nextRetryAt);
        taskMapper.update(null, update);
        log.warn("知识任务执行失败，{} 秒后重试: id={}, attempts={}/{}, error={}",
                backoffSeconds(attempts), task.getId(), attempts, maxAttempts, message);
    }

    /**
     * 线程池拒绝任务时，把本次领取回滚，避免无谓消耗一次尝试次数。
     */
    public void release(KnowledgeTask task) {
        taskMapper.update(null, new LambdaUpdateWrapper<KnowledgeTask>()
                .eq(KnowledgeTask::getId, task.getId())
                .eq(KnowledgeTask::getStatus, KnowledgeConstants.TASK_STATUS_PROCESSING)
                .set(KnowledgeTask::getStatus, KnowledgeConstants.TASK_STATUS_PENDING)
                .set(KnowledgeTask::getLockedBy, null)
                .set(KnowledgeTask::getLockedUntil, null)
                .setSql("attempts = attempts - 1")
                .set(KnowledgeTask::getUpdatedAt, LocalDateTime.now()));
    }

    static int backoffSeconds(int attempts) {
        int exponent = Math.min(Math.max(attempts - 1, 0), 6);
        long seconds = (long) KnowledgeConstants.TASK_BACKOFF_BASE_SECONDS << exponent;
        return (int) Math.min(seconds, KnowledgeConstants.TASK_BACKOFF_MAX_SECONDS);
    }

    private String truncate(String error) {
        if (error == null) {
            return "unknown error";
        }
        return error.length() > 1000 ? error.substring(0, 1000) : error;
    }
}
