package com.smarthome.ai.service.knowledge;

import com.smarthome.ai.common.constant.KnowledgeConstants;
import com.smarthome.ai.config.KnowledgeProperties;
import com.smarthome.ai.entity.knowledge.KnowledgeTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * 知识库异步任务 Worker：定时抢任务、丢线程池执行、失败退避重试。
 * 任务的“领取”是数据库条件更新，多实例同时跑也只有一个能拿到。
 */
@Component
public class KnowledgeTaskWorker {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeTaskWorker.class);

    private final KnowledgeTaskService taskService;
    private final KnowledgeIngestionService ingestionService;
    private final KnowledgeProperties properties;
    private final Executor executor;
    private final String workerId = "knowledge-" + UUID.randomUUID().toString().substring(0, 8);

    public KnowledgeTaskWorker(KnowledgeTaskService taskService,
                               KnowledgeIngestionService ingestionService,
                               KnowledgeProperties properties,
                               @Qualifier("knowledgeIngestExecutor") Executor executor) {
        this.taskService = taskService;
        this.ingestionService = ingestionService;
        this.properties = properties;
        this.executor = executor;
    }

    @Scheduled(
            initialDelayString = "${knowledge.worker-initial-delay-ms:15000}",
            fixedDelayString = "${knowledge.worker-poll-interval-ms:5000}")
    public void poll() {
        if (!properties.isWorkerEnabled()) {
            return;
        }
        try {
            taskService.releaseExpired();
            List<KnowledgeTask> tasks = taskService.claimBatch(
                    workerId, properties.getWorkerBatchSize(), properties.getWorkerLockSeconds());
            for (KnowledgeTask task : tasks) {
                submit(task);
            }
        } catch (Exception e) {
            log.error("知识任务轮询异常", e);
        }
    }

    private void submit(KnowledgeTask task) {
        try {
            executor.execute(() -> execute(task));
            log.info("Worker[{}] 领取知识任务: id={}, type={}, documentId={}",
                    workerId, task.getId(), task.getTaskType(), task.getDocumentId());
        } catch (RejectedExecutionException e) {
            log.warn("知识任务线程池已满，归还任务: id={}", task.getId());
            taskService.release(task);
        }
    }

    private void execute(KnowledgeTask task) {
        try {
            runTask(task);
            taskService.markDone(task, workerId);
            log.info("知识任务完成: id={}, type={}, documentId={}",
                    task.getId(), task.getTaskType(), task.getDocumentId());
        } catch (Exception e) {
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.error("知识任务执行失败: id={}, type={}, documentId={}",
                    task.getId(), task.getTaskType(), task.getDocumentId(), e);
            taskService.handleFailure(task, message);
        }
    }

    private void runTask(KnowledgeTask task) {
        if (KnowledgeConstants.TASK_DELETE.equals(task.getTaskType())) {
            ingestionService.purge(task.getDocumentId());
        } else {
            ingestionService.ingest(task.getDocumentId());
        }
    }
}
