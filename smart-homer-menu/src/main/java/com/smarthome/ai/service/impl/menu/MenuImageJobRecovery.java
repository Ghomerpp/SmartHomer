package com.smarthome.ai.service.impl.menu;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.smarthome.ai.entity.menu.MenuImageGenerationJob;
import com.smarthome.ai.mapper.menu.MenuImageGenerationJobMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
public class MenuImageJobRecovery implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MenuImageJobRecovery.class);
    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_RUNNING = "RUNNING";

    private final MenuImageGenerationJobMapper jobMapper;
    private final MenuImageGenerationWorker worker;

    public MenuImageJobRecovery(MenuImageGenerationJobMapper jobMapper,
                                MenuImageGenerationWorker worker) {
        this.jobMapper = jobMapper;
        this.worker = worker;
    }

    @Override
    public void run(ApplicationArguments args) {
        LocalDateTime now = LocalDateTime.now();
        jobMapper.update(null, new LambdaUpdateWrapper<MenuImageGenerationJob>()
                .eq(MenuImageGenerationJob::getStatus, STATUS_RUNNING)
                .set(MenuImageGenerationJob::getStatus, STATUS_PENDING)
                .set(MenuImageGenerationJob::getStartedAt, null)
                .set(MenuImageGenerationJob::getUpdatedAt, now));
        List<MenuImageGenerationJob> pending = jobMapper.selectList(
                new LambdaQueryWrapper<MenuImageGenerationJob>()
                        .eq(MenuImageGenerationJob::getStatus, STATUS_PENDING)
                        .orderByAsc(MenuImageGenerationJob::getId));
        if (pending.isEmpty()) {
            return;
        }
        log.info("恢复待处理的菜品 AI 图片生成任务: count={}", pending.size());
        int submitted = 0;
        for (MenuImageGenerationJob job : pending) {
            try {
                worker.process(job.getId());
                submitted++;
            } catch (TaskRejectedException e) {
                log.warn("图片生成队列已满，剩余任务将在下次启动时继续恢复: submitted={}, pending={}",
                        submitted, pending.size() - submitted);
                break;
            }
        }
    }
}
