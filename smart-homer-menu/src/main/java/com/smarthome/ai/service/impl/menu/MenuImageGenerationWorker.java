package com.smarthome.ai.service.impl.menu;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.client.DifyWorkflowClient;
import com.smarthome.ai.config.MenuProperties;
import com.smarthome.ai.dto.llm.DifyWorkflowResult;
import com.smarthome.ai.entity.menu.MenuCategory;
import com.smarthome.ai.entity.menu.MenuImageGenerationJob;
import com.smarthome.ai.entity.menu.MenuItem;
import com.smarthome.ai.mapper.menu.MenuCategoryMapper;
import com.smarthome.ai.mapper.menu.MenuImageGenerationJobMapper;
import com.smarthome.ai.mapper.menu.MenuItemMapper;
import com.smarthome.ai.service.menu.MenuImageStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;

@Component
public class MenuImageGenerationWorker {

    private static final Logger log = LoggerFactory.getLogger(MenuImageGenerationWorker.class);
    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_RUNNING = "RUNNING";
    private static final String STATUS_DONE = "DONE";
    private static final String STATUS_FAILED = "FAILED";
    private static final int ERROR_MAX_LENGTH = 1000;
    private static final int PROMPT_MAX_LENGTH = 2000;

    private final MenuImageGenerationJobMapper jobMapper;
    private final MenuItemMapper itemMapper;
    private final MenuCategoryMapper categoryMapper;
    private final DifyWorkflowClient difyWorkflowClient;
    private final MenuImageStorageService imageStorageService;
    private final MenuProperties menuProperties;
    private final Semaphore workerSlots;

    public MenuImageGenerationWorker(MenuImageGenerationJobMapper jobMapper,
                                     MenuItemMapper itemMapper,
                                     MenuCategoryMapper categoryMapper,
                                     DifyWorkflowClient difyWorkflowClient,
                                     MenuImageStorageService imageStorageService,
                                     MenuProperties menuProperties) {
        this.jobMapper = jobMapper;
        this.itemMapper = itemMapper;
        this.categoryMapper = categoryMapper;
        this.difyWorkflowClient = difyWorkflowClient;
        this.imageStorageService = imageStorageService;
        this.menuProperties = menuProperties;
        this.workerSlots = new Semaphore(Math.max(1, menuProperties.getImageConcurrency()));
    }

    @Async("menuImageExecutor")
    public void process(Long jobId) {
        try {
            // 只有拿到并发名额的任务才能从 PENDING 变为 RUNNING；其余任务保持 PENDING（前端显示“等待”）
            workerSlots.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        try {
            processWithSlot(jobId);
        } finally {
            workerSlots.release();
        }
    }

    private void processWithSlot(Long jobId) {
        LocalDateTime startedAt = LocalDateTime.now();
        int claimed = jobMapper.update(null, new LambdaUpdateWrapper<MenuImageGenerationJob>()
                .eq(MenuImageGenerationJob::getId, jobId)
                .eq(MenuImageGenerationJob::getStatus, STATUS_PENDING)
                .set(MenuImageGenerationJob::getStatus, STATUS_RUNNING)
                .set(MenuImageGenerationJob::getStartedAt, startedAt)
                .set(MenuImageGenerationJob::getUpdatedAt, startedAt));
        if (claimed == 0) {
            return;
        }
        MenuImageGenerationJob job = jobMapper.selectById(jobId);
        if (job == null) {
            return;
        }
        MenuItem item = itemMapper.selectById(job.getMenuItemId());
        if (item == null) {
            fail(jobId, "菜品不存在");
            return;
        }
        try {
            MenuCategory category = item.getCategoryId() == null
                    ? null : categoryMapper.selectById(item.getCategoryId());
            Map<String, Object> inputs = new LinkedHashMap<>();
            inputs.put("dish_name", item.getName());
            inputs.put("category", category == null ? "" : category.getName());
            inputs.put("tags", item.getTags() == null ? "" : item.getTags());
            inputs.put("style", menuProperties.getImageStyle());

            DifyWorkflowResult result = null;
            String remoteImageUrl = null;
            String lastError = "Dify 生成失败";
            for (int attempt = 1; attempt <= 3; attempt++) {
                try {
                    result = difyWorkflowClient.runWorkflow(inputs, null);
                    if (result != null && result.succeeded()) {
                        remoteImageUrl = result.outputString("image_url");
                        if (StringUtils.hasText(remoteImageUrl)) {
                            break;
                        }
                        lastError = "Dify 工作流未返回图片地址";
                    } else {
                        String error = result == null ? "Dify 返回为空" : result.error();
                        lastError = "Dify 工作流执行失败: "
                                + (StringUtils.hasText(error) ? error : (result == null ? "" : result.status()));
                    }
                } catch (Exception e) {
                    lastError = e.getMessage();
                }
                if (attempt < 3) {
                    log.warn("菜品 AI 图片生成第 {} 次失败，准备重试: jobId={}, itemId={}, error={}",
                            attempt, jobId, item.getId(), lastError);
                    try {
                        Thread.sleep(1500L * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        fail(jobId, "生成任务被中断");
                        return;
                    }
                }
            }
            if (!StringUtils.hasText(remoteImageUrl)) {
                fail(jobId, lastError);
                return;
            }
            String prompt = result == null ? null : result.outputString("prompt");
            MenuImageStorageService.StoredImage stored =
                    imageStorageService.saveFromUrl(remoteImageUrl, job.getHotelId());
            LocalDateTime finishedAt = LocalDateTime.now();
            itemMapper.update(null, new LambdaUpdateWrapper<MenuItem>()
                    .eq(MenuItem::getId, item.getId())
                    .set(MenuItem::getImageUrl, stored.url())
                    .set(MenuItem::getUpdatedAt, finishedAt));
            jobMapper.update(null, new LambdaUpdateWrapper<MenuImageGenerationJob>()
                    .eq(MenuImageGenerationJob::getId, jobId)
                    .set(MenuImageGenerationJob::getStatus, STATUS_DONE)
                    .set(MenuImageGenerationJob::getPrompt, truncate(prompt, PROMPT_MAX_LENGTH))
                    .set(MenuImageGenerationJob::getImageUrl, stored.url())
                    .set(MenuImageGenerationJob::getErrorMessage, null)
                    .set(MenuImageGenerationJob::getFinishedAt, finishedAt)
                    .set(MenuImageGenerationJob::getUpdatedAt, finishedAt));
            log.info("菜品 AI 图片生成完成: jobId={}, itemId={}, itemName={}, url={}",
                    jobId, item.getId(), item.getName(), stored.url());
        } catch (Exception e) {
            log.warn("菜品 AI 图片生成失败: jobId={}, itemId={}, error={}",
                    jobId, item.getId(), e.getMessage());
            fail(jobId, e.getMessage());
        }
    }

    private void fail(Long jobId, String message) {
        LocalDateTime finishedAt = LocalDateTime.now();
        jobMapper.update(null, new LambdaUpdateWrapper<MenuImageGenerationJob>()
                .eq(MenuImageGenerationJob::getId, jobId)
                .set(MenuImageGenerationJob::getStatus, STATUS_FAILED)
                .set(MenuImageGenerationJob::getErrorMessage,
                        truncate(StringUtils.hasText(message) ? message : "生成失败", ERROR_MAX_LENGTH))
                .set(MenuImageGenerationJob::getFinishedAt, finishedAt)
                .set(MenuImageGenerationJob::getUpdatedAt, finishedAt));
    }

    private String truncate(String value, int max) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
